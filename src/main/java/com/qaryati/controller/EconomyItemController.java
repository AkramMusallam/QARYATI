package com.qaryati.controller;

import com.qaryati.config.OpenApiConfig;
import com.qaryati.dto.ApiErrorResponse;
import com.qaryati.dto.EconomyItemRequestDto;
import com.qaryati.dto.EconomyItemResponseDto;
import com.qaryati.service.EconomyItemService;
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
@RequestMapping("/api/v1/economy-items")
@RequiredArgsConstructor
@Tag(name = "Agriculture & Local Economy", description = "Agricultural products, crops, traditional crafts, and local industries")
public class EconomyItemController {

    private final EconomyItemService economyItemService;

    @PostMapping
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Add an agricultural or economic item to a village",
            description = "Creates a new agricultural product, traditional craft, or local economy item for an existing village. Requires authentication (USER or ADMIN)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Economy item created successfully"),
            @ApiResponse(responseCode = "400", description = "Validation failed or malformed request body",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Referenced village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<EconomyItemResponseDto> addEconomyItem(@Valid @RequestBody EconomyItemRequestDto requestDto) {
        return new ResponseEntity<>(economyItemService.addEconomyItem(requestDto), HttpStatus.CREATED);
    }

    @GetMapping("/village/{villageId}")
    @Operation(
            summary = "Get all agricultural and economy items for a village",
            description = "Retrieves all agricultural products, crops, crafts, and local economy items for the specified village. Public endpoint."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Economy items retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid village ID format",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<List<EconomyItemResponseDto>> getEconomyItemsByVillageId(
            @Parameter(description = "Unique identifier of the village", example = "1") @PathVariable Long villageId) {
        return ResponseEntity.ok(economyItemService.getEconomyItemsByVillageId(villageId));
    }

    @PutMapping("/{id}")
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Update an agricultural or economy item",
            description = "Updates an existing agricultural or economic item record. Requires authentication (USER or ADMIN)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Economy item updated successfully"),
            @ApiResponse(responseCode = "400", description = "Validation failed or malformed request body",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Economy item or referenced village not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<EconomyItemResponseDto> updateEconomyItem(
            @Parameter(description = "Unique identifier of the economy item", example = "1") @PathVariable Long id,
            @Valid @RequestBody EconomyItemRequestDto requestDto) {
        return ResponseEntity.ok(economyItemService.updateEconomyItem(id, requestDto));
    }

    @DeleteMapping("/{id}")
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Delete an economy item (ADMIN only)",
            description = "Deletes an economy item record by ID. Requires ADMIN role."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Economy item deleted successfully", content = @Content),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Insufficient permissions - ADMIN role required",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Economy item not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<Void> deleteEconomyItem(
            @Parameter(description = "Unique identifier of the economy item", example = "1") @PathVariable Long id) {
        economyItemService.deleteEconomyItem(id);
        return ResponseEntity.noContent().build();
    }
}
