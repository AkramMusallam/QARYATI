package com.qaryati.config;

import com.qaryati.dto.ApiErrorResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

@Configuration
public class OpenApiConfig {

    public static final String SECURITY_SCHEME_NAME = "bearerAuth";
    public static final String ERROR_SCHEMA_NAME = "ApiErrorResponse";
    public static final String ERROR_SCHEMA_REF = "#/components/schemas/" + ERROR_SCHEMA_NAME;
    private static final String APPLICATION_JSON = "application/json";

    @Bean
    public OpenAPI qaryatiOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Qaryati - Palestinian Villages Knowledge Platform API")
                        .description(
                                "API-centric backend platform for organizing reliable, structured information about Palestinian villages, "
                                        + "historical names, population records, heritage landmarks, agriculture, public facilities, and peer-reviewed corrections. "
                                        + "Public read endpoints and POST /api/v1/auth/login require no authentication. "
                                        + "Write, correction-submission, and ADMIN endpoints require a Bearer JWT token (security scheme: bearerAuth). "
                                        + "All /api/** responses include X-Correlation-Id, X-RateLimit-Limit, and X-RateLimit-Remaining headers.")
                        .version("v1.0.0")
                        .contact(new Contact().name("Qaryati Engineering Team")))
                .servers(List.of(
                        new Server()
                                .url("http://localhost:8080")
                                .description("Local development / Docker Compose server")))
                .components(new Components()
                        .addSecuritySchemes(SECURITY_SCHEME_NAME, new SecurityScheme()
                                .name(SECURITY_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Provide the JWT token obtained from POST /api/v1/auth/login")));
    }

    @Bean
    public OpenApiCustomizer globalErrorResponsesAndMediaTypeCustomizer() {
        return openApi -> {
            ensureErrorSchemaRegistered(openApi);
            if (openApi.getPaths() == null) {
                return;
            }
            openApi.getPaths().values().forEach(pathItem ->
                    pathItem.readOperations().forEach(this::customizeOperation));
        };
    }

    @SuppressWarnings("rawtypes")
    private void ensureErrorSchemaRegistered(OpenAPI openApi) {
        if (openApi.getComponents() == null) {
            openApi.setComponents(new Components());
        }
        Map<String, Schema> errorSchemas = ModelConverters.getInstance().readAll(ApiErrorResponse.class);
        if (errorSchemas != null) {
            errorSchemas.forEach((name, schema) -> {
                if (openApi.getComponents().getSchemas() == null
                        || !openApi.getComponents().getSchemas().containsKey(name)) {
                    openApi.getComponents().addSchemas(name, schema);
                }
            });
        }
    }

    private void customizeOperation(Operation operation) {
        ApiResponses responses = operation.getResponses();
        if (responses == null) {
            responses = new ApiResponses();
            operation.setResponses(responses);
        }

        responses.values().forEach(this::normalizeWildcardMediaType);

        if (!responses.containsKey("429")) {
            responses.addApiResponse("429", errorResponse(
                    "Too Many Requests - Client exceeded the configured per-minute rate limit"));
        }
        if (!responses.containsKey("500")) {
            responses.addApiResponse("500", errorResponse(
                    "Internal Server Error - An unexpected server error occurred"));
        }
    }

    private void normalizeWildcardMediaType(ApiResponse response) {
        Content content = response.getContent();
        if (content != null && content.containsKey("*/*")) {
            MediaType wildcard = content.remove("*/*");
            if (!content.containsKey(APPLICATION_JSON)) {
                content.addMediaType(APPLICATION_JSON, wildcard);
            }
        }
    }

    private ApiResponse errorResponse(String description) {
        MediaType jsonMediaType = new MediaType()
                .schema(new Schema<>().$ref(ERROR_SCHEMA_REF));
        return new ApiResponse()
                .description(description)
                .content(new Content().addMediaType(APPLICATION_JSON, jsonMediaType));
    }
}
