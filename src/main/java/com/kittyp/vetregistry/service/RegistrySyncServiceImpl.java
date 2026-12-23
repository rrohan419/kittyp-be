package com.kittyp.vetregistry.service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.kittyp.common.exception.CustomException;
import com.kittyp.user.entity.User;
import com.kittyp.vetregistry.dao.VeterinaryRegistryDao;
import com.kittyp.vetregistry.dto.VetRegistryModels.CouncilAdminDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.CouncilPublicDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.HistoryChangeType;
import com.kittyp.vetregistry.dto.VetRegistryModels.OfficialStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.RecordHistoryDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.RegistryRecordDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncCandidateRow;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncRunDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncRunStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncTriggerType;
import com.kittyp.vetregistry.entity.VeterinaryCouncil;
import com.kittyp.vetregistry.entity.VeterinaryRegistryRecord;
import com.kittyp.vetregistry.entity.VeterinaryRegistryRecordHistory;
import com.kittyp.vetregistry.entity.VeterinaryRegistrySyncRun;
import com.kittyp.vetregistry.util.RegistrationNumberNormalizer;
import com.kittyp.vetregistry.util.RegistryFileParser;
import com.kittyp.vetregistry.util.VeterinarianNameMatcher;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class RegistrySyncServiceImpl implements RegistrySyncService {

    private static final int DROP_FUSE_MIN_EXISTING = 20;
    private static final double DROP_FUSE_RATIO = 0.50;

    private final VeterinaryRegistryDao registryDao;
    private final Map<String, CouncilRegistrySourceAdapter> adaptersByCode;

    public RegistrySyncServiceImpl(
            VeterinaryRegistryDao registryDao,
            List<CouncilRegistrySourceAdapter> adapters) {
        this.registryDao = registryDao;
        this.adaptersByCode = new HashMap<>();
        if (adapters != null) {
            for (CouncilRegistrySourceAdapter adapter : adapters) {
                this.adaptersByCode.put(adapter.councilCode().toUpperCase(Locale.ROOT), adapter);
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<CouncilPublicDto> listPublicCouncils() {
        return registryDao.findAllActiveCouncils().stream()
                .map(c -> new CouncilPublicDto(
                        c.getId(),
                        c.getCouncilCode(),
                        c.getStateUtCode(),
                        c.getStateUtName(),
                        c.getCouncilName(),
                        c.isIntegrationEnabled(),
                        c.getRegNoPrefix(),
                        c.getFreshnessDays()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CouncilAdminDto> listAdminCouncils() {
        LocalDateTime now = LocalDateTime.now();
        return registryDao.findAllActiveCouncils().stream()
                .map(c -> new CouncilAdminDto(
                        c.getId(),
                        c.getCouncilCode(),
                        c.getStateUtCode(),
                        c.getStateUtName(),
                        c.getCouncilName(),
                        c.getOfficialWebsite(),
                        c.getCoverageCategory(),
                        c.isIntegrationEnabled(),
                        c.getSyncMode(),
                        c.getSyncCron(),
                        c.getFreshnessDays(),
                        c.getRegNoPrefix(),
                        c.getRegNoFormatRegex(),
                        c.getLastSuccessfulSyncAt(),
                        isStale(c, now),
                        registryDao.countRecordsByCouncil(c.getId()),
                        registryDao.countPresentRecordsByCouncil(c.getId()),
                        registryDao.countConflictRecordsByCouncil(c.getId())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<RegistryRecordDto> searchRecords(
            String councilCode,
            OfficialStatus status,
            boolean conflictsOnly,
            boolean presentOnly,
            String search,
            Pageable pageable) {
        Long councilId = resolveOptionalCouncilId(councilCode);
        return registryDao.searchRecords(councilId, status, conflictsOnly, presentOnly, search, pageable)
                .map(this::toRecordDto);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecordHistoryDto> getRecordHistory(Long recordId) {
        if (registryDao.findRecordById(recordId).isEmpty()) {
            throw new CustomException("Registry record not found.", HttpStatus.NOT_FOUND);
        }
        return registryDao.findHistoryByRecordId(recordId).stream()
                .map(h -> new RecordHistoryDto(
                        h.getId(),
                        h.getRegistryRecord().getId(),
                        h.getSyncRun() != null ? h.getSyncRun().getId() : null,
                        h.getChangeType(),
                        h.getPreviousNameRaw(),
                        h.getNewNameRaw(),
                        h.getPreviousStatusRaw(),
                        h.getNewStatusRaw(),
                        h.getPreviousCategory(),
                        h.getNewCategory(),
                        h.getPreviousPresentFlag(),
                        h.getNewPresentFlag(),
                        h.getDetails(),
                        h.getDetectedAt()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<SyncRunDto> searchSyncRuns(String councilCode, SyncRunStatus status, Pageable pageable) {
        Long councilId = resolveOptionalCouncilId(councilCode);
        return registryDao.searchSyncRuns(councilId, status, pageable).map(this::toSyncRunDto);
    }

    @Override
    public SyncRunDto triggerManualSync(String councilCode, User adminUser) {
        VeterinaryCouncil council = requireCouncil(councilCode);
        CouncilRegistrySourceAdapter adapter = adaptersByCode.get(council.getCouncilCode().toUpperCase(Locale.ROOT));
        if (adapter == null) {
            throw new CustomException(
                    "No automated source adapter is configured for council " + council.getCouncilCode() + ".",
                    HttpStatus.BAD_REQUEST);
        }
        if (!adapter.isEnabled()) {
            throw new CustomException(
                    "Automated sync adapter for " + council.getCouncilCode()
                            + " is disabled until official collection permission is confirmed.",
                    HttpStatus.CONFLICT);
        }
        return executeAdapterSync(council, adapter, SyncTriggerType.MANUAL_ADMIN,
                adminUser != null ? adminUser.getId() : null);
    }

    @Override
    public void runScheduledSyncs() {
        for (VeterinaryCouncil council : registryDao.findAllActiveCouncils()) {
            if (!council.isIntegrationEnabled()) {
                continue;
            }
            CouncilRegistrySourceAdapter adapter = adaptersByCode.get(council.getCouncilCode().toUpperCase(Locale.ROOT));
            if (adapter == null || !adapter.isEnabled()) {
                continue;
            }
            try {
                executeAdapterSync(council, adapter, SyncTriggerType.SCHEDULED, null);
            } catch (RuntimeException e) {
                log.warn("Scheduled sync failed for council {}: {}", council.getCouncilCode(), e.getMessage());
            }
        }
    }

    @Override
    public SyncRunDto importFile(String councilCode, MultipartFile file, User adminUser) {
        if (file == null || file.isEmpty()) {
            throw new CustomException("Upload file is required.", HttpStatus.BAD_REQUEST);
        }
        if (file.getSize() > RegistryFileParser.MAX_UPLOAD_BYTES) {
            throw new CustomException("Upload file exceeds 15 MB limit.", HttpStatus.BAD_REQUEST);
        }
        VeterinaryCouncil council = requireCouncil(councilCode);
        List<SyncCandidateRow> rows;
        try {
            rows = RegistryFileParser.parse(file.getInputStream(), file.getOriginalFilename(), council.getCouncilCode());
        } catch (IOException e) {
            throw new CustomException("Failed to read uploaded file.", HttpStatus.BAD_REQUEST, e);
        }
        return ingestBatch(councilCode, rows, SyncTriggerType.CSV_UPLOAD,
                adminUser != null ? adminUser.getId() : null);
    }

    @Override
    @Transactional
    public SyncRunDto ingestBatch(
            String councilCode,
            List<SyncCandidateRow> rawRows,
            SyncTriggerType triggerType,
            Long triggeredByUserId) {
        VeterinaryCouncil council = requireCouncil(councilCode);
        if (registryDao.hasRunningSync(council.getId())) {
            throw new CustomException(
                    "A synchronization run is already in progress for " + council.getCouncilCode() + ".",
                    HttpStatus.CONFLICT);
        }
        LocalDateTime startedAt = LocalDateTime.now();
        VeterinaryRegistrySyncRun syncRun = registryDao.saveSyncRun(VeterinaryRegistrySyncRun.builder()
                .council(council)
                .triggerType(triggerType)
                .triggeredByUserId(triggeredByUserId)
                .status(SyncRunStatus.RUNNING)
                .startedAt(startedAt)
                .recordsFetched(rawRows == null ? 0 : rawRows.size())
                .build());

        try {
            return applyBatch(council, syncRun, rawRows == null ? List.of() : rawRows, startedAt);
        } catch (RuntimeException e) {
            log.warn("Registry sync run {} failed for council {}: {}",
                    syncRun.getId(), council.getCouncilCode(), e.getClass().getSimpleName());
            syncRun.setStatus(SyncRunStatus.FAILED);
            syncRun.setCompletedAt(LocalDateTime.now());
            syncRun.setErrorSummary(truncate(safeMessage(e), 2000));
            return toSyncRunDto(registryDao.saveSyncRun(syncRun));
        }
    }

    private SyncRunDto executeAdapterSync(
            VeterinaryCouncil council,
            CouncilRegistrySourceAdapter adapter,
            SyncTriggerType triggerType,
            Long triggeredByUserId) {
        if (registryDao.hasRunningSync(council.getId())) {
            throw new CustomException(
                    "A synchronization run is already in progress for " + council.getCouncilCode() + ".",
                    HttpStatus.CONFLICT);
        }
        List<SyncCandidateRow> fetched;
        try {
            fetched = adapter.fetchAll(council);
        } catch (RuntimeException e) {
            LocalDateTime now = LocalDateTime.now();
            VeterinaryRegistrySyncRun failedRun = registryDao.saveSyncRun(VeterinaryRegistrySyncRun.builder()
                    .council(council)
                    .triggerType(triggerType)
                    .triggeredByUserId(triggeredByUserId)
                    .status(SyncRunStatus.FAILED)
                    .startedAt(now)
                    .completedAt(now)
                    .errorSummary(truncate(safeMessage(e), 2000))
                    .build());
            log.warn("Registry adapter fetch failed for {}: {}", council.getCouncilCode(), e.getMessage());
            return toSyncRunDto(failedRun);
        }
        return ingestBatch(council.getCouncilCode(), fetched, triggerType, triggeredByUserId);
    }

    private SyncRunDto applyBatch(
            VeterinaryCouncil council,
            VeterinaryRegistrySyncRun syncRun,
            List<SyncCandidateRow> rawRows,
            LocalDateTime now) {
        int skippedJunk = 0;
        Map<String, List<NormalizedCandidate>> grouped = new LinkedHashMap<>();

        for (SyncCandidateRow row : rawRows) {
            String rawRegNo = row.registrationNumberRaw();
            String rawName = row.registeredNameRaw();
            String normalizedRegNo = RegistrationNumberNormalizer.normalizeForCouncil(council, rawRegNo);
            if (RegistrationNumberNormalizer.isJunkRegistrationNumber(rawRegNo, normalizedRegNo)
                    || VeterinarianNameMatcher.isJunkName(rawName)) {
                skippedJunk++;
                continue;
            }
            String cleanName = rawName.trim().replaceAll("\\s+", " ");
            String nameKey = VeterinarianNameMatcher.canonicalSortedKey(cleanName);
            String category = normalizeOptional(row.registrationCategory(), 40);
            String statusRaw = normalizeOptional(row.officialStatusRaw(), 64);
            OfficialStatus statusNorm = row.officialStatusOverride() != null
                    ? row.officialStatusOverride()
                    : mapOfficialStatus(statusRaw, category);
            String sourceId = normalizeOptional(row.sourceRecordId(), 64);

            grouped.computeIfAbsent(normalizedRegNo, k -> new ArrayList<>())
                    .add(new NormalizedCandidate(
                            truncate(rawRegNo.trim(), 100),
                            truncate(normalizedRegNo, 100),
                            truncate(cleanName, 255),
                            truncate(nameKey, 255),
                            category,
                            statusRaw,
                            statusNorm,
                            sourceId));
        }

        List<VeterinaryRegistryRecord> existingRecords = registryDao.findAllRecordsByCouncil(council.getId());
        long existingPresentCount = existingRecords.stream()
                .filter(VeterinaryRegistryRecord::isPresentInLatestSync)
                .count();

        // Safety fuse: abort instead of marking massive chunks missing on truncated/broken fetches.
        if (existingPresentCount >= DROP_FUSE_MIN_EXISTING
                && grouped.size() < existingPresentCount * DROP_FUSE_RATIO) {
            syncRun.setStatus(SyncRunStatus.FAILED);
            syncRun.setCompletedAt(LocalDateTime.now());
            syncRun.setRecordsSkippedJunk(skippedJunk);
            syncRun.setErrorSummary("Safety fuse triggered: valid rows (" + grouped.size()
                    + ") dropped below 50% of previously present records (" + existingPresentCount
                    + "). Existing records were left untouched.");
            return toSyncRunDto(registryDao.saveSyncRun(syncRun));
        }

        Map<String, VeterinaryRegistryRecord> existingByKey = new HashMap<>();
        for (VeterinaryRegistryRecord existing : existingRecords) {
            existingByKey.put(existing.getRegistrationNumberNormalized(), existing);
        }

        int inserted = 0;
        int updated = 0;
        int unchanged = 0;
        int missing = 0;
        int conflicts = 0;
        List<VeterinaryRegistryRecord> toSave = new ArrayList<>();
        List<VeterinaryRegistryRecordHistory> historyToSave = new ArrayList<>();

        for (Map.Entry<String, List<NormalizedCandidate>> entry : grouped.entrySet()) {
            String key = entry.getKey();
            List<NormalizedCandidate> candidates = entry.getValue();
            boolean batchConflict = hasConflict(candidates);
            NormalizedCandidate winner = candidates.get(0);
            VeterinaryRegistryRecord existing = existingByKey.remove(key);

            if (batchConflict) {
                conflicts++;
                String detail = truncate(describeConflict(candidates), 1000);
                if (existing == null) {
                    VeterinaryRegistryRecord rec = registryDao.saveRecord(VeterinaryRegistryRecord.builder()
                            .council(council)
                            .registrationNumberRaw(winner.regNoRaw)
                            .registrationNumberNormalized(winner.regNoNormalized)
                            .registeredNameRaw(winner.nameRaw)
                            .registeredNameNormalized(winner.nameNormalized)
                            .registrationCategory(winner.category)
                            .officialStatusRaw(winner.statusRaw)
                            .officialStatusNormalized(winner.statusNormalized)
                            .sourceRecordId(winner.sourceRecordId)
                            .presentInLatestSync(true)
                            .hasSourceConflict(true)
                            .conflictDetails(detail)
                            .firstImportedAt(now)
                            .lastSeenAt(now)
                            .lastSourceVerifiedAt(now)
                            .lastChangeDetectedAt(now)
                            .build());
                    historyToSave.add(VeterinaryRegistryRecordHistory.builder()
                            .registryRecord(rec)
                            .syncRun(syncRun)
                            .changeType(HistoryChangeType.CONFLICT_DETECTED)
                            .newNameRaw(winner.nameRaw)
                            .newStatusRaw(winner.statusRaw)
                            .newCategory(winner.category)
                            .newPresentFlag(true)
                            .details(detail)
                            .detectedAt(now)
                            .build());
                    inserted++;
                } else {
                    existing.setHasSourceConflict(true);
                    existing.setConflictDetails(detail);
                    existing.setLastSeenAt(now);
                    existing.setPresentInLatestSync(true);
                    existing.setLastChangeDetectedAt(now);
                    toSave.add(existing);
                    historyToSave.add(VeterinaryRegistryRecordHistory.builder()
                            .registryRecord(existing)
                            .syncRun(syncRun)
                            .changeType(HistoryChangeType.CONFLICT_DETECTED)
                            .previousNameRaw(existing.getRegisteredNameRaw())
                            .newNameRaw(winner.nameRaw)
                            .previousStatusRaw(existing.getOfficialStatusRaw())
                            .newStatusRaw(winner.statusRaw)
                            .previousCategory(existing.getRegistrationCategory())
                            .newCategory(winner.category)
                            .previousPresentFlag(true)
                            .newPresentFlag(true)
                            .details(detail)
                            .detectedAt(now)
                            .build());
                }
                continue;
            }

            if (existing == null) {
                VeterinaryRegistryRecord rec = registryDao.saveRecord(VeterinaryRegistryRecord.builder()
                        .council(council)
                        .registrationNumberRaw(winner.regNoRaw)
                        .registrationNumberNormalized(winner.regNoNormalized)
                        .registeredNameRaw(winner.nameRaw)
                        .registeredNameNormalized(winner.nameNormalized)
                        .registrationCategory(winner.category)
                        .officialStatusRaw(winner.statusRaw)
                        .officialStatusNormalized(winner.statusNormalized)
                        .sourceRecordId(winner.sourceRecordId)
                        .presentInLatestSync(true)
                        .hasSourceConflict(false)
                        .firstImportedAt(now)
                        .lastSeenAt(now)
                        .lastSourceVerifiedAt(now)
                        .build());
                historyToSave.add(VeterinaryRegistryRecordHistory.builder()
                        .registryRecord(rec)
                        .syncRun(syncRun)
                        .changeType(HistoryChangeType.CREATED)
                        .newNameRaw(winner.nameRaw)
                        .newStatusRaw(winner.statusRaw)
                        .newCategory(winner.category)
                        .newPresentFlag(true)
                        .detectedAt(now)
                        .build());
                inserted++;
                continue;
            }

            boolean wasMissing = !existing.isPresentInLatestSync();
            boolean changed = !Objects.equals(existing.getRegisteredNameRaw(), winner.nameRaw)
                    || !Objects.equals(existing.getOfficialStatusRaw(), winner.statusRaw)
                    || existing.getOfficialStatusNormalized() != winner.statusNormalized
                    || !Objects.equals(existing.getRegistrationCategory(), winner.category)
                    || existing.isHasSourceConflict();

            if (wasMissing || changed) {
                HistoryChangeType changeType = wasMissing ? HistoryChangeType.REAPPEARED : HistoryChangeType.UPDATED;
                historyToSave.add(VeterinaryRegistryRecordHistory.builder()
                        .registryRecord(existing)
                        .syncRun(syncRun)
                        .changeType(changeType)
                        .previousNameRaw(existing.getRegisteredNameRaw())
                        .newNameRaw(winner.nameRaw)
                        .previousStatusRaw(existing.getOfficialStatusRaw())
                        .newStatusRaw(winner.statusRaw)
                        .previousCategory(existing.getRegistrationCategory())
                        .newCategory(winner.category)
                        .previousPresentFlag(existing.isPresentInLatestSync())
                        .newPresentFlag(true)
                        .detectedAt(now)
                        .build());
                existing.setRegisteredNameRaw(winner.nameRaw);
                existing.setRegisteredNameNormalized(winner.nameNormalized);
                existing.setRegistrationCategory(winner.category);
                existing.setOfficialStatusRaw(winner.statusRaw);
                existing.setOfficialStatusNormalized(winner.statusNormalized);
                existing.setSourceRecordId(winner.sourceRecordId != null ? winner.sourceRecordId : existing.getSourceRecordId());
                existing.setPresentInLatestSync(true);
                existing.setHasSourceConflict(false);
                existing.setConflictDetails(null);
                existing.setLastChangeDetectedAt(now);
                updated++;
            } else {
                unchanged++;
            }
            existing.setLastSeenAt(now);
            existing.setLastSourceVerifiedAt(now);
            toSave.add(existing);
        }

        // Historical preservation: NEVER physically delete records absent from a later sync.
        for (VeterinaryRegistryRecord absent : existingByKey.values()) {
            if (absent.isPresentInLatestSync()) {
                absent.setPresentInLatestSync(false);
                absent.setLastChangeDetectedAt(now);
                toSave.add(absent);
                historyToSave.add(VeterinaryRegistryRecordHistory.builder()
                        .registryRecord(absent)
                        .syncRun(syncRun)
                        .changeType(HistoryChangeType.MISSING_FROM_SYNC)
                        .previousNameRaw(absent.getRegisteredNameRaw())
                        .previousStatusRaw(absent.getOfficialStatusRaw())
                        .previousCategory(absent.getRegistrationCategory())
                        .previousPresentFlag(true)
                        .newPresentFlag(false)
                        .detectedAt(now)
                        .build());
                missing++;
            }
        }

        if (!toSave.isEmpty()) {
            registryDao.saveAllRecords(toSave);
        }
        if (!historyToSave.isEmpty()) {
            registryDao.saveAllHistory(historyToSave);
        }

        SyncRunStatus finalStatus = conflicts > 0 ? SyncRunStatus.PARTIAL_SUCCESS : SyncRunStatus.SUCCESS;
        syncRun.setStatus(finalStatus);
        syncRun.setCompletedAt(LocalDateTime.now());
        syncRun.setRecordsInserted(inserted);
        syncRun.setRecordsUpdated(updated);
        syncRun.setRecordsUnchanged(unchanged);
        syncRun.setRecordsMissing(missing);
        syncRun.setRecordsConflicts(conflicts);
        syncRun.setRecordsSkippedJunk(skippedJunk);
        registryDao.saveSyncRun(syncRun);

        council.setLastSuccessfulSyncAt(now);
        registryDao.saveCouncil(council);

        log.info("Registry sync run {} completed for {}: status={} fetched={} inserted={} updated={} unchanged={} missing={} conflicts={} skippedJunk={}",
                syncRun.getId(), council.getCouncilCode(), finalStatus, rawRows.size(),
                inserted, updated, unchanged, missing, conflicts, skippedJunk);
        return toSyncRunDto(syncRun);
    }

    static OfficialStatus mapOfficialStatus(String rawStatus, String category) {
        if (category != null && category.equalsIgnoreCase("PROVISIONAL")) {
            return OfficialStatus.PROVISIONAL;
        }
        if (rawStatus == null || rawStatus.isBlank()) {
            return OfficialStatus.UNKNOWN;
        }
        String norm = rawStatus.trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "valid", "active", "registered", "approved" -> OfficialStatus.ACTIVE;
            case "provisional", "temp", "temporary" -> OfficialStatus.PROVISIONAL;
            case "suspended" -> OfficialStatus.SUSPENDED;
            case "cancelled", "canceled", "removed", "deregistered", "struck off" -> OfficialStatus.CANCELLED;
            case "inactive", "expired", "lapsed" -> OfficialStatus.INACTIVE;
            default -> OfficialStatus.UNKNOWN;
        };
    }

    static boolean isStale(VeterinaryCouncil council, LocalDateTime now) {
        if (council == null || council.getLastSuccessfulSyncAt() == null) {
            return true;
        }
        int days = Math.max(1, council.getFreshnessDays());
        return council.getLastSuccessfulSyncAt().plusDays(days).isBefore(now);
    }

    private static boolean hasConflict(List<NormalizedCandidate> candidates) {
        if (candidates.size() <= 1) {
            return false;
        }
        NormalizedCandidate first = candidates.get(0);
        for (int i = 1; i < candidates.size(); i++) {
            NormalizedCandidate other = candidates.get(i);
            if (!Objects.equals(first.nameNormalized, other.nameNormalized)
                    || first.statusNormalized != other.statusNormalized
                    || !Objects.equals(first.category, other.category)) {
                return true;
            }
        }
        return false;
    }

    private static String describeConflict(List<NormalizedCandidate> candidates) {
        List<String> summaries = new ArrayList<>();
        for (int i = 0; i < Math.min(candidates.size(), 5); i++) {
            NormalizedCandidate c = candidates.get(i);
            summaries.add(c.nameRaw + " [status=" + c.statusNormalized + ", category=" + c.category + "]");
        }
        return "Conflicting source rows (" + candidates.size() + "): " + String.join(" | ", summaries);
    }

    private VeterinaryCouncil requireCouncil(String councilCode) {
        return registryDao.findCouncilByCode(councilCode)
                .orElseThrow(() -> new CustomException("Veterinary council not found: " + councilCode,
                        HttpStatus.NOT_FOUND));
    }

    private Long resolveOptionalCouncilId(String councilCode) {
        if (councilCode == null || councilCode.isBlank()) {
            return null;
        }
        return requireCouncil(councilCode).getId();
    }

    private RegistryRecordDto toRecordDto(VeterinaryRegistryRecord r) {
        VeterinaryCouncil c = r.getCouncil();
        return new RegistryRecordDto(
                r.getId(),
                c.getId(),
                c.getCouncilCode(),
                c.getStateUtName(),
                r.getRegistrationNumberRaw(),
                r.getRegistrationNumberNormalized(),
                r.getRegisteredNameRaw(),
                r.getRegistrationCategory(),
                r.getOfficialStatusRaw(),
                r.getOfficialStatusNormalized(),
                r.getSourceRecordId(),
                r.isPresentInLatestSync(),
                r.isHasSourceConflict(),
                r.getConflictDetails(),
                r.getFirstImportedAt(),
                r.getLastSeenAt(),
                r.getLastSourceVerifiedAt(),
                r.getLastChangeDetectedAt());
    }

    private SyncRunDto toSyncRunDto(VeterinaryRegistrySyncRun s) {
        VeterinaryCouncil c = s.getCouncil();
        return new SyncRunDto(
                s.getId(),
                c.getId(),
                c.getCouncilCode(),
                c.getCouncilName(),
                s.getTriggerType(),
                s.getTriggeredByUserId(),
                s.getStatus(),
                s.getStartedAt(),
                s.getCompletedAt(),
                s.getRecordsFetched(),
                s.getRecordsInserted(),
                s.getRecordsUpdated(),
                s.getRecordsUnchanged(),
                s.getRecordsMissing(),
                s.getRecordsConflicts(),
                s.getRecordsSkippedJunk(),
                s.getErrorSummary());
    }

    private static String normalizeOptional(String raw, int maxLen) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return truncate(raw.trim(), maxLen);
    }

    private static String truncate(String value, int maxLen) {
        return value == null || value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    private static String safeMessage(Throwable t) {
        String msg = t.getMessage();
        return (msg == null || msg.isBlank()) ? t.getClass().getSimpleName() : msg;
    }

    private record NormalizedCandidate(
            String regNoRaw,
            String regNoNormalized,
            String nameRaw,
            String nameNormalized,
            String category,
            String statusRaw,
            OfficialStatus statusNormalized,
            String sourceRecordId) {
    }
}
