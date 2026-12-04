package com.qaryati.controller;

import com.qaryati.config.OpenApiConfig;
import com.qaryati.dto.ApiErrorResponse;
import com.qaryati.dto.LandmarkRequestDto;
import com.qaryati.dto.LandmarkResponseDto;
import com.qaryati.service.LandmarkService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/landmarks")
@RequiredArgsConstructor
@Tag(name = "Landmarks & Heritage", description = "Heritage sites, archaeological locations, springs, religious sites, and viewpoints")
public class LandmarkController {

    private final LandmarkService landmarkService;

    @PostMapping
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Add a landmark or heritage site to a village",
            description = "Creates a new landmark or heritage site entry for an existing village. Requires authentication (USER or ADMIN)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Landmark created successfully"),
            @ApiResponse(responseCode = "400", description = "Validation failed or malformed request body",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Referenced village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<LandmarkResponseDto> addLandmark(@Valid @RequestBody LandmarkRequestDto requestDto) {
        return new ResponseEntity<>(landmarkService.addLandmark(requestDto), HttpStatus.CREATED);
    }

    @GetMapping("/village/{villageId}")
    @Operation(
            summary = "Get all landmarks for a village",
            description = "Retrieves all landmarks and heritage sites associated with the specified village. Public endpoint."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Landmarks retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid village ID format",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<List<LandmarkResponseDto>> getLandmarksByVillageId(
            @Parameter(description = "Unique identifier of the village", example = "1") @PathVariable Long villageId) {
        return ResponseEntity.ok(landmarkService.getLandmarksByVillageId(villageId));
    }

    @PutMapping("/{id}")
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Update a landmark",
            description = "Updates an existing landmark or heritage site record. Requires authentication (USER or ADMIN)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Landmark updated successfully"),
            @ApiResponse(responseCode = "400", description = "Validation failed or malformed request body",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Landmark or referenced village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<LandmarkResponseDto> updateLandmark(
            @Parameter(description = "Unique identifier of the landmark", example = "1") @PathVariable Long id,
            @Valid @RequestBody LandmarkRequestDto requestDto) {
        return ResponseEntity.ok(landmarkService.updateLandmark(id, requestDto));
    }

    @DeleteMapping("/{id}")
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Delete a landmark (ADMIN only)",
            description = "Deletes a landmark record by ID. Requires ADMIN role."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Landmark deleted successfully", content = @Content),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Insufficient permissions - ADMIN role required",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Landmark not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<Void> deleteLandmark(
            @Parameter(description = "Unique identifier of the landmark", example = "1") @PathVariable Long id) {
        landmarkService.deleteLandmark(id);
        return ResponseEntity.noContent().build();
    }
}
