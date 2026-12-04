package com.qaryati.controller;

import com.qaryati.config.OpenApiConfig;
import com.qaryati.dto.*;
import com.qaryati.service.PopulationComparisonService;
import com.qaryati.service.VillageService;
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
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/villages")
@RequiredArgsConstructor
@Tag(name = "Villages", description = "Village identity, geography, analytics, population comparison, and spatial search APIs")
public class VillageController {

    private final VillageService villageService;
    private final PopulationComparisonService populationComparison;

    @GetMapping("/population-comparison")
    @Operation(
            summary = "Compare recorded populations of two villages",
            description = "Compares chronological population records and overlapping growth metrics between two distinct villages. Public endpoint."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Population comparison computed successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid query parameters or identical village IDs",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "One or both villages were not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public PopulationComparisonDto comparePopulation(
            @Parameter(description = "ID of the first village to compare", example = "1") @RequestParam long firstVillageId,
            @Parameter(description = "ID of the second village to compare", example = "2") @RequestParam long secondVillageId) {
        return populationComparison.compare(firstVillageId, secondVillageId);
    }

    @PostMapping
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Create a new village",
            description = "Creates a village record and resolves geographic coordinates from OpenStreetMap Nominatim when latitude/longitude are omitted. Requires authentication (USER or ADMIN)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Village created successfully"),
            @ApiResponse(responseCode = "400", description = "Validation failed or malformed request body",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Village conflicts with existing data",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<VillageResponseDto> createVillage(@Valid @RequestBody VillageRequestDto requestDto) {
        return new ResponseEntity<>(villageService.createVillage(requestDto), HttpStatus.CREATED);
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Get village by ID",
            description = "Retrieves structured identity, administrative affiliation, geography, and historical overview for a village. Public endpoint."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Village found"),
            @ApiResponse(responseCode = "400", description = "Invalid village ID format",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<VillageResponseDto> getVillageById(
            @Parameter(description = "Unique identifier of the village", example = "1") @PathVariable Long id) {
        return ResponseEntity.ok(villageService.getVillageById(id));
    }

    @GetMapping
    @Operation(
            summary = "List, filter, search, and sort villages",
            description = "Returns a paginated list of villages supporting search by Arabic/English/affiliation name and filtering by governorate. Public endpoint."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Paginated list of villages retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid query or pagination parameters",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<Page<VillageResponseDto>> getAllVillages(
            @Parameter(description = "Optional free-text search across Arabic name, English name, or administrative affiliation") @RequestParam(required = false) String search,
            @Parameter(description = "Optional governorate filter") @RequestParam(required = false) String governorate,
            @ParameterObject Pageable pageable) {
        return ResponseEntity.ok(villageService.getAllVillages(search, governorate, pageable));
    }

    @GetMapping("/{id}/analytics")
    @Operation(
            summary = "Get village aggregated analytics (Raw SQL)",
            description = "Returns native SQL aggregations including latest population and counts of related knowledge entities for a village. Public endpoint."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Village analytics retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid village ID format",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<VillageAnalyticsDto> getVillageAnalytics(
            @Parameter(description = "Unique identifier of the village", example = "1") @PathVariable Long id) {
        return ResponseEntity.ok(villageService.getVillageAnalytics(id));
    }

    @GetMapping("/{id}/nearby")
    @Operation(
            summary = "Find nearby villages within radius (Raw SQL Haversine)",
            description = "Uses native SQL trigonometric Haversine calculation to find nearby villages within radiusKm kilometers. Public endpoint."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Nearby villages retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid village ID or radius parameter",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<List<NearbyVillageDto>> getNearbyVillages(
            @Parameter(description = "Unique identifier of the origin village", example = "1") @PathVariable Long id,
            @Parameter(description = "Search radius in kilometers", example = "15.0") @RequestParam(defaultValue = "15.0") double radiusKm) {
        return ResponseEntity.ok(villageService.getNearbyVillages(id, radiusKm));
    }

    @GetMapping("/stats/governorates")
    @Operation(
            summary = "Get statistics grouped by governorate (Raw SQL)",
            description = "Aggregates village count, total landmarks, and latest population sum per governorate using native SQL. Public endpoint."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Governorate statistics retrieved successfully")
    })
    public ResponseEntity<List<GovernorateStatsDto>> getGovernorateStatistics() {
        return ResponseEntity.ok(villageService.getGovernorateStatistics());
    }

    @PutMapping("/{id}")
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Update an existing village",
            description = "Updates an existing village record and resolves OpenStreetMap coordinates when the village name changes and coordinates are omitted. Requires authentication (USER or ADMIN)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Village updated successfully"),
            @ApiResponse(responseCode = "400", description = "Validation failed or malformed request body",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Update conflicts with existing data",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<VillageResponseDto> updateVillage(
            @Parameter(description = "Unique identifier of the village", example = "1") @PathVariable Long id,
            @Valid @RequestBody VillageRequestDto requestDto) {
        return ResponseEntity.ok(villageService.updateVillage(id, requestDto));
    }

    @DeleteMapping("/{id}")
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Delete a village (ADMIN only)",
            description = "Permanently deletes a village and its associated records. Requires ADMIN role."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Village deleted successfully", content = @Content),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Insufficient permissions - ADMIN role required",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<Void> deleteVillage(
            @Parameter(description = "Unique identifier of the village", example = "1") @PathVariable Long id) {
        villageService.deleteVillage(id);
        return ResponseEntity.noContent().build();
    }
}

