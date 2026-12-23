package com.kittyp.vetregistry.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.kittyp.vetregistry.entity.VeterinaryRegistryRecord;

public interface VeterinaryRegistryRecordRepository
        extends JpaRepository<VeterinaryRegistryRecord, Long>, JpaSpecificationExecutor<VeterinaryRegistryRecord> {

    Optional<VeterinaryRegistryRecord> findByCouncil_IdAndRegistrationNumberNormalized(
            Long councilId, String registrationNumberNormalized);

    List<VeterinaryRegistryRecord> findByCouncil_Id(Long councilId);

    long countByCouncil_Id(Long councilId);

    long countByCouncil_IdAndPresentInLatestSyncTrue(Long councilId);

    long countByCouncil_IdAndHasSourceConflictTrue(Long councilId);
}
