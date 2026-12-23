package com.kittyp.vetregistry.dao;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.kittyp.vetregistry.dto.VetRegistryModels.OfficialStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncRunStatus;
import com.kittyp.vetregistry.entity.DoctorRegistrationDecision;
import com.kittyp.vetregistry.entity.VeterinaryCouncil;
import com.kittyp.vetregistry.entity.VeterinaryRegistryRecord;
import com.kittyp.vetregistry.entity.VeterinaryRegistryRecordHistory;
import com.kittyp.vetregistry.entity.VeterinaryRegistrySyncRun;

public interface VeterinaryRegistryDao {

    List<VeterinaryCouncil> findAllActiveCouncils();

    Optional<VeterinaryCouncil> findCouncilById(Long id);

    Optional<VeterinaryCouncil> findCouncilByCode(String councilCode);

    List<VeterinaryCouncil> findActiveCouncilsByStateUtCode(String stateUtCode);

    VeterinaryCouncil saveCouncil(VeterinaryCouncil council);

    Optional<VeterinaryRegistryRecord> findRecordById(Long id);

    Optional<VeterinaryRegistryRecord> findRecordByCouncilAndNormalizedRegNo(
            Long councilId, String normalizedRegNo);

    List<VeterinaryRegistryRecord> findAllRecordsByCouncil(Long councilId);

    long countRecordsByCouncil(Long councilId);

    long countPresentRecordsByCouncil(Long councilId);

    long countConflictRecordsByCouncil(Long councilId);

    Page<VeterinaryRegistryRecord> searchRecords(
            Long councilId,
            OfficialStatus status,
            boolean conflictsOnly,
            boolean presentOnly,
            String search,
            Pageable pageable);

    VeterinaryRegistryRecord saveRecord(VeterinaryRegistryRecord record);

    List<VeterinaryRegistryRecord> saveAllRecords(List<VeterinaryRegistryRecord> records);

    VeterinaryRegistryRecordHistory saveHistory(VeterinaryRegistryRecordHistory history);

    List<VeterinaryRegistryRecordHistory> saveAllHistory(List<VeterinaryRegistryRecordHistory> histories);

    List<VeterinaryRegistryRecordHistory> findHistoryByRecordId(Long recordId);

    boolean hasRunningSync(Long councilId);

    VeterinaryRegistrySyncRun saveSyncRun(VeterinaryRegistrySyncRun syncRun);

    Page<VeterinaryRegistrySyncRun> searchSyncRuns(Long councilId, SyncRunStatus status, Pageable pageable);

    DoctorRegistrationDecision saveDecision(DoctorRegistrationDecision decision);

    List<DoctorRegistrationDecision> findDecisionsByDoctorProfileId(Long doctorProfileId);
}
