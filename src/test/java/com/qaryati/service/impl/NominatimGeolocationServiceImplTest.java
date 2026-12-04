package com.qaryati.service.impl;

import com.qaryati.service.Coordinates;
import com.qaryati.service.GeolocationService;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class NominatimGeolocationServiceImplTest {

    private static final long ONE_SECOND_NANOS = TimeUnit.SECONDS.toNanos(1);

    private static ParameterizedTypeReference<List<Map<String, Object>>> anyNominatimType() {
        return ArgumentMatchers.any();
    }

    private static HttpEntity<?> anyHttpEntity() {
        return ArgumentMatchers.any();
    }

    private static ResponseEntity<List<Map<String, Object>>> nominatimResponse(List<Map<String, Object>> body) {
        return ResponseEntity.ok(body);
    }

    @Test
    void sequentialUncachedCalls_respectGlobalOneRequestPerSecondInterval() {
        RestTemplate restTemplate = mock(RestTemplate.class);
        FakeClock clock = new FakeClock();
        List<Long> callTimestampsNanos = new ArrayList<>();

        when(restTemplate.exchange(
                anyString(),
                eq(HttpMethod.GET),
                anyHttpEntity(),
                anyNominatimType()
        )).thenAnswer(inv -> {
            callTimestampsNanos.add(clock.nowNanos());
            return nominatimResponse(List.of(Map.<String, Object>of("lat", "31.9038", "lon", "35.2034")));
        });

        NominatimGeolocationServiceImpl service = new NominatimGeolocationServiceImpl(
                restTemplate,
                NominatimGeolocationServiceImpl.DEFAULT_NOMINATIM_API_URL,
                NominatimGeolocationServiceImpl.DEFAULT_USER_AGENT,
                NominatimGeolocationServiceImpl.DEFAULT_MIN_INTERVAL_MS,
                clock::nowNanos,
                clock::sleepNanos
        );

        assertTrue(service.getCoordinates("Ramallah").isPresent());
        assertTrue(service.getCoordinates("Nablus").isPresent());
        assertTrue(service.getCoordinates("Hebron").isPresent());

        assertEquals(3, callTimestampsNanos.size());
        assertEquals(0L, callTimestampsNanos.get(0));
        assertEquals(ONE_SECOND_NANOS, callTimestampsNanos.get(1));
        assertEquals(2 * ONE_SECOND_NANOS, callTimestampsNanos.get(2));
        assertEquals(List.of(ONE_SECOND_NANOS, ONE_SECOND_NANOS), clock.sleepCallsNanos());
    }

    @Test
    void concurrentUncachedCalls_areSerializedAndSpacedByConfiguredInterval() throws Exception {
        long intervalMs = 100L;
        long intervalNanos = TimeUnit.MILLISECONDS.toNanos(intervalMs);
        int threadCount = 4;

        RestTemplate restTemplate = mock(RestTemplate.class);
        List<Long> callTimestampsNanos = new CopyOnWriteArrayList<>();
        AtomicInteger inFlight = new AtomicInteger(0);
        AtomicInteger maxConcurrent = new AtomicInteger(0);

        when(restTemplate.exchange(
                anyString(),
                eq(HttpMethod.GET),
                anyHttpEntity(),
                anyNominatimType()
        )).thenAnswer(inv -> {
            int current = inFlight.incrementAndGet();
            maxConcurrent.accumulateAndGet(current, Math::max);
            try {
                callTimestampsNanos.add(System.nanoTime());
                Thread.sleep(5L);
                return nominatimResponse(List.of(Map.<String, Object>of("lat", "31.7683", "lon", "35.2137")));
            } finally {
                inFlight.decrementAndGet();
            }
        });

        NominatimGeolocationServiceImpl service = new NominatimGeolocationServiceImpl(
                restTemplate,
                NominatimGeolocationServiceImpl.DEFAULT_NOMINATIM_API_URL,
                NominatimGeolocationServiceImpl.DEFAULT_USER_AGENT,
                intervalMs
        );

        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<Optional<Coordinates>>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < threadCount; i++) {
                final String place = "Village-" + i;
                futures.add(executor.submit(() -> {
                    readyLatch.countDown();
                    assertTrue(startLatch.await(5, TimeUnit.SECONDS));
                    return service.getCoordinates(place);
                }));
            }

            assertTrue(readyLatch.await(5, TimeUnit.SECONDS));
            startLatch.countDown();

            for (Future<Optional<Coordinates>> future : futures) {
                Optional<Coordinates> coords = future.get(10, TimeUnit.SECONDS);
                assertTrue(coords.isPresent());
                assertTrue(coords.get().attribution().contains("OpenStreetMap contributors"));
            }
        } finally {
            executor.shutdownNow();
        }

        assertEquals(threadCount, callTimestampsNanos.size());
        assertEquals(1, maxConcurrent.get(), "Outgoing Nominatim requests must be serialized (single-threaded)");
        for (int i = 1; i < callTimestampsNanos.size(); i++) {
            long deltaNanos = callTimestampsNanos.get(i) - callTimestampsNanos.get(i - 1);
            assertTrue(
                    deltaNanos >= intervalNanos,
                    "Expected interval >= " + intervalNanos + " ns between outgoing requests, got " + deltaNanos + " ns"
            );
        }
    }

    @Test
    void retries_alsoRespectGlobalRateLimiter() {
        RestTemplate restTemplate = mock(RestTemplate.class);
        FakeClock clock = new FakeClock();
        List<Long> attemptTimestampsNanos = new ArrayList<>();
        AtomicInteger attemptCounter = new AtomicInteger(0);

        when(restTemplate.exchange(
                anyString(),
                eq(HttpMethod.GET),
                anyHttpEntity(),
                anyNominatimType()
        )).thenAnswer(inv -> {
            attemptTimestampsNanos.add(clock.nowNanos());
            clock.advanceMillis(150L);
            if (attemptCounter.incrementAndGet() < 3) {
                throw new RestClientException("Simulated transient Nominatim failure");
            }
            return nominatimResponse(List.of(Map.<String, Object>of("lat", "31.8667", "lon", "35.4500")));
        });

        NominatimGeolocationServiceImpl service = new NominatimGeolocationServiceImpl(
                restTemplate,
                NominatimGeolocationServiceImpl.DEFAULT_NOMINATIM_API_URL,
                NominatimGeolocationServiceImpl.DEFAULT_USER_AGENT,
                NominatimGeolocationServiceImpl.DEFAULT_MIN_INTERVAL_MS,
                clock::nowNanos,
                clock::sleepNanos
        );

        RetryConfig retryConfig = RetryConfig.custom()
                .maxAttempts(3)
                .waitDuration(Duration.ofMillis(1))
                .retryExceptions(RestClientException.class)
                .build();
        Retry retry = Retry.of("nominatimApiTest", retryConfig);

        Optional<Coordinates> result = Retry.decorateSupplier(retry, () -> service.getCoordinates("Jericho")).get();

        assertTrue(result.isPresent());
        assertEquals(31.8667, result.get().latitude(), 0.0001);
        assertEquals(35.4500, result.get().longitude(), 0.0001);
        assertEquals(3, attemptTimestampsNanos.size());

        for (int i = 1; i < attemptTimestampsNanos.size(); i++) {
            long deltaNanos = attemptTimestampsNanos.get(i) - attemptTimestampsNanos.get(i - 1);
            assertTrue(
                    deltaNanos >= ONE_SECOND_NANOS,
                    "Retry attempt " + (i + 1) + " must respect >= 1000 ms interval, got " + deltaNanos + " ns"
            );
        }
        assertEquals(2, clock.sleepCallsNanos().size());
    }

    @Test
    void cachedCalls_bypassRateLimiterAndDoNotTriggerExtraHttpCalls() {
        RestTemplate restTemplate = mock(RestTemplate.class);
        FakeClock clock = new FakeClock();

        when(restTemplate.exchange(
                anyString(),
                eq(HttpMethod.GET),
                anyHttpEntity(),
                anyNominatimType()
        )).thenReturn(nominatimResponse(List.of(Map.<String, Object>of("lat", "31.9038", "lon", "35.2034"))));

        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(RestTemplate.class, () -> restTemplate);
            context.registerBean(FakeClock.class, () -> clock);
            context.register(CachingTestConfig.class);
            context.refresh();

            GeolocationService cachedService = context.getBean(GeolocationService.class);

            Optional<Coordinates> first = cachedService.getCoordinates("Ramallah");
            assertTrue(first.isPresent());
            assertTrue(first.get().attribution().contains("© OpenStreetMap contributors"));
            assertTrue(clock.sleepCallsNanos().isEmpty());

            // Repeated queries (including case/whitespace variations) hit Caffeine cache without rate-limit delay
            for (String cachedVariant : List.of("Ramallah", "ramallah", "  RAMALLAH  ", "Ramallah")) {
                Optional<Coordinates> cached = cachedService.getCoordinates(cachedVariant);
                assertTrue(cached.isPresent());
                assertEquals(first.get(), cached.get());
            }

            verify(restTemplate, times(1)).exchange(
                    anyString(),
                    eq(HttpMethod.GET),
                    anyHttpEntity(),
                    anyNominatimType()
            );
            assertTrue(clock.sleepCallsNanos().isEmpty(), "Cached hits must not invoke the rate limiter");
            assertEquals(0L, clock.nowNanos());

            // A different uncached place DOES go through Nominatim and respects the 1 req/s rate limit
            Optional<Coordinates> secondPlace = cachedService.getCoordinates("Nablus");
            assertTrue(secondPlace.isPresent());
            verify(restTemplate, times(2)).exchange(
                    anyString(),
                    eq(HttpMethod.GET),
                    anyHttpEntity(),
                    anyNominatimType()
            );
            assertEquals(List.of(ONE_SECOND_NANOS), clock.sleepCallsNanos());
        }
    }

    @Test
    @SuppressWarnings("rawtypes")
    void outgoingRequest_sendsCompliantUserAgentAndSurfacesOsmAttribution() {
        RestTemplate restTemplate = mock(RestTemplate.class);
        FakeClock clock = new FakeClock();
        String osmLicence = "Data © OpenStreetMap contributors, ODbL 1.0. http://osm.org/copyright";

        when(restTemplate.exchange(
                anyString(),
                eq(HttpMethod.GET),
                anyHttpEntity(),
                anyNominatimType()
        )).thenReturn(
                nominatimResponse(List.of(Map.<String, Object>of("lat", "31.795", "lon", "35.196", "licence", osmLicence))),
                nominatimResponse(List.of(Map.<String, Object>of("lat", "32.2211", "lon", "35.2544")))
        );

        NominatimGeolocationServiceImpl service = new NominatimGeolocationServiceImpl(
                restTemplate,
                NominatimGeolocationServiceImpl.DEFAULT_NOMINATIM_API_URL,
                "   ",
                NominatimGeolocationServiceImpl.DEFAULT_MIN_INTERVAL_MS,
                clock::nowNanos,
                clock::sleepNanos
        );

        Optional<Coordinates> withLicence = service.getCoordinates("Lifta");
        Optional<Coordinates> withoutLicence = service.getCoordinates("Nablus");

        assertTrue(withLicence.isPresent());
        assertEquals(osmLicence, withLicence.get().attribution());
        assertTrue(withLicence.get().attribution().contains("© OpenStreetMap contributors"));

        assertTrue(withoutLicence.isPresent());
        assertEquals(Coordinates.OSM_ATTRIBUTION, withoutLicence.get().attribution());
        assertTrue(withoutLicence.get().attribution().contains("© OpenStreetMap contributors"));
        assertTrue(withoutLicence.get().attribution().contains("ODbL"));

        Coordinates defaultAttributed = new Coordinates(31.795, 35.196);
        assertEquals(Coordinates.OSM_ATTRIBUTION, defaultAttributed.attribution());
        assertEquals(Coordinates.OSM_ATTRIBUTION, service.getAttribution());

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<HttpEntity> entityCaptor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate, times(2)).exchange(
                urlCaptor.capture(),
                eq(HttpMethod.GET),
                entityCaptor.capture(),
                anyNominatimType()
        );

        String sentUserAgent = entityCaptor.getAllValues().get(0).getHeaders().getFirst(HttpHeaders.USER_AGENT);
        assertEquals(NominatimGeolocationServiceImpl.DEFAULT_USER_AGENT, sentUserAgent);
        assertNotNull(sentUserAgent);
        assertTrue(sentUserAgent.contains("QaryatiPlatform"));
        assertTrue(sentUserAgent.contains("https://github.com/AkramMusallam/QARYATI"));
        assertTrue(urlCaptor.getAllValues().get(0).startsWith("https://nominatim.openstreetmap.org/search"));
    }

    @Test
    void blankOrInvalidInputs_handledSafelyWithoutWastingNominatimQuota() {
        RestTemplate restTemplate = mock(RestTemplate.class);
        FakeClock clock = new FakeClock();

        NominatimGeolocationServiceImpl service = new NominatimGeolocationServiceImpl(
                restTemplate,
                NominatimGeolocationServiceImpl.DEFAULT_NOMINATIM_API_URL,
                NominatimGeolocationServiceImpl.DEFAULT_USER_AGENT,
                NominatimGeolocationServiceImpl.DEFAULT_MIN_INTERVAL_MS,
                clock::nowNanos,
                clock::sleepNanos
        );

        assertTrue(service.getCoordinates(null).isEmpty());
        assertTrue(service.getCoordinates("   ").isEmpty());
        verifyNoInteractions(restTemplate);
        assertTrue(clock.sleepCallsNanos().isEmpty());

        when(restTemplate.exchange(
                anyString(),
                eq(HttpMethod.GET),
                anyHttpEntity(),
                anyNominatimType()
        )).thenReturn(
                nominatimResponse(List.of()),
                nominatimResponse(List.of(Map.<String, Object>of("lat", "not-a-number", "lon", "35.2")))
        );

        assertTrue(service.getCoordinates("UnknownPlace").isEmpty());
        assertTrue(service.getCoordinates("MalformedCoords").isEmpty());
        assertTrue(service.fallbackCoordinates("AnyPlace", new RestClientException("down")).isEmpty());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableCaching
    static class CachingTestConfig {
        @Bean
        CacheManager cacheManager() {
            return new CaffeineCacheManager("geolocations");
        }

        @Bean
        GeolocationService geolocationService(RestTemplate restTemplate, FakeClock clock) {
            return new NominatimGeolocationServiceImpl(
                    restTemplate,
                    NominatimGeolocationServiceImpl.DEFAULT_NOMINATIM_API_URL,
                    NominatimGeolocationServiceImpl.DEFAULT_USER_AGENT,
                    NominatimGeolocationServiceImpl.DEFAULT_MIN_INTERVAL_MS,
                    clock::nowNanos,
                    clock::sleepNanos
            );
        }
    }

    private static final class FakeClock {
        private final AtomicLong nowNanos = new AtomicLong(0L);
        private final List<Long> sleepCallsNanos = new CopyOnWriteArrayList<>();

        long nowNanos() {
            return nowNanos.get();
        }

        void advanceMillis(long millis) {
            nowNanos.addAndGet(TimeUnit.MILLISECONDS.toNanos(millis));
        }

        void sleepNanos(long nanos) {
            sleepCallsNanos.add(nanos);
            nowNanos.addAndGet(nanos);
        }

        List<Long> sleepCallsNanos() {
            return sleepCallsNanos;
        }
    }
}
