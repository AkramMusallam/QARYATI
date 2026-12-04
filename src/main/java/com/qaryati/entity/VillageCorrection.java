package com.qaryati.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "village_corrections")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VillageCorrection {
    public enum Field { EVENT_YEAR, POPULATION_COUNT }
    public enum Status { PENDING, APPROVED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Retain the review record even if the original record or village is deleted.
    @Column(nullable = false)
    private Long villageId;
    @Column(nullable = false)
    private Long targetId;
    @Column(nullable = false)
    private long targetVersion;
    @Column(nullable = false)
    private String targetLabel;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private Field field;
    private Integer previousValue;
    @Column(nullable = false)
    private int proposedValue;
    @Column(nullable = false, length = 500)
    private String evidenceUrl;
    @Column(nullable = false, length = 100)
    private String submittedBy;
    @Column(nullable = false)
    private Instant submittedAt;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;
    @Column(length = 100)
    private String reviewedBy;
    private Instant reviewedAt;
    @Column(length = 500)
    private String reviewNote;
    @Version
    @Column(nullable = false)
    private long version;
}
