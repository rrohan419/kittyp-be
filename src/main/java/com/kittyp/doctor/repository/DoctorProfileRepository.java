package com.kittyp.doctor.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.doctor.enums.DoctorStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels;

public interface DoctorProfileRepository extends JpaRepository<DoctorProfile, Long> {

    DoctorProfile findByUser_Id(Long userId);

    @EntityGraph(attributePaths = "clinic")
    Optional<DoctorProfile> findWithClinicById(Long id);

    @EntityGraph(attributePaths = { "user", "clinic" })
    Optional<DoctorProfile> findByUuid(String uuid);

    boolean existsByUuid(String uuid);

    @EntityGraph(attributePaths = { "user", "clinic" })
    @Query("select p from DoctorProfile p")
    List<DoctorProfile> findAllWithUserAndClinic();

    @EntityGraph(attributePaths = { "user", "clinic" })
    @Query("select p from DoctorProfile p where p.status = :status")
    List<DoctorProfile> findByStatusWithUserAndClinic(@Param("status") DoctorStatus status);

    List<DoctorProfile> findAllByOrderBySubmittedAtDesc();

    List<DoctorProfile> findByStatusOrderBySubmittedAtDesc(DoctorStatus status);

    long countByStatusIn(Collection<DoctorStatus> statuses);

    List<DoctorProfile> findByWhatsappBusinessAccountId(String whatsappBusinessAccountId);

    @Query("""
            select count(p) > 0 from DoctorProfile p
            where p.isActive = true
              and p.registrationCouncilId = :councilId
              and p.registrationNumberNormalized = :normalized
              and p.registrationVerificationStatus in :statuses
            """)
    boolean existsActiveRegistrationClaimConflict(
            @Param("councilId") Long councilId,
            @Param("normalized") String normalized,
            @Param("statuses") Collection<VetRegistryModels.VerificationStatus> statuses);

    @Query("""
            select count(p) > 0 from DoctorProfile p
            where p.isActive = true
              and p.registrationCouncilId = :councilId
              and p.registrationNumberNormalized = :normalized
              and p.registrationVerificationStatus in :statuses
              and p.user.id <> :excludeUserId
            """)
    boolean existsActiveRegistrationClaimConflictExcludingUser(
            @Param("councilId") Long councilId,
            @Param("normalized") String normalized,
            @Param("statuses") Collection<VetRegistryModels.VerificationStatus> statuses,
            @Param("excludeUserId") Long excludeUserId);
}
