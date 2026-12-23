package com.kittyp.doctor.dao;

import java.util.Collection;
import java.util.List;

import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.doctor.enums.DoctorStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels;

public interface DoctorProfileDao {

    DoctorProfile save(DoctorProfile doctorProfile);

    /**
     * Persists and flushes immediately, letting {@code DataIntegrityViolationException}
     * propagate unwrapped so callers can detect concurrent unique-constraint conflicts.
     */
    DoctorProfile saveAndFlush(DoctorProfile doctorProfile);

    DoctorProfile findByUserId(Long userId);

    DoctorProfile findByUuid(String uuid);

    List<DoctorProfile> findAllOrdered();

    List<DoctorProfile> findByStatus(DoctorStatus status);

    List<DoctorProfile> findByWhatsappBusinessAccountId(String whatsappBusinessAccountId);

    boolean existsActiveRegistrationClaimConflict(
            Long councilId,
            String normalizedRegistrationNumber,
            Collection<VetRegistryModels.VerificationStatus> statuses,
            Long excludeUserId);
}
