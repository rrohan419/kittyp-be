package com.kittyp.visit.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.kittyp.visit.entity.VisitPrescriptionAttachment;

public interface VisitPrescriptionAttachmentRepository
        extends JpaRepository<VisitPrescriptionAttachment, Long> {

    List<VisitPrescriptionAttachment> findByVisit_IdAndIsActiveTrueOrderByPageNumberAsc(Long visitId);

    Optional<VisitPrescriptionAttachment> findByUuidAndVisit_UuidAndIsActiveTrue(
            String uuid, String visitUuid);
}
