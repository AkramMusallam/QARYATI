package com.qaryati.service;

import com.qaryati.dto.CorrectionDto;
import com.qaryati.dto.CorrectionDto.Decision;
import com.qaryati.dto.CorrectionDto.Review;
import com.qaryati.dto.CorrectionDto.Submission;
import com.qaryati.entity.HistoricalEvent;
import com.qaryati.entity.PopulationRecord;
import com.qaryati.entity.VillageCorrection;
import com.qaryati.entity.VillageCorrection.Status;
import com.qaryati.exception.ResourceNotFoundException;
import com.qaryati.repository.HistoricalEventRepository;
import com.qaryati.repository.PopulationRecordRepository;
import com.qaryati.repository.VillageCorrectionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.Instant;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class VillageCorrectionService {
    private final VillageCorrectionRepository corrections;
    private final HistoricalEventRepository events;
    private final PopulationRecordRepository populations;

    @Transactional
    public CorrectionDto submit(Submission submission, String author) {
        int value = submission.proposedValue();
        String evidence = validateEvidence(submission.evidenceUrl().strip());
        VillageCorrection.VillageCorrectionBuilder correction = VillageCorrection.builder()
                .field(submission.field()).targetId(submission.targetId()).proposedValue(value)
                .evidenceUrl(evidence).submittedBy(author).submittedAt(Instant.now()).status(Status.PENDING);

        switch (submission.field()) {
            case EVENT_YEAR -> {
                // Years use the proleptic calendar; negative years represent dates before year 1.
                if (value < -9999 || value > 9999) {
                    throw new IllegalArgumentException("Event year must be between -9999 and 9999");
                }
                HistoricalEvent event = events.findById(submission.targetId())
                        .orElseThrow(() -> new ResourceNotFoundException("Historical event not found"));
                correction.villageId(event.getVillage().getId()).targetLabel(event.getTitle())
                        .previousValue(event.getEventYear()).targetVersion(event.getVersion());
            }
            case POPULATION_COUNT -> {
                if (value < 0) {
                    throw new IllegalArgumentException("Population cannot be negative");
                }
                PopulationRecord record = populations.findById(submission.targetId())
                        .orElseThrow(() -> new ResourceNotFoundException("Population record not found"));
                correction.villageId(record.getVillage().getId()).targetLabel(record.getReferenceYear().toString())
                        .previousValue(record.getPopulationValue()).targetVersion(record.getVersion());
            }
        }

        VillageCorrection entry = correction.build();
        if (Objects.equals(entry.getPreviousValue(), value)) {
            throw new IllegalArgumentException("The proposed value must differ from the existing value");
        }
        return toDto(corrections.save(entry));
    }

    @Transactional(readOnly = true)
    public Page<CorrectionDto> mine(String author, Pageable pageable) {
        return corrections.findBySubmittedBy(author, pageable).map(this::toDto);
    }

    @Transactional(readOnly = true)
    public Page<CorrectionDto> queue(Status status, Pageable pageable) {
        return (status == null ? corrections.findAll(pageable) : corrections.findByStatus(status, pageable))
                .map(this::toDto);
    }

    @Transactional
    public CorrectionDto decide(Long id, Review review, String reviewer) {
        VillageCorrection correction = corrections.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Correction not found"));
        if (correction.getStatus() != Status.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This correction has already been reviewed");
        }
        String note = review.note() == null ? null : review.note().strip();
        if (review.decision() == Decision.APPROVE) {
            apply(correction);
            correction.setStatus(Status.APPROVED);
        } else {
            if (note == null || note.isEmpty()) {
                throw new IllegalArgumentException("Give a reason for rejecting the correction");
            }
            correction.setStatus(Status.REJECTED);
        }
        correction.setReviewedBy(reviewer);
        correction.setReviewedAt(Instant.now());
        correction.setReviewNote(note);
        return toDto(correction);
    }

    private void apply(VillageCorrection correction) {
        switch (correction.getField()) {
            case EVENT_YEAR -> {
                HistoricalEvent event = events.findById(correction.getTargetId()).orElseThrow(this::staleTarget);
                if (event.getVersion() != correction.getTargetVersion()) {
                    throw staleTarget();
                }
                event.setEventYear(correction.getProposedValue());
                event.setSourceReference(correction.getEvidenceUrl());
            }
            case POPULATION_COUNT -> {
                PopulationRecord record = populations.findById(correction.getTargetId()).orElseThrow(this::staleTarget);
                if (record.getVersion() != correction.getTargetVersion()) {
                    throw staleTarget();
                }
                record.setPopulationValue(correction.getProposedValue());
                record.setSourceInformation(correction.getEvidenceUrl());
            }
        }
    }

    private ResponseStatusException staleTarget() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "The original record changed or was removed. Reject this correction and submit a new one if needed.");
    }

    private String validateEvidence(String value) {
        URI uri = URI.create(value);
        if (uri.getHost() == null || uri.getUserInfo() != null
                || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
            throw new IllegalArgumentException("Evidence must be an HTTP or HTTPS URL");
        }
        return value;
    }

    private CorrectionDto toDto(VillageCorrection c) {
        return new CorrectionDto(c.getId(), c.getVillageId(), c.getTargetId(), c.getTargetLabel(), c.getField(),
                c.getPreviousValue(), c.getProposedValue(), c.getEvidenceUrl(), c.getSubmittedBy(),
                c.getSubmittedAt(), c.getStatus(), c.getReviewedBy(), c.getReviewedAt(), c.getReviewNote());
    }
}
