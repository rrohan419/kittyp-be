package com.kittyp.vetregistry.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.kittyp.vetregistry.entity.VeterinaryCouncil;

public interface VeterinaryCouncilRepository extends JpaRepository<VeterinaryCouncil, Long> {

    Optional<VeterinaryCouncil> findByCouncilCodeIgnoreCase(String councilCode);

    List<VeterinaryCouncil> findByStateUtCodeIgnoreCaseAndIsActiveTrueOrderByCouncilNameAsc(String stateUtCode);

    List<VeterinaryCouncil> findByIsActiveTrueOrderByStateUtNameAscCouncilNameAsc();
}
