package com.qaryati.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.Map;

@Schema(
        name = "ApiErrorResponse",
        description = "Standard error payload returned by GlobalExceptionHandler and RequestTracingAndRateLimitFilter"
)
public record ApiErrorResponse(
        @Schema(
                description = "Server timestamp when the error occurred (ISO-8601 local date-time)",
                example = "2026-04-12T10:15:30.123456",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        LocalDateTime timestamp,

        @Schema(
                description = "HTTP status code",
                example = "400",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        int status,

        @Schema(
                description = "Human-readable error description",
                example = "Validation failed",
                requiredMode = Schema.RequiredMode.REQUIRED
        )
        String message,

        @Schema(
                description = "Field-level validation error messages (present on 400 validation failures)",
                nullable = true,
                requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                example = "{\"currentNameAr\":\"Current Arabic name is required\"}"
        )
        Map<String, String> errors,

        @Schema(
                description = "Request correlation identifier (present on 429 rate-limit responses)",
                nullable = true,
                requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                example = "550e8400-e29b-41d4-a716-446655440000"
        )
        String correlationId
) {
}
