package com.qaryati.repository;

import com.qaryati.entity.VillageCorrection;
import com.qaryati.entity.VillageCorrection.Status;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VillageCorrectionRepository extends JpaRepository<VillageCorrection, Long> {
    Page<VillageCorrection> findBySubmittedBy(String submittedBy, Pageable pageable);
    Page<VillageCorrection> findByStatus(Status status, Pageable pageable);
}
