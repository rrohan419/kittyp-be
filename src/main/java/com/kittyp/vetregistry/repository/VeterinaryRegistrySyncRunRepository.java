package com.kittyp.vetregistry.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.kittyp.vetregistry.dto.VetRegistryModels.SyncRunStatus;
import com.kittyp.vetregistry.entity.VeterinaryRegistrySyncRun;

public interface VeterinaryRegistrySyncRunRepository
        extends JpaRepository<VeterinaryRegistrySyncRun, Long>, JpaSpecificationExecutor<VeterinaryRegistrySyncRun> {

    boolean existsByCouncil_IdAndStatus(Long councilId, SyncRunStatus status);

    List<VeterinaryRegistrySyncRun> findByCouncil_IdOrderByStartedAtDescIdDesc(Long councilId);
}
