package com.qaryati.controller;

import com.qaryati.config.OpenApiConfig;
import com.qaryati.dto.ApiErrorResponse;
import com.qaryati.dto.CorrectionDto;
import com.qaryati.entity.VillageCorrection.Status;
import com.qaryati.service.VillageCorrectionService;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

@RestController
@RequestMapping("/api/v1/corrections")
@RequiredArgsConstructor
@Tag(name = "Village Corrections", description = "Peer-reviewed correction workflow for historical event years and population counts")
public class VillageCorrectionController {
    private final VillageCorrectionService corrections;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Submit a data correction proposal",
            description = "Submits a proposed correction to a historical event year or population record count with an HTTP/HTTPS evidence URL. Requires authentication (USER or ADMIN)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Correction proposal created with PENDING status"),
            @ApiResponse(responseCode = "400", description = "Validation failed, invalid evidence URL, out-of-range value, or unchanged value",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Target historical event or population record not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public CorrectionDto submit(@Valid @RequestBody CorrectionDto.Submission request, Principal user) {
        return corrections.submit(request, user.getName());
    }

    @GetMapping("/mine")
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "List corrections submitted by the current user",
            description = "Returns a paginated list of correction proposals submitted by the authenticated user, sorted newest first. Requires authentication (USER or ADMIN)."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "User correction proposals retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid page parameter",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public Page<CorrectionDto> mine(
            @Parameter(description = "Zero-based page index", example = "0") @RequestParam(defaultValue = "0") int page,
            Principal user) {
        return corrections.mine(user.getName(), correctionPage(page));
    }

    @GetMapping("/review")
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "List corrections in the review queue (ADMIN only)",
            description = "Returns a paginated review queue of correction proposals, optionally filtered by status. Requires ADMIN role."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Correction review queue retrieved successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid status or page parameter",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Insufficient permissions - ADMIN role required",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public Page<CorrectionDto> queue(
            @Parameter(description = "Optional correction status filter (PENDING, APPROVED, REJECTED)") @RequestParam(required = false) Status status,
            @Parameter(description = "Zero-based page index", example = "0") @RequestParam(defaultValue = "0") int page) {
        return corrections.queue(status, correctionPage(page));
    }

    @PutMapping("/{id}/decision")
    @SecurityRequirement(name = OpenApiConfig.SECURITY_SCHEME_NAME)
    @Operation(
            summary = "Approve or reject a correction proposal (ADMIN only)",
            description = "Approves and applies a pending correction (verifying optimistic lock version) or rejects it with a required reason note. Requires ADMIN role."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Correction decision recorded successfully"),
            @ApiResponse(responseCode = "400", description = "Validation failed or missing rejection reason",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Authentication required or invalid JWT token",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Insufficient permissions - ADMIN role required",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Correction proposal not found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Correction already reviewed or target record changed since submission",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public CorrectionDto decide(
            @Parameter(description = "Unique identifier of the correction proposal", example = "1") @PathVariable Long id,
            @Valid @RequestBody CorrectionDto.Review request,
            Principal reviewer) {
        return corrections.decide(id, request, reviewer.getName());
    }

    private PageRequest correctionPage(int page) {
        return PageRequest.of(page, 20, Sort.by(Sort.Direction.DESC, "id"));
    }
}
