package com.qaryati.dto;

import com.qaryati.entity.VillageCorrection.Field;
import com.qaryati.entity.VillageCorrection.Status;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public record CorrectionDto(Long id, Long villageId, Long targetId, String targetLabel, Field field,
                            Integer previousValue, int proposedValue, String evidenceUrl,
                            String submittedBy, Instant submittedAt, Status status,
                            String reviewedBy, Instant reviewedAt, String reviewNote) {
    public record Submission(@NotNull Field field, @NotNull @Positive Long targetId,
                             @NotNull Integer proposedValue, @NotBlank @Size(max = 500) String evidenceUrl) { }

    public record Review(@NotNull Decision decision, @Size(max = 500) String note) { }

    public enum Decision { APPROVE, REJECT }
}
