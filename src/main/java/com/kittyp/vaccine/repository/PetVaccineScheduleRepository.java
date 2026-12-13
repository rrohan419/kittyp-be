package com.kittyp.vaccine.repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.kittyp.vaccine.entity.PetVaccineSchedule;

import jakarta.persistence.LockModeType;

public interface PetVaccineScheduleRepository extends JpaRepository<PetVaccineSchedule, Long> {

    @EntityGraph(attributePaths = { "vaccine", "clinic" })
    List<PetVaccineSchedule> findByPet_UuidAndIsActiveTrue(String petUuid);

    @EntityGraph(attributePaths = "vaccine")
    @Query("""
            SELECT s FROM PetVaccineSchedule s
            WHERE s.pet.uuid = :petUuid AND s.isActive = true
              AND (s.completed = false OR s.completed IS NULL) AND s.dueDate <= :today
            """)
    List<PetVaccineSchedule> findPetDues(@Param("petUuid") String petUuid, @Param("today") LocalDate today);

    @EntityGraph(attributePaths = { "vaccine", "clinic" })
    @Query("""
            SELECT s FROM PetVaccineSchedule s LEFT JOIN s.clinic c
            WHERE s.pet.uuid = :petUuid AND s.isActive = true
              AND ((:completed = true AND s.completed = true)
                   OR (:completed = false AND (s.completed = false OR s.completed IS NULL)))
              AND (:clinic = 'all' OR (:clinic = '__unknown__' AND c IS NULL) OR c.uuid = :clinic)
            ORDER BY
              CASE WHEN :completed = false AND s.dueDate IS NULL THEN 1
                   WHEN :completed = true AND s.completedDate IS NULL THEN 1 ELSE 0 END,
              CASE WHEN :completed = false THEN s.dueDate ELSE NULL END ASC,
              CASE WHEN :completed = true THEN s.completedDate ELSE NULL END DESC,
              s.id ASC
            """)
    Page<PetVaccineSchedule> findParentPage(@Param("petUuid") String petUuid,
            @Param("completed") boolean completed, @Param("clinic") String clinic, Pageable pageable);

    @Query("""
            SELECT DISTINCT c.uuid AS uuid, c.name AS name FROM PetVaccineSchedule s LEFT JOIN s.clinic c
            WHERE s.pet.uuid = :petUuid AND s.isActive = true
            """)
    List<ParentVaccinationClinicProjection> findParentClinics(@Param("petUuid") String petUuid);

    @Query("""
            SELECT DISTINCT s.vaccine.id FROM PetVaccineSchedule s
            WHERE s.pet.uuid = :petUuid AND s.isActive = true
              AND (s.completed = false OR s.completed IS NULL)
              AND s.clinic IS NOT NULL AND s.vaccine.id IN :vaccineIds
              AND EXISTS (
                  SELECT other.id FROM PetVaccineSchedule other
                  WHERE other.pet.uuid = :petUuid AND other.isActive = true
                    AND (other.completed = false OR other.completed IS NULL)
                    AND other.vaccine = s.vaccine AND other.clinic IS NOT NULL
                    AND other.clinic <> s.clinic
              )
            """)
    List<Long> findOverlappingVaccineIds(@Param("petUuid") String petUuid,
            @Param("vaccineIds") List<Long> vaccineIds);

    List<PetVaccineSchedule> findByCompletedFalseAndDueDateLessThanEqualAndIsActiveTrue(LocalDate dueDate);

    Page<PetVaccineSchedule> findPageByCompletedFalseAndDueDateLessThanEqualAndIsActiveTrue(LocalDate dueDate, Pageable pageable);

    @EntityGraph(attributePaths = { "pet", "vaccine", "clinic" })
    @Query("""
            SELECT s FROM PetVaccineSchedule s
            WHERE s.clinic.id = :clinicId
              AND s.isActive = true
              AND (s.completed = false OR s.completed IS NULL)
              AND s.dueDate <= :until
            ORDER BY s.dueDate ASC, s.id ASC
            """)
    List<PetVaccineSchedule> findClinicDigestDue(
            @Param("clinicId") Long clinicId, @Param("until") LocalDate until);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT s FROM PetVaccineSchedule s
            WHERE s.completed = false
              AND s.isActive = true
              AND (s.reminderSent = false OR s.reminderSent IS NULL)
              AND s.dueDate BETWEEN :today AND :until
            ORDER BY s.dueDate, s.id
            """)
    List<PetVaccineSchedule> findPendingReminders(@Param("today") LocalDate today, @Param("until") LocalDate until);
}
