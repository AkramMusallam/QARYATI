package com.qaryati.controller;

import com.qaryati.config.OpenApiConfig;
import com.qaryati.dto.ApiErrorResponse;
import com.qaryati.dto.PopulationRecordRequestDto;
import com.qaryati.dto.PopulationRecordResponseDto;
import com.qaryati.service.PopulationRecordService;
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
@RequestMapping("/api/v1/population-records")
@RequiredArgsConstructor
@Tag(name = "Population Records", description = "Historical and census population records per village with source provenance")
public class PopulationRecordController {
    private final PopulationRecordService populationRecordService;

    @PostMapping
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Add a population record to a village",
            description = "Records a population count for a village and reference year. Only one record per village and reference year is allowed. Requires authentication (USER or ADMIN)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Population record created successfully"),
            @ApiResponse(responseCode = "400", description = "Validation failed or malformed request body",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Referenced village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "A population record already exists for this village and reference year",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<PopulationRecordResponseDto> addPopulationRecord(@Valid @RequestBody PopulationRecordRequestDto requestDto) {
        return new ResponseEntity<>(populationRecordService.addPopulationRecord(requestDto), HttpStatus.CREATED);
    }

    @GetMapping("/village/{villageId}")
    @Operation(
            summary = "Get population records for a village",
            description = "Retrieves all population records for the specified village ordered by reference year descending. Public endpoint."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Population records retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid village ID format",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<List<PopulationRecordResponseDto>> getRecordsByVillageId(
            @Parameter(description = "Unique identifier of the village", example = "1") @PathVariable Long villageId) {
        return ResponseEntity.ok(populationRecordService.getRecordsByVillageId(villageId));
    }

    @PutMapping("/{id}")
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Update a population record (ADMIN only)",
            description = "Updates an existing population record. Requires ADMIN role; non-admin contributors must submit a correction via POST /api/v1/corrections."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Population record updated successfully"),
            @ApiResponse(responseCode = "400", description = "Validation failed or malformed request body",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Insufficient permissions - ADMIN role required",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Population record or referenced village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Duplicate village/year combination or concurrent update conflict",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<PopulationRecordResponseDto> updatePopulationRecord(
            @Parameter(description = "Unique identifier of the population record", example = "1") @PathVariable Long id,
            @Valid @RequestBody PopulationRecordRequestDto requestDto) {
        return ResponseEntity.ok(populationRecordService.updatePopulationRecord(id, requestDto));
    }

    @DeleteMapping("/{id}")
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Delete a population record (ADMIN only)",
            description = "Deletes a population record by ID. Requires ADMIN role."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Population record deleted successfully", content = @Content),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Insufficient permissions - ADMIN role required",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Population record not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<Void> deletePopulationRecord(
            @Parameter(description = "Unique identifier of the population record", example = "1") @PathVariable Long id) {
        populationRecordService.deletePopulationRecord(id);
        return ResponseEntity.noContent().build();
    }
}
