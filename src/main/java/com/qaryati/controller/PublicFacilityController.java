package com.qaryati.controller;

import com.qaryati.config.OpenApiConfig;
import com.qaryati.dto.ApiErrorResponse;
import com.qaryati.dto.PublicFacilityRequestDto;
import com.qaryati.dto.PublicFacilityResponseDto;
import com.qaryati.service.PublicFacilityService;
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
@RequestMapping("/api/v1/public-facilities")
@RequiredArgsConstructor
@Tag(name = "Public Facilities", description = "Supporting context for schools, clinics, libraries, community centers, parks, and sports facilities")
public class PublicFacilityController {

    private final PublicFacilityService publicFacilityService;

    @PostMapping
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Add a public facility to a village",
            description = "Creates a new public facility entry for an existing village. Requires authentication (USER or ADMIN)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Public facility created successfully"),
            @ApiResponse(responseCode = "400", description = "Validation failed or malformed request body",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Referenced village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<PublicFacilityResponseDto> addPublicFacility(@Valid @RequestBody PublicFacilityRequestDto requestDto) {
        return new ResponseEntity<>(publicFacilityService.addPublicFacility(requestDto), HttpStatus.CREATED);
    }

    @GetMapping("/village/{villageId}")
    @Operation(
            summary = "Get all public facilities for a village",
            description = "Retrieves all public facilities recorded for the specified village. Public endpoint."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Public facilities retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid village ID format",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<List<PublicFacilityResponseDto>> getFacilitiesByVillageId(
            @Parameter(description = "Unique identifier of the village", example = "1") @PathVariable Long villageId) {
        return ResponseEntity.ok(publicFacilityService.getFacilitiesByVillageId(villageId));
    }

    @PutMapping("/{id}")
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Update a public facility",
            description = "Updates an existing public facility record. Requires authentication (USER or ADMIN)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Public facility updated successfully"),
            @ApiResponse(responseCode = "400", description = "Validation failed or malformed request body",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Public facility or referenced village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<PublicFacilityResponseDto> updatePublicFacility(
            @Parameter(description = "Unique identifier of the public facility", example = "1") @PathVariable Long id,
            @Valid @RequestBody PublicFacilityRequestDto requestDto) {
        return ResponseEntity.ok(publicFacilityService.updatePublicFacility(id, requestDto));
    }

    @DeleteMapping("/{id}")
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Delete a public facility (ADMIN only)",
            description = "Deletes a public facility record by ID. Requires ADMIN role."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Public facility deleted successfully", content = @Content),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Insufficient permissions - ADMIN role required",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Public facility not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<Void> deletePublicFacility(
            @Parameter(description = "Unique identifier of the public facility", example = "1") @PathVariable Long id) {
        publicFacilityService.deletePublicFacility(id);
        return ResponseEntity.noContent().build();
    }
}
