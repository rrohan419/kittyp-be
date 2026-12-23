package com.kittyp.vetregistry.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.kittyp.vetregistry.entity.DoctorRegistrationDecision;

public interface DoctorRegistrationDecisionRepository extends JpaRepository<DoctorRegistrationDecision, Long> {

    List<DoctorRegistrationDecision> findByDoctorProfileIdOrderByCreatedAtDescIdDesc(Long doctorProfileId);
}
