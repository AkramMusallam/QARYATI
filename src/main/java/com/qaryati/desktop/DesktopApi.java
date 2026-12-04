package com.qaryati.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.StringJoiner;

final class DesktopApi {
    record Account(String username, String token, String role) {
        boolean isAdmin() {
            return "ADMIN".equals(role);
        }
    }

    static final class RequestFailure extends IOException {
        private final int status;

        RequestFailure(int status, String message) {
            super(message);
            this.status = status;
        }

        int status() {
            return status;
        }
    }

    private final ObjectMapper json;
    private final String endpoint;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    DesktopApi(ObjectMapper json, String baseUrl) {
        this.json = json;
        this.endpoint = baseUrl + "/api/v1";
    }

    JsonNode get(String path, Account account) throws IOException, InterruptedException {
        return send("GET", path, null, account);
    }

    JsonNode send(String method, String path, Object body, Account account) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint + path))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json");
        if (account != null) {
            builder.header("Authorization", "Bearer " + account.token());
        }
        HttpRequest.BodyPublisher publisher = HttpRequest.BodyPublishers.noBody();
        if (body != null) {
            builder.header("Content-Type", "application/json");
            publisher = HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body));
        }
        HttpResponse<String> response = http.send(builder.method(method, publisher).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        String responseBody = response.body();
        JsonNode result = response.headers().firstValue("content-type").orElse("").contains("json")
                && !responseBody.isBlank() ? json.readTree(responseBody) : json.nullNode();
        if (response.statusCode() >= 400) {
            String message = switch (response.statusCode()) {
                case 401 -> "Please sign in.";
                case 403 -> "Your account cannot perform this action.";
                case 429 -> "Too many requests. Try again shortly.";
                default -> "Request failed (HTTP " + response.statusCode() + ").";
            };
            JsonNode errors = result.path("errors");
            if (errors.isObject() && !errors.isEmpty()) {
                StringJoiner messages = new StringJoiner("\n");
                errors.forEach(error -> messages.add(error.asText()));
                message = messages.toString();
            } else {
                message = result.path("message").asText(message);
            }
            throw new RequestFailure(response.statusCode(), message);
        }
        return result;
    }

    static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
