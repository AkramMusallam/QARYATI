package com.qaryati.service.impl;

import com.qaryati.service.Coordinates;
import com.qaryati.service.GeolocationService;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;

@Slf4j
@Service
public class NominatimGeolocationServiceImpl implements GeolocationService {

    public static final String DEFAULT_NOMINATIM_API_URL = "https://nominatim.openstreetmap.org/search";
    public static final String DEFAULT_USER_AGENT =
            "QaryatiPlatform/1.0 (+https://github.com/AkramMusallam/QARYATI)";
    public static final long DEFAULT_MIN_INTERVAL_MS = 1000L;

    @FunctionalInterface
    interface Sleeper {
        void sleepNanos(long nanos) throws InterruptedException;
    }

    private final RestTemplate restTemplate;
    private final String apiUrl;
    private final String userAgent;
    private final long minIntervalNanos;
    private final LongSupplier nanoClock;
    private final Sleeper sleeper;

    private final ReentrantLock rateLimitLock = new ReentrantLock(true);
    private boolean hasExecutedRequest = false;
    private long lastRequestNanos = 0L;

    @Autowired
    public NominatimGeolocationServiceImpl(
            RestTemplate restTemplate,
            @Value("${qaryati.nominatim.base-url:" + DEFAULT_NOMINATIM_API_URL + "}") String apiUrl,
            @Value("${qaryati.nominatim.user-agent:" + DEFAULT_USER_AGENT + "}") String userAgent,
            @Value("${qaryati.nominatim.min-interval-ms:" + DEFAULT_MIN_INTERVAL_MS + "}") long minIntervalMs) {
        this(
                restTemplate,
                apiUrl,
                userAgent,
                minIntervalMs,
                System::nanoTime,
                NominatimGeolocationServiceImpl::defaultSleepNanos
        );
    }

    NominatimGeolocationServiceImpl(
            RestTemplate restTemplate,
            String apiUrl,
            String userAgent,
            long minIntervalMs,
            LongSupplier nanoClock,
            Sleeper sleeper) {
        this.restTemplate = Objects.requireNonNull(restTemplate, "restTemplate must not be null");
        this.apiUrl = (apiUrl == null || apiUrl.isBlank()) ? DEFAULT_NOMINATIM_API_URL : apiUrl.trim();
        this.userAgent = (userAgent == null || userAgent.isBlank()) ? DEFAULT_USER_AGENT : userAgent.trim();
        if (minIntervalMs < 0) {
            throw new IllegalArgumentException("Nominatim minIntervalMs must be >= 0");
        }
        this.minIntervalNanos = TimeUnit.MILLISECONDS.toNanos(minIntervalMs);
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock must not be null");
        this.sleeper = Objects.requireNonNull(sleeper, "sleeper must not be null");
    }

    @Override
    @Cacheable(
            value = "geolocations",
            key = "#placeName.trim().toLowerCase(T(java.util.Locale).ROOT)",
            condition = "#placeName != null && !#placeName.isBlank()",
            unless = "#result == null"
    )
    @Retry(name = "nominatimApi", fallbackMethod = "fallbackCoordinates")
    public Optional<Coordinates> getCoordinates(String placeName) {
        if (placeName == null || placeName.isBlank()) {
            return Optional.empty();
        }

        String normalizedPlace = placeName.trim();
        String url = UriComponentsBuilder.fromHttpUrl(apiUrl)
                .queryParam("q", normalizedPlace + ", Palestine")
                .queryParam("format", "json")
                .queryParam("limit", 1)
                .toUriString();

        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.USER_AGENT, userAgent);
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        ResponseEntity<List<Map<String, Object>>> response = executeRateLimitedExchange(url, entity);

        List<Map<String, Object>> body = response.getBody();
        if (body == null || body.isEmpty()) {
            log.info("No coordinates found for '{}'", normalizedPlace);
            return Optional.empty();
        }

        Map<String, Object> firstResult = body.get(0);
        Object lat = firstResult.get("lat");
        Object lon = firstResult.get("lon");
        if (lat == null || lon == null) {
            log.warn("Unexpected Nominatim response for '{}': {}", normalizedPlace, firstResult);
            return Optional.empty();
        }

        try {
            double latitude = Double.parseDouble(lat.toString());
            double longitude = Double.parseDouble(lon.toString());
            String attribution = resolveAttribution(firstResult);
            return Optional.of(new Coordinates(latitude, longitude, attribution));
        } catch (NumberFormatException e) {
            log.warn("Invalid coordinates from Nominatim for '{}': lat={}, lon={}", normalizedPlace, lat, lon);
            return Optional.empty();
        }
    }

    public Optional<Coordinates> fallbackCoordinates(String placeName, Throwable t) {
        log.warn("Geolocation API failed for '{}' after retries: {}", placeName, t.getMessage());
        return Optional.empty();
    }

    private ResponseEntity<List<Map<String, Object>>> executeRateLimitedExchange(
            String url, HttpEntity<Void> entity) {
        try {
            rateLimitLock.lockInterruptibly();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for Nominatim rate limit lock", e);
        }

        boolean attempted = false;
        try {
            awaitRateLimitWindow();
            attempted = true;
            return restTemplate.exchange(
                    url, HttpMethod.GET, entity, new ParameterizedTypeReference<List<Map<String, Object>>>() {}
            );
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for Nominatim rate limit window", e);
        } finally {
            if (attempted) {
                lastRequestNanos = nanoClock.getAsLong();
                hasExecutedRequest = true;
            }
            rateLimitLock.unlock();
        }
    }

    private void awaitRateLimitWindow() throws InterruptedException {
        if (!hasExecutedRequest || minIntervalNanos <= 0L) {
            return;
        }
        long nextAllowedNanos = lastRequestNanos + minIntervalNanos;
        long remainingNanos = nextAllowedNanos - nanoClock.getAsLong();
        while (remainingNanos > 0L) {
            sleeper.sleepNanos(remainingNanos);
            remainingNanos = nextAllowedNanos - nanoClock.getAsLong();
        }
    }

    private static String resolveAttribution(Map<String, Object> firstResult) {
        Object licence = firstResult.get("licence");
        if (licence != null) {
            String text = licence.toString().trim();
            if (!text.isBlank()) {
                return text;
            }
        }
        return Coordinates.OSM_ATTRIBUTION;
    }

    private static void defaultSleepNanos(long nanos) throws InterruptedException {
        long millis = nanos / 1_000_000L;
        int extraNanos = (int) (nanos % 1_000_000L);
        Thread.sleep(millis, extraNanos);
    }
}
