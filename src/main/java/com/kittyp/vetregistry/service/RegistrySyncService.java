package com.kittyp.vetregistry.service;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

import com.kittyp.vetregistry.dto.VetRegistryModels.CouncilAdminDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.CouncilPublicDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.OfficialStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.RecordHistoryDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.RegistryRecordDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncCandidateRow;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncRunDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncRunStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncTriggerType;
import com.kittyp.user.entity.User;

public interface RegistrySyncService {

    List<CouncilPublicDto> listPublicCouncils();

    List<CouncilAdminDto> listAdminCouncils();

    Page<RegistryRecordDto> searchRecords(
            String councilCode,
            OfficialStatus status,
            boolean conflictsOnly,
            boolean presentOnly,
            String search,
            Pageable pageable);

    List<RecordHistoryDto> getRecordHistory(Long recordId);

    Page<SyncRunDto> searchSyncRuns(String councilCode, SyncRunStatus status, Pageable pageable);

    SyncRunDto triggerManualSync(String councilCode, User adminUser);

    void runScheduledSyncs();

    SyncRunDto importFile(String councilCode, MultipartFile file, User adminUser);

    SyncRunDto ingestBatch(
            String councilCode,
            List<SyncCandidateRow> rawRows,
            SyncTriggerType triggerType,
            Long triggeredByUserId);
}
