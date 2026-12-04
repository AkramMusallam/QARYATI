package com.qaryati.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenApiSpecTest {

    private static final Set<String> HTTP_METHODS = Set.of("get", "post", "put", "delete", "patch");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void openApiSpecMatchesSecurityConfigDocumentsAllOperationsAndExportsJson() throws Exception {
        MvcResult result = mockMvc.perform(get("http://localhost:8080/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();

        String rawJson = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode spec = objectMapper.readTree(rawJson);

        assertThat(spec.path("openapi").asText()).startsWith("3.");
        assertThat(spec.path("info").path("title").asText()).isNotBlank();
        assertThat(spec.path("info").path("description").asText()).isNotBlank();
        assertThat(spec.path("info").path("version").asText()).isNotBlank();

        // Root security must not unconditionally require bearerAuth across public operations
        JsonNode rootSecurity = spec.get("security");
        assertThat(rootSecurity == null || rootSecurity.isEmpty())
                .as("Root OpenAPI security must not enforce global bearerAuth on public endpoints")
                .isTrue();

        // Verify bearerAuth security scheme
        JsonNode bearerScheme = spec.path("components").path("securitySchemes").path(OpenApiConfig.SECURITY_SCHEME_NAME);
        assertThat(bearerScheme.isMissingNode()).isFalse();
        assertThat(bearerScheme.path("type").asText()).isEqualTo("http");
        assertThat(bearerScheme.path("scheme").asText()).isEqualTo("bearer");
        assertThat(bearerScheme.path("bearerFormat").asText()).isEqualTo("JWT");

        // Verify ApiErrorResponse schema matches GlobalExceptionHandler & RequestTracingAndRateLimitFilter
        JsonNode errorSchema = spec.path("components").path("schemas").path(OpenApiConfig.ERROR_SCHEMA_NAME);
        assertThat(errorSchema.isMissingNode())
                .as("components.schemas.ApiErrorResponse must be defined")
                .isFalse();
        JsonNode errorProps = errorSchema.path("properties");
        assertThat(errorProps.has("timestamp")).isTrue();
        assertThat(errorProps.has("status")).isTrue();
        assertThat(errorProps.has("message")).isTrue();
        assertThat(errorProps.has("errors")).isTrue();
        assertThat(errorProps.has("correlationId")).isTrue();

        // Inspect all operations across all paths
        JsonNode paths = spec.path("paths");
        assertThat(paths.isObject()).isTrue();

        Set<String> publicOperations = new LinkedHashSet<>();
        Set<String> protectedOperations = new LinkedHashSet<>();

        Iterator<Map.Entry<String, JsonNode>> pathIt = paths.fields();
        while (pathIt.hasNext()) {
            Map.Entry<String, JsonNode> pathEntry = pathIt.next();
            String path = pathEntry.getKey();
            JsonNode pathItem = pathEntry.getValue();

            Iterator<Map.Entry<String, JsonNode>> opIt = pathItem.fields();
            while (opIt.hasNext()) {
                Map.Entry<String, JsonNode> opEntry = opIt.next();
                String methodLower = opEntry.getKey().toLowerCase(Locale.ROOT);
                if (!HTTP_METHODS.contains(methodLower)) {
                    continue;
                }
                String method = methodLower.toUpperCase(Locale.ROOT);
                String opKey = method + " " + path;
                JsonNode operation = opEntry.getValue();

                // Every operation must have clear summary, description, and clean Tag grouping
                assertThat(operation.path("summary").asText())
                        .as("Summary for %s", opKey)
                        .isNotBlank();
                assertThat(operation.path("description").asText())
                        .as("Description for %s", opKey)
                        .isNotBlank();
                JsonNode tags = operation.path("tags");
                assertThat(tags.isArray() && !tags.isEmpty())
                        .as("Tags for %s", opKey)
                        .isTrue();
                for (JsonNode tag : tags) {
                    assertThat(tag.asText())
                            .as("Tag for %s must not be auto-generated controller name", opKey)
                            .doesNotEndWith("-controller");
                }

                // Security verification matching SecurityConfig.java
                boolean expectedPublic = isPublicPerSecurityConfig(method, path);
                boolean hasBearerAuth = hasSecurityScheme(operation.get("security"), OpenApiConfig.SECURITY_SCHEME_NAME);
                if (expectedPublic) {
                    publicOperations.add(opKey);
                    assertThat(hasBearerAuth)
                            .as("Public endpoint %s must NOT require bearerAuth", opKey)
                            .isFalse();
                } else {
                    protectedOperations.add(opKey);
                    assertThat(hasBearerAuth)
                            .as("Protected endpoint %s MUST require bearerAuth", opKey)
                            .isTrue();
                }

                // Response status codes, media types, and ApiErrorResponse references
                JsonNode responses = operation.path("responses");
                assertThat(responses.isObject()).as("Responses for %s", opKey).isTrue();

                // Verify no wildcard */* media type remains
                Iterator<Map.Entry<String, JsonNode>> respIt = responses.fields();
                while (respIt.hasNext()) {
                    Map.Entry<String, JsonNode> respEntry = respIt.next();
                    JsonNode content = respEntry.getValue().get("content");
                    if (content != null) {
                        assertThat(content.has("*/*"))
                                .as("Response %s of %s must use application/json instead of */*", respEntry.getKey(), opKey)
                                .isFalse();
                    }
                }

                // Verify accurate success status code
                if ("DELETE".equals(method)) {
                    assertThat(responses.has("204")).as("%s should document 204", opKey).isTrue();
                    assertThat(responses.has("200")).as("%s should not document 200", opKey).isFalse();
                } else if ("POST".equals(method) && !path.startsWith("/api/v1/auth/")) {
                    assertThat(responses.has("201")).as("%s should document 201", opKey).isTrue();
                    assertThat(responses.has("200")).as("%s should not document 200", opKey).isFalse();
                } else {
                    assertThat(responses.has("200")).as("%s should document 200", opKey).isTrue();
                }

                // Verify standard error responses reference ApiErrorResponse
                assertErrorSchemaRef(responses, "429", opKey);
                assertErrorSchemaRef(responses, "500", opKey);
                if (!expectedPublic) {
                    assertErrorSchemaRef(responses, "401", opKey);
                }
                if (isAdminOnlyPerSecurityConfig(method, path)) {
                    assertErrorSchemaRef(responses, "403", opKey);
                }
            }
        }

        // Exact coverage check against all 37 API operations
        assertThat(publicOperations)
                .containsExactlyInAnyOrderElementsOf(List.of(
                        "POST /api/v1/auth/login",
                        "GET /api/v1/villages",
                        "GET /api/v1/villages/{id}",
                        "GET /api/v1/villages/{id}/analytics",
                        "GET /api/v1/villages/{id}/nearby",
                        "GET /api/v1/villages/stats/governorates",
                        "GET /api/v1/villages/population-comparison",
                        "GET /api/v1/village-names/village/{villageId}",
                        "GET /api/v1/population-records/village/{villageId}",
                        "GET /api/v1/historical-events/village/{villageId}",
                        "GET /api/v1/landmarks/village/{villageId}",
                        "GET /api/v1/economy-items/village/{villageId}",
                        "GET /api/v1/public-facilities/village/{villageId}"
                ));

        assertThat(protectedOperations)
                .hasSize(24)
                .contains(
                        "GET /api/v1/corrections/mine",
                        "GET /api/v1/corrections/review",
                        "PUT /api/v1/corrections/{id}/decision",
                        "POST /api/v1/corrections",
                        "POST /api/v1/villages",
                        "PUT /api/v1/villages/{id}",
                        "DELETE /api/v1/villages/{id}",
                        "PUT /api/v1/historical-events/{id}",
                        "PUT /api/v1/population-records/{id}"
                );

        assertThat(publicOperations.size() + protectedOperations.size()).isEqualTo(37);

        // Export pretty-printed OpenAPI 3.x JSON to docs/openapi.json
        Path outputPath = Path.of("docs", "openapi.json");
        Files.createDirectories(outputPath.getParent());
        String prettyJson = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(spec)
                + System.lineSeparator();
        Files.writeString(outputPath, prettyJson, StandardCharsets.UTF_8);

        assertThat(outputPath).exists().isNotEmptyFile();
    }

    private static boolean isPublicPerSecurityConfig(String method, String path) {
        if (path.startsWith("/api/v1/auth/")) {
            return true;
        }
        if ("/api/v1/corrections/mine".equals(path) || "/api/v1/corrections/review".equals(path)) {
            return false;
        }
        return "GET".equals(method) && path.startsWith("/api/v1/");
    }

    private static boolean isAdminOnlyPerSecurityConfig(String method, String path) {
        if ("DELETE".equals(method) && path.startsWith("/api/v1/")) {
            return true;
        }
        if ("GET".equals(method) && "/api/v1/corrections/review".equals(path)) {
            return true;
        }
        return "PUT".equals(method) && (
                "/api/v1/corrections/{id}/decision".equals(path)
                        || "/api/v1/historical-events/{id}".equals(path)
                        || "/api/v1/population-records/{id}".equals(path)
        );
    }

    private static boolean hasSecurityScheme(JsonNode securityNode, String schemeName) {
        if (securityNode == null || !securityNode.isArray()) {
            return false;
        }
        for (JsonNode requirement : securityNode) {
            if (requirement.isObject() && requirement.has(schemeName)) {
                return true;
            }
        }
        return false;
    }

    private static void assertErrorSchemaRef(JsonNode responses, String statusCode, String opKey) {
        assertThat(responses.has(statusCode))
                .as("Response %s must be documented on %s", statusCode, opKey)
                .isTrue();
        JsonNode schemaRef = responses.path(statusCode)
                .path("content")
                .path("application/json")
                .path("schema")
                .path("$ref");
        assertThat(schemaRef.asText())
                .as("Response %s on %s must reference %s", statusCode, opKey, OpenApiConfig.ERROR_SCHEMA_REF)
                .isEqualTo(OpenApiConfig.ERROR_SCHEMA_REF);
    }
}
