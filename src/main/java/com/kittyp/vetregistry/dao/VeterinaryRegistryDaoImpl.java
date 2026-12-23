package com.kittyp.vetregistry.dao;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

import com.kittyp.vetregistry.dto.VetRegistryModels.OfficialStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncRunStatus;
import com.kittyp.vetregistry.entity.DoctorRegistrationDecision;
import com.kittyp.vetregistry.entity.VeterinaryCouncil;
import com.kittyp.vetregistry.entity.VeterinaryRegistryRecord;
import com.kittyp.vetregistry.entity.VeterinaryRegistryRecordHistory;
import com.kittyp.vetregistry.entity.VeterinaryRegistrySyncRun;
import com.kittyp.vetregistry.repository.DoctorRegistrationDecisionRepository;
import com.kittyp.vetregistry.repository.VeterinaryCouncilRepository;
import com.kittyp.vetregistry.repository.VeterinaryRegistryRecordHistoryRepository;
import com.kittyp.vetregistry.repository.VeterinaryRegistryRecordRepository;
import com.kittyp.vetregistry.repository.VeterinaryRegistrySyncRunRepository;

import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class VeterinaryRegistryDaoImpl implements VeterinaryRegistryDao {

    private final VeterinaryCouncilRepository councilRepository;
    private final VeterinaryRegistryRecordRepository recordRepository;
    private final VeterinaryRegistryRecordHistoryRepository historyRepository;
    private final VeterinaryRegistrySyncRunRepository syncRunRepository;
    private final DoctorRegistrationDecisionRepository decisionRepository;

    @Override
    public List<VeterinaryCouncil> findAllActiveCouncils() {
        return councilRepository.findByIsActiveTrueOrderByStateUtNameAscCouncilNameAsc();
    }

    @Override
    public Optional<VeterinaryCouncil> findCouncilById(Long id) {
        return id == null ? Optional.empty() : councilRepository.findById(id);
    }

    @Override
    public Optional<VeterinaryCouncil> findCouncilByCode(String councilCode) {
        if (councilCode == null || councilCode.isBlank()) {
            return Optional.empty();
        }
        return councilRepository.findByCouncilCodeIgnoreCase(councilCode.trim());
    }

    @Override
    public List<VeterinaryCouncil> findActiveCouncilsByStateUtCode(String stateUtCode) {
        if (stateUtCode == null || stateUtCode.isBlank()) {
            return List.of();
        }
        return councilRepository.findByStateUtCodeIgnoreCaseAndIsActiveTrueOrderByCouncilNameAsc(stateUtCode.trim());
    }

    @Override
    public VeterinaryCouncil saveCouncil(VeterinaryCouncil council) {
        return councilRepository.save(council);
    }

    @Override
    public Optional<VeterinaryRegistryRecord> findRecordById(Long id) {
        return id == null ? Optional.empty() : recordRepository.findById(id);
    }

    @Override
    public Optional<VeterinaryRegistryRecord> findRecordByCouncilAndNormalizedRegNo(
            Long councilId, String normalizedRegNo) {
        if (councilId == null || normalizedRegNo == null || normalizedRegNo.isBlank()) {
            return Optional.empty();
        }
        return recordRepository.findByCouncil_IdAndRegistrationNumberNormalized(councilId, normalizedRegNo);
    }

    @Override
    public List<VeterinaryRegistryRecord> findAllRecordsByCouncil(Long councilId) {
        return councilId == null ? List.of() : recordRepository.findByCouncil_Id(councilId);
    }

    @Override
    public long countRecordsByCouncil(Long councilId) {
        return recordRepository.countByCouncil_Id(councilId);
    }

    @Override
    public long countPresentRecordsByCouncil(Long councilId) {
        return recordRepository.countByCouncil_IdAndPresentInLatestSyncTrue(councilId);
    }

    @Override
    public long countConflictRecordsByCouncil(Long councilId) {
        return recordRepository.countByCouncil_IdAndHasSourceConflictTrue(councilId);
    }

    @Override
    public Page<VeterinaryRegistryRecord> searchRecords(
            Long councilId,
            OfficialStatus status,
            boolean conflictsOnly,
            boolean presentOnly,
            String search,
            Pageable pageable) {
        Specification<VeterinaryRegistryRecord> spec = (root, query, cb) -> {
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class) {
                root.fetch("council", JoinType.INNER);
            }
            List<Predicate> predicates = new ArrayList<>();
            if (councilId != null) {
                predicates.add(cb.equal(root.get("council").get("id"), councilId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("officialStatusNormalized"), status));
            }
            if (conflictsOnly) {
                predicates.add(cb.isTrue(root.get("hasSourceConflict")));
            }
            if (presentOnly) {
                predicates.add(cb.isTrue(root.get("presentInLatestSync")));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("registrationNumberRaw")), pattern),
                        cb.like(cb.lower(root.get("registrationNumberNormalized")), pattern),
                        cb.like(cb.lower(root.get("registeredNameRaw")), pattern)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return recordRepository.findAll(spec, pageable);
    }

    @Override
    public VeterinaryRegistryRecord saveRecord(VeterinaryRegistryRecord record) {
        return recordRepository.save(record);
    }

    @Override
    public List<VeterinaryRegistryRecord> saveAllRecords(List<VeterinaryRegistryRecord> records) {
        return recordRepository.saveAll(records);
    }

    @Override
    public VeterinaryRegistryRecordHistory saveHistory(VeterinaryRegistryRecordHistory history) {
        return historyRepository.save(history);
    }

    @Override
    public List<VeterinaryRegistryRecordHistory> saveAllHistory(List<VeterinaryRegistryRecordHistory> histories) {
        return historyRepository.saveAll(histories);
    }

    @Override
    public List<VeterinaryRegistryRecordHistory> findHistoryByRecordId(Long recordId) {
        return historyRepository.findByRegistryRecord_IdOrderByDetectedAtDescIdDesc(recordId);
    }

    @Override
    public boolean hasRunningSync(Long councilId) {
        return syncRunRepository.existsByCouncil_IdAndStatus(councilId, SyncRunStatus.RUNNING);
    }

    @Override
    public VeterinaryRegistrySyncRun saveSyncRun(VeterinaryRegistrySyncRun syncRun) {
        return syncRunRepository.save(syncRun);
    }

    @Override
    public Page<VeterinaryRegistrySyncRun> searchSyncRuns(
            Long councilId, SyncRunStatus status, Pageable pageable) {
        Specification<VeterinaryRegistrySyncRun> spec = (root, query, cb) -> {
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class) {
                root.fetch("council", JoinType.INNER);
            }
            List<Predicate> predicates = new ArrayList<>();
            if (councilId != null) {
                predicates.add(cb.equal(root.get("council").get("id"), councilId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return syncRunRepository.findAll(spec, pageable);
    }

    @Override
    public DoctorRegistrationDecision saveDecision(DoctorRegistrationDecision decision) {
        return decisionRepository.save(decision);
    }

    @Override
    public List<DoctorRegistrationDecision> findDecisionsByDoctorProfileId(Long doctorProfileId) {
        return decisionRepository.findByDoctorProfileIdOrderByCreatedAtDescIdDesc(doctorProfileId);
    }
}
