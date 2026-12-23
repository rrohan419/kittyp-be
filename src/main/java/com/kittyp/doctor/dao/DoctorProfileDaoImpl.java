package com.kittyp.doctor.dao;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Repository;

import com.kittyp.clinic.repository.ClinicDoctorRepository;
import com.kittyp.common.constants.ExceptionConstant;
import com.kittyp.common.exception.CustomException;
import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.doctor.enums.DoctorStatus;
import com.kittyp.doctor.repository.DoctorProfileRepository;
import com.kittyp.vetregistry.dto.VetRegistryModels;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class DoctorProfileDaoImpl implements DoctorProfileDao {

    private final DoctorProfileRepository doctorProfileRepository;
    private final ClinicDoctorRepository clinicDoctorRepository;
    private final Environment env;

    @Override
    public DoctorProfile save(DoctorProfile doctorProfile) {
        try {
            return doctorProfileRepository.save(doctorProfile);
        } catch (Exception e) {
            throw new CustomException(env.getProperty(ExceptionConstant.ERROR_DATABASE_OPERATION),
                    HttpStatus.INTERNAL_SERVER_ERROR, e);
        }
    }

    @Override
    public DoctorProfile saveAndFlush(DoctorProfile doctorProfile) {
        return doctorProfileRepository.saveAndFlush(doctorProfile);
    }

    @Override
    public boolean existsActiveRegistrationClaimConflict(
            Long councilId,
            String normalizedRegistrationNumber,
            Collection<VetRegistryModels.VerificationStatus> statuses,
            Long excludeUserId) {
        if (councilId == null || normalizedRegistrationNumber == null || normalizedRegistrationNumber.isBlank()) {
            return false;
        }
        if (excludeUserId == null) {
            return doctorProfileRepository.existsActiveRegistrationClaimConflict(
                    councilId, normalizedRegistrationNumber, statuses);
        }
        return doctorProfileRepository.existsActiveRegistrationClaimConflictExcludingUser(
                councilId, normalizedRegistrationNumber, statuses, excludeUserId);
    }

    @Override
    public DoctorProfile findByUserId(Long userId) {
        return doctorProfileRepository.findByUser_Id(userId);
    }

    @Override
    public DoctorProfile findByUuid(String uuid) {
        return doctorProfileRepository.findByUuid(uuid)
                .orElseThrow(() -> new CustomException("Doctor profile not found", HttpStatus.NOT_FOUND));
    }

    @Override
    public List<DoctorProfile> findAllOrdered() {
        return prioritize(doctorProfileRepository.findAllWithUserAndClinic());
    }

    @Override
    public List<DoctorProfile> findByStatus(DoctorStatus status) {
        return prioritize(doctorProfileRepository.findByStatusWithUserAndClinic(status));
    }

    @Override
    public List<DoctorProfile> findByWhatsappBusinessAccountId(String whatsappBusinessAccountId) {
        return doctorProfileRepository.findByWhatsappBusinessAccountId(whatsappBusinessAccountId);
    }

    private List<DoctorProfile> prioritize(List<DoctorProfile> profiles) {
        Set<Long> orgAffiliatedIds = clinicDoctorRepository.findActiveOrgAffiliatedDoctorIds();
        return profiles.stream()
                .sorted(Comparator
                        .comparing((DoctorProfile p) -> !isOrgClinicPriority(p, orgAffiliatedIds))
                        .thenComparing(DoctorProfile::getSubmittedAt,
                                Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    private boolean isOrgClinicPriority(DoctorProfile p, Set<Long> orgAffiliatedIds) {
        if (orgAffiliatedIds.contains(p.getId())) {
            return true;
        }
        if (p.getClinic() == null || p.getClinic().getOwner() == null || p.getUser() == null) {
            return false;
        }
        // Personal practice: owner is this doctor — not org priority
        if (java.util.Objects.equals(p.getClinic().getOwner().getId(), p.getUser().getId())) {
            return false;
        }
        return true;
    }
}
