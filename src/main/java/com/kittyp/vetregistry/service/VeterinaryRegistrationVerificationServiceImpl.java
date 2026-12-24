package com.kittyp.vetregistry.service;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.kittyp.common.exception.CustomException;
import com.kittyp.doctor.dao.DoctorProfileDao;
import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.doctor.enums.DoctorStatus;
import com.kittyp.user.dao.UserDao;
import com.kittyp.user.entity.User;
import com.kittyp.vetregistry.dao.VeterinaryRegistryDao;
import com.kittyp.vetregistry.dto.VetRegistryModels.AdminDecisionRequest;
import com.kittyp.vetregistry.dto.VetRegistryModels.DecisionDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.NameResolutionAction;
import com.kittyp.vetregistry.dto.VetRegistryModels.NameResolutionRequest;
import com.kittyp.vetregistry.dto.VetRegistryModels.OfficialStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.SelfVerifyRequest;
import com.kittyp.vetregistry.dto.VetRegistryModels.VerificationResult;
import com.kittyp.vetregistry.dto.VetRegistryModels.VerificationStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.VerifyRequest;
import com.kittyp.vetregistry.entity.DoctorRegistrationDecision;
import com.kittyp.vetregistry.entity.VeterinaryCouncil;
import com.kittyp.vetregistry.entity.VeterinaryRegistryRecord;
import com.kittyp.vetregistry.util.RegistrationNumberNormalizer;
import com.kittyp.vetregistry.util.VeterinarianNameMatcher;

import lombok.extern.slf4j.Slf4j;

/**
 * Verifies doctor registrations against KittyP's local central veterinary registry.
 * Separate from DoctorStatus, checklist booleans, and shared User names.
 */
@Slf4j
@Service
public class VeterinaryRegistrationVerificationServiceImpl implements VeterinaryRegistrationVerificationService {

    private static final int SIGNUP_RATE_LIMIT_PER_MIN = 10;

    /** Only confirmed MATCH / VERIFIED claims lock a (council_id, normalized_reg_no). */
    static final Set<VerificationStatus> CLAIMING_STATUSES = EnumSet.of(
            VerificationStatus.MATCH, VerificationStatus.VERIFIED);

    private final DoctorProfileDao doctorProfileDao;
    private final VeterinaryRegistryDao registryDao;
    private final UserDao userDao;
    private final boolean autoVerifyEnabled;
    private final TransactionTemplate requiresNewTx;
    private final Cache<String, AtomicInteger> rateLimitCache;

    @Autowired
    public VeterinaryRegistrationVerificationServiceImpl(
            DoctorProfileDao doctorProfileDao,
            VeterinaryRegistryDao registryDao,
            UserDao userDao,
            @Value("${app.registry.auto-verify-enabled:false}") boolean autoVerifyEnabled,
            PlatformTransactionManager transactionManager) {
        this.doctorProfileDao = doctorProfileDao;
        this.registryDao = registryDao;
        this.userDao = userDao;
        this.autoVerifyEnabled = autoVerifyEnabled;
        if (transactionManager != null) {
            this.requiresNewTx = new TransactionTemplate(transactionManager);
            this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        } else {
            this.requiresNewTx = null;
        }
        this.rateLimitCache = Caffeine.newBuilder()
                .expireAfterWrite(1, TimeUnit.MINUTES)
                .maximumSize(50_000)
                .build();
    }

    @Override
    public boolean isAutoVerifyEnabled() {
        return autoVerifyEnabled;
    }

    @Override
    public void enforceSignupRateLimit(String clientIp) {
        String key = (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp.trim();
        AtomicInteger counter = rateLimitCache.get(key, k -> new AtomicInteger(0));
        if (counter != null && counter.incrementAndGet() > SIGNUP_RATE_LIMIT_PER_MIN) {
            throw new CustomException("Too many registration verification attempts. Please wait a minute.",
                    HttpStatus.TOO_MANY_REQUESTS);
        }
    }

    @Override
    public VerificationResult previewForSignup(VerifyRequest r) {
        return evaluate(r.councilCode(), r.stateUtCode(), r.registrationNumber(),
                r.firstName(), r.lastName(), r.registeredName(), null);
    }

    @Override
    public VerificationResult prepareForSignup(
            String councilCode, String stateUtCode, String registrationNumber,
            String firstName, String lastName, String registeredNameOverride, Long existingUserId) {
        try {
            return evaluate(councilCode, stateUtCode, registrationNumber,
                    firstName, lastName, registeredNameOverride, existingUserId);
        } catch (RuntimeException e) {
            log.warn("Central registry signup preparation failed: {}", e.getClass().getSimpleName());
            String name = submittedName(firstName, lastName, registeredNameOverride);
            return result(null, null, trim(registrationNumber), null, name,
                    VerificationStatus.SOURCE_UNAVAILABLE, "REGISTRY_LOOKUP_ERROR",
                    null, false, false, false, true, false, LocalDateTime.now(), null,
                    "Registration verification is temporarily unavailable. Signup can continue.");
        }
    }

    @Override
    public void applySignupVerification(
            DoctorProfile savedProfile, String submittedName,
            VerificationResult evaluated, boolean confirmOfficialDisplayName) {
        if (savedProfile == null || evaluated == null) return;
        Runnable persist = () -> {
            VerificationResult toSave = (confirmOfficialDisplayName
                    && evaluated.status() == VerificationStatus.NAME_MISMATCH
                    && evaluated.exactNumberMatched()
                    && !evaluated.duplicateConflict()
                    && hasText(evaluated.officialSourceName()))
                    ? confirmDisplayName(evaluated, submittedName, LocalDateTime.now())
                    : evaluated;
            saveWithDuplicateGuard(savedProfile, toSave, null);
        };
        if (TransactionSynchronizationManager.isSynchronizationActive() && requiresNewTx != null) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        persist.run();
                    } catch (RuntimeException e) {
                        log.warn("Deferred registry verification save failed for {}: {}",
                                savedProfile.getUuid(), e.getClass().getSimpleName());
                    }
                }
            });
        } else {
            persist.run();
        }
    }

    @Override
    public VerificationResult verifyForDoctor(User actor, DoctorProfile profile, SelfVerifyRequest req) {
        String raw = (req != null && hasText(req.registrationNumber()))
                ? req.registrationNumber().trim()
                : trim(profile.getRegistrationNumber());
        String councilCode = req != null ? req.councilCode() : null;
        String stateUtCode = req != null ? req.stateUtCode() : null;
        VeterinaryCouncil existing = findCouncil(profile.getRegistrationCouncilId());
        VeterinaryCouncil target = resolveCouncil(councilCode, stateUtCode);
        if (target == null && !hasText(councilCode) && !hasText(stateUtCode)) target = existing;

        boolean changed = !Objects.equals(existing != null ? existing.getId() : null,
                target != null ? target.getId() : null)
                || !Objects.equals(
                        RegistrationNumberNormalizer.normalizeForCouncil(existing, profile.getRegistrationNumber()),
                        RegistrationNumberNormalizer.normalizeForCouncil(target, raw));
        if (changed && (profile.getStatus() == DoctorStatus.VERIFIED
                || profile.getStatus() == DoctorStatus.PUBLISHED)) {
            throw new CustomException("Registration details cannot be changed after approval.", HttpStatus.BAD_REQUEST);
        }

        User owner = profile.getUser() != null ? profile.getUser() : actor;
        VerificationResult evaluated = evaluate(
                target != null ? target.getCouncilCode() : councilCode, stateUtCode, raw,
                owner.getFirstName(), owner.getLastName(),
                req != null ? req.registeredName() : null, actor.getId());
        return saveWithDuplicateGuard(profile, evaluated, changed ? raw : null);
    }

    @Override
    public VerificationResult resolveNameMismatch(User actor, DoctorProfile profile, NameResolutionRequest req) {
        if (profile.getRegistrationVerificationStatus() != VerificationStatus.NAME_MISMATCH
                || !hasText(profile.getRegistrationSourceName())
                || !hasText(profile.getRegistrationNumberNormalized())) {
            throw new CustomException("No pending name mismatch is available to resolve.", HttpStatus.BAD_REQUEST);
        }
        VeterinaryCouncil council = findCouncil(profile.getRegistrationCouncilId());
        VeterinaryRegistryRecord record = profile.getRegistrationRegistryRecordId() == null
                ? null : registryDao.findRecordById(profile.getRegistrationRegistryRecordId()).orElse(null);
        String norm = profile.getRegistrationNumberNormalized();
        String name = hasText(profile.getRegistrationSubmittedNameSnapshot())
                ? profile.getRegistrationSubmittedNameSnapshot()
                : VeterinarianNameMatcher.joinName(actor.getFirstName(), actor.getLastName());
        LocalDateTime now = LocalDateTime.now();

        if (council != null && doctorProfileDao.existsActiveRegistrationClaimConflict(
                council.getId(), norm, CLAIMING_STATUSES, actor.getId())) {
            return saveWithDuplicateGuard(profile,
                    duplicate(council, profile.getRegistrationNumber(), norm, name, "DUPLICATE_CONFLICT", now), null);
        }

        VerificationResult base = result(council, record, profile.getRegistrationNumber(), norm, name,
                VerificationStatus.NAME_MISMATCH, "NAME_MISMATCH", profile.getRegistrationSourceName(),
                profile.getRegisteredDisplayName(),
                false, true, isStale(council, now), true, false, now, null, null);
        VerificationResult next = req.action() == NameResolutionAction.CONFIRM_OFFICIAL_NAME
                ? confirmDisplayName(base, name, now)
                : result(council, record, profile.getRegistrationNumber(), norm, name,
                        VerificationStatus.MANUAL_REVIEW_REQUIRED, "DOCTOR_REQUESTED_REVIEW",
                        profile.getRegistrationSourceName(),
                        profile.getRegisteredDisplayName(), false, true, isStale(council, now), true, false, now, null,
                        "Admin review requested for the name mismatch.");
        return saveWithDuplicateGuard(profile, next, null);
    }

    @Override
    public void resetIfRegistrationChanged(DoctorProfile profile, Long prevCouncilId, String prevRaw,
            Long nextCouncilId, String nextRaw) {
        String prevNorm = RegistrationNumberNormalizer.normalizeForCouncil(findCouncil(prevCouncilId), prevRaw);
        String nextNorm = RegistrationNumberNormalizer.normalizeForCouncil(findCouncil(nextCouncilId), nextRaw);
        if (!Objects.equals(prevCouncilId, nextCouncilId) || !Objects.equals(prevNorm, nextNorm)) {
            clearVerificationState(profile);
        }
    }

    @Override
    public VerificationResult adminRecheck(DoctorProfile profile) {
        String raw = trim(profile.getRegistrationNumber());
        if (!hasText(raw)) {
            throw new CustomException("Doctor profile does not have a registration number.", HttpStatus.BAD_REQUEST);
        }
        VeterinaryCouncil council = findCouncil(profile.getRegistrationCouncilId());
        User owner = profile.getUser();
        VerificationResult evaluated = evaluate(
                council != null ? council.getCouncilCode() : null,
                council != null ? council.getStateUtCode() : null,
                raw, owner != null ? owner.getFirstName() : null, owner != null ? owner.getLastName() : null,
                profile.getRegisteredDisplayName(), owner != null ? owner.getId() : null);
        return saveWithDuplicateGuard(profile, evaluated, null);
    }

    @Override
    public VerificationResult adminRecordDecision(User admin, DoctorProfile profile, AdminDecisionRequest req) {
        VeterinaryCouncil council = findCouncil(profile.getRegistrationCouncilId());
        VeterinaryRegistryRecord record = profile.getRegistrationRegistryRecordId() == null
                ? null : registryDao.findRecordById(profile.getRegistrationRegistryRecordId()).orElse(null);
        String norm = council != null
                ? RegistrationNumberNormalizer.normalizeForCouncil(council, profile.getRegistrationNumber())
                : profile.getRegistrationNumberNormalized();
        Long ownerId = profile.getUser() != null ? profile.getUser().getId() : null;
        LocalDateTime now = LocalDateTime.now();

        VerificationStatus status = switch (req.decision()) {
            case APPROVE -> {
                if (!RegistrationNumberNormalizer.hasValidCharacters(profile.getRegistrationNumber())) {
                    throw new CustomException("Valid registration number required to approve.", HttpStatus.BAD_REQUEST);
                }
                if (council != null && norm != null && doctorProfileDao.existsActiveRegistrationClaimConflict(
                        council.getId(), norm, CLAIMING_STATUSES, ownerId)) {
                    throw new CustomException("Already verified against another active KittyP doctor.", HttpStatus.CONFLICT);
                }
                yield VerificationStatus.VERIFIED;
            }
            case REJECT -> VerificationStatus.REJECTED;
            case REQUIRE_REVIEW -> VerificationStatus.MANUAL_REVIEW_REQUIRED;
        };
        String code = switch (status) {
            case VERIFIED -> "ADMIN_APPROVED";
            case REJECTED -> "ADMIN_REJECTED";
            default -> "ADMIN_REQUIRED_REVIEW";
        };

        String displayName = hasText(req.registeredDisplayName()) ? req.registeredDisplayName().trim()
                : hasText(profile.getRegisteredDisplayName()) ? profile.getRegisteredDisplayName()
                : profile.getRegistrationSourceName();
        String name = hasText(profile.getRegistrationSubmittedNameSnapshot())
                ? profile.getRegistrationSubmittedNameSnapshot()
                : profile.getUser() == null ? ""
                : VeterinarianNameMatcher.joinName(profile.getUser().getFirstName(), profile.getUser().getLastName());
        boolean hasSrc = hasText(profile.getRegistrationSourceName());
        VerificationResult res = result(council, record, profile.getRegistrationNumber(), norm, name,
                status, code, profile.getRegistrationSourceName(),
                status == VerificationStatus.VERIFIED ? displayName : profile.getRegisteredDisplayName(),
                hasSrc && VeterinarianNameMatcher.matches(name, profile.getRegistrationSourceName()),
                hasSrc, isStale(council, now), status == VerificationStatus.MANUAL_REVIEW_REQUIRED, false,
                profile.getRegistrationCheckedAt() != null ? profile.getRegistrationCheckedAt() : now,
                status == VerificationStatus.VERIFIED ? now : null,
                "Admin recorded decision: " + status.name() + ".");

        String reason = trim(req.reason());
        String evidence = trim(req.evidenceReference());
        try {
            VerificationResult saved = runInRequiresNew(() -> {
                DoctorProfile target = requiresNewTx != null ? doctorProfileDao.findByUuid(profile.getUuid()) : profile;
                applyDecision(target, res, admin.getId(), reason, evidence, now);
                DoctorProfile persisted = doctorProfileDao.saveAndFlush(target);
                registryDao.saveDecision(DoctorRegistrationDecision.builder()
                        .doctorProfileId(persisted.getId())
                        .actorUserId(admin.getId())
                        .decision(req.decision())
                        .verificationStatus(status)
                        .reason(reason)
                        .evidenceReference(evidence)
                        .registeredDisplayName(truncate(res.registeredDisplayName(), 255))
                        .build());
                return res;
            });
            applyDecision(profile, saved, admin.getId(), reason, evidence, now);
            return saved;
        } catch (DataIntegrityViolationException e) {
            if (!isUniqueViolation(e)) throw e;
            throw new CustomException("Concurrent duplicate registration conflict. Refresh and reconcile.",
                    HttpStatus.CONFLICT);
        }
    }

    @Override
    public List<DecisionDto> getDecisionHistory(DoctorProfile profile) {
        Map<Long, String> emails = new HashMap<>();
        return registryDao.findDecisionsByDoctorProfileId(profile.getId()).stream()
                .map(d -> new DecisionDto(
                        d.getId(), d.getDoctorProfileId(), d.getActorUserId(),
                        emails.computeIfAbsent(d.getActorUserId(),
                                id -> userDao.findOptionalById(id).map(User::getEmail).orElse(null)),
                        d.getDecision(), d.getVerificationStatus(), d.getReason(),
                        d.getEvidenceReference(), d.getRegisteredDisplayName(), d.getCreatedAt()))
                .toList();
    }

    private VerificationResult evaluate(
            String councilCode, String stateUtCode, String rawRegNo,
            String firstName, String lastName, String overrideName, Long excludeUserId) {
        LocalDateTime now = LocalDateTime.now();
        String raw = trim(rawRegNo);
        String name = submittedName(firstName, lastName, overrideName);
        VeterinaryCouncil council = resolveCouncil(councilCode, stateUtCode);

        if (council == null || !council.isIntegrationEnabled()) {
            String normFallback = council == null ? null : RegistrationNumberNormalizer.normalizeForCouncil(council, raw);
            return result(council, null, raw, normFallback, name,
                    VerificationStatus.COUNCIL_NOT_INTEGRATED, "COUNCIL_NOT_INTEGRATED", null,
                    false, false, false, true, false, now, null,
                    "Automated verification is not available for this council yet. Routed to manual review.");
        }

        String norm = RegistrationNumberNormalizer.normalizeForCouncil(council, raw);
        boolean stale = isStale(council, now);
        if (!RegistrationNumberNormalizer.isFormatResolvable(council, norm)) {
            return result(council, null, raw, norm, name,
                    VerificationStatus.MANUAL_REVIEW_REQUIRED, "UNRESOLVED_REG_NO_FORMAT", null,
                    false, false, stale, true, false, now, null,
                    "Registration number format could not be resolved safely for " + council.getCouncilName() + ".");
        }
        if (doctorProfileDao.existsActiveRegistrationClaimConflict(council.getId(), norm, CLAIMING_STATUSES, excludeUserId)) {
            return duplicate(council, raw, norm, name, "DUPLICATE_CONFLICT", now);
        }
        if (council.getLastSuccessfulSyncAt() == null) {
            return result(council, null, raw, norm, name,
                    VerificationStatus.SOURCE_UNAVAILABLE, "REGISTRY_NOT_YET_SYNCED", null,
                    false, false, true, true, false, now, null,
                    "The local registry for " + council.getCouncilName() + " has not synced yet.");
        }

        var found = registryDao.findRecordByCouncilAndNormalizedRegNo(council.getId(), norm);
        if (found.isEmpty()) {
            return result(council, null, raw, norm, name,
                    VerificationStatus.NOT_FOUND, "NO_EXACT_MATCH", null,
                    false, false, stale, true, false, now, null,
                    "No exact registration number match found in " + council.getCouncilName() + ".");
        }

        VeterinaryRegistryRecord rec = found.get();
        String official = rec.getRegisteredNameRaw();
        if (rec.isHasSourceConflict()) {
            return result(council, rec, raw, norm, name,
                    VerificationStatus.AMBIGUOUS, "SOURCE_CONFLICT", null,
                    false, true, stale, true, false, now, null,
                    "Conflicting source entries exist for this registration number. Admin review required.");
        }
        if (!rec.isPresentInLatestSync()) {
            return result(council, rec, raw, norm, name,
                    VerificationStatus.STATUS_UNCLEAR, "HISTORICAL_RECORD_MISSING_FROM_LATEST_SYNC", null,
                    VeterinarianNameMatcher.matches(name, official), true, stale, true, false, now, null,
                    "Historical record was absent from the latest sync. Admin review required.");
        }

        boolean exact = VeterinarianNameMatcher.matches(name, official);
        boolean firstLast = !exact && !hasText(overrideName)
                && VeterinarianNameMatcher.matchesFirstAndLast(firstName, lastName, official);
        if (!exact && !firstLast) {
            return result(council, rec, raw, norm, name,
                    VerificationStatus.NAME_MISMATCH, "NAME_MISMATCH", null,
                    false, true, stale, true, false, now, null,
                    "Registration number found, but the registered name differs. Confirm the official name or request review.");
        }
        if (rec.getOfficialStatusNormalized() == OfficialStatus.PROVISIONAL) {
            return result(council, rec, raw, norm, name,
                    VerificationStatus.STATUS_UNCLEAR, "PROVISIONAL_REGISTRATION_REQUIRES_REVIEW", official,
                    true, true, stale, true, false, now, null,
                    "Provisional registration matched. Requires manual admin review.");
        }
        if (rec.getOfficialStatusNormalized() != OfficialStatus.ACTIVE) {
            return result(council, rec, raw, norm, name,
                    VerificationStatus.STATUS_UNCLEAR, "STATUS_" + rec.getOfficialStatusNormalized().name(), official,
                    true, true, stale, true, false, now, null,
                    "Official status (" + rec.getOfficialStatusNormalized().name() + ") requires admin review.");
        }
        if (stale) {
            return result(council, rec, raw, norm, name,
                    VerificationStatus.DATA_STALE, "EXACT_MATCH_DATA_STALE", official,
                    true, true, true, true, false, now, null,
                    "Matched local registry data that is overdue for sync. Captured for admin review.");
        }
        return result(council, rec, raw, norm, name, VerificationStatus.MATCH,
                firstLast ? "FIRST_LAST_MATCH_PENDING_REVIEW" : "EXACT_MATCH_PENDING_REVIEW",
                official, true, true, false, true, false, now, null,
                "Matched local registry. Evidence captured for admin review.");
    }

    private VerificationResult saveWithDuplicateGuard(DoctorProfile profile, VerificationResult res, String newRegNo) {
        try {
            return persist(profile, res, newRegNo);
        } catch (DataIntegrityViolationException e) {
            if (!isUniqueViolation(e)) throw e;
            log.warn("Concurrent duplicate registration conflict for profile {}", profile.getUuid());
            VerificationResult blocked = duplicate(findCouncil(res.councilId()),
                    res.submittedRegistrationNumber(), res.normalizedRegistrationNumber(),
                    res.submittedName(), "CONCURRENT_DUPLICATE_CONFLICT", LocalDateTime.now());
            return persist(profile, blocked, newRegNo);
        }
    }

    private VerificationResult persist(DoctorProfile profile, VerificationResult res, String newRegNo) {
        VerificationResult saved = runInRequiresNew(() -> {
            DoctorProfile target = requiresNewTx != null ? doctorProfileDao.findByUuid(profile.getUuid()) : profile;
            if (newRegNo != null) {
                clearVerificationState(target);
                target.setRegistrationNumber(newRegNo);
            }
            applyResultToProfile(target, res);
            doctorProfileDao.saveAndFlush(target);
            return res;
        });
        if (newRegNo != null) {
            clearVerificationState(profile);
            profile.setRegistrationNumber(newRegNo);
        }
        applyResultToProfile(profile, saved);
        return saved;
    }

    private void applyDecision(DoctorProfile p, VerificationResult res, Long actorId,
            String reason, String evidence, LocalDateTime now) {
        applyResultToProfile(p, res);
        p.setRegistrationDecidedByUserId(actorId);
        p.setRegistrationDecidedAt(now);
        p.setRegistrationDecisionReason(reason);
        p.setRegistrationEvidenceReference(evidence);
    }

    private void applyResultToProfile(DoctorProfile p, VerificationResult r) {
        p.setRegistrationCouncilId(r.councilId());
        p.setRegistrationRegistryRecordId(r.registryRecordId());
        p.setRegistrationNumberNormalized(r.normalizedRegistrationNumber());
        p.setRegistrationVerificationStatus(r.status());
        p.setRegistrationVerificationSource(r.councilCode() != null ? SOURCE_LOCAL_REGISTRY : null);
        p.setRegistrationVerificationOutcomeCode(r.outcomeCode());
        p.setRegistrationSubmittedNameSnapshot(truncate(r.submittedName(), 255));
        p.setRegistrationSourceName(truncate(r.officialSourceName(), 255));
        p.setRegistrationCheckedAt(r.checkedAt());
        p.setRegistrationVerifiedAt(r.status() == VerificationStatus.VERIFIED
                ? (r.verifiedAt() != null ? r.verifiedAt() : LocalDateTime.now()) : null);
        if (hasText(r.registeredDisplayName())) {
            p.setRegisteredDisplayName(truncate(r.registeredDisplayName(), 255));
        }
    }

    private void clearVerificationState(DoctorProfile p) {
        p.setRegistrationCouncilId(null);
        p.setRegistrationRegistryRecordId(null);
        p.setRegistrationNumberNormalized(null);
        p.setRegisteredDisplayName(null);
        p.setRegistrationVerificationStatus(VerificationStatus.UNVERIFIED);
        p.setRegistrationVerificationSource(null);
        p.setRegistrationVerificationOutcomeCode(null);
        p.setRegistrationSourceName(null);
        p.setRegistrationSubmittedNameSnapshot(null);
        p.setRegistrationCheckedAt(null);
        p.setRegistrationVerifiedAt(null);
        p.setRegistrationEvidenceReference(null);
        p.setRegistrationDecidedByUserId(null);
        p.setRegistrationDecidedAt(null);
        p.setRegistrationDecisionReason(null);
    }

    private VerificationResult confirmDisplayName(VerificationResult cur, String name, LocalDateTime now) {
        return new VerificationResult(
                cur.councilId(), cur.councilCode(), cur.councilName(), cur.stateUtCode(), cur.stateUtName(),
                cur.registryRecordId(), SOURCE_LOCAL_REGISTRY, cur.submittedRegistrationNumber(),
                cur.normalizedRegistrationNumber(), VerificationStatus.MANUAL_REVIEW_REQUIRED,
                "NAME_CONFIRMED_PENDING_REVIEW", name, cur.officialSourceName(), cur.officialSourceName(),
                cur.officialStatus(), false, true, cur.freshnessWarning(), cur.lastSyncedAt(),
                autoVerifyEnabled, true, false, now, null,
                "Official registered name saved on your doctor profile (account name unchanged) and queued for review.");
    }

    private VerificationResult duplicate(VeterinaryCouncil c, String raw, String norm, String name,
            String code, LocalDateTime now) {
        return result(c, null, raw, norm, name, VerificationStatus.DUPLICATE_BLOCKED, code, null,
                false, false, isStale(c, now), true, true, now, null,
                "This registration number is already verified against another active KittyP doctor.");
    }

    private VerificationResult result(
            VeterinaryCouncil c, VeterinaryRegistryRecord rec, String raw, String norm, String name,
            VerificationStatus status, String code, String displayName,
            boolean nameMatched, boolean exactNum, boolean stale, boolean manualReview, boolean dup,
            LocalDateTime checkedAt, LocalDateTime verifiedAt, String msg) {
        return result(c, rec, raw, norm, name, status, code,
                rec != null ? rec.getRegisteredNameRaw() : null, displayName,
                nameMatched, exactNum, stale, manualReview, dup, checkedAt, verifiedAt, msg);
    }

    private VerificationResult result(
            VeterinaryCouncil c, VeterinaryRegistryRecord rec, String raw, String norm, String name,
            VerificationStatus status, String code, String officialName, String displayName,
            boolean nameMatched, boolean exactNum, boolean stale, boolean manualReview, boolean dup,
            LocalDateTime checkedAt, LocalDateTime verifiedAt, String msg) {
        return new VerificationResult(
                c != null ? c.getId() : null,
                c != null ? c.getCouncilCode() : null,
                c != null ? c.getCouncilName() : null,
                c != null ? c.getStateUtCode() : null,
                c != null ? c.getStateUtName() : null,
                rec != null ? rec.getId() : null,
                SOURCE_LOCAL_REGISTRY, raw, norm, status, code, name,
                officialName, displayName,
                rec != null ? rec.getOfficialStatusNormalized() : null,
                nameMatched, exactNum, stale,
                c != null ? c.getLastSuccessfulSyncAt() : null,
                autoVerifyEnabled, manualReview, dup, checkedAt, verifiedAt, msg);
    }

    private VeterinaryCouncil findCouncil(Long id) {
        return id == null ? null : registryDao.findCouncilById(id).orElse(null);
    }

    private VeterinaryCouncil resolveCouncil(String councilCode, String stateUtCode) {
        if (hasText(councilCode)) return registryDao.findCouncilByCode(councilCode).orElse(null);
        if (hasText(stateUtCode)) {
            List<VeterinaryCouncil> matches = registryDao.findActiveCouncilsByStateUtCode(stateUtCode);
            return matches.size() == 1 ? matches.get(0) : null;
        }
        return null;
    }

    private static boolean isStale(VeterinaryCouncil c, LocalDateTime now) {
        return c == null || c.isStaleAt(now);
    }

    private static String submittedName(String first, String last, String override) {
        return hasText(override) ? override.trim().replaceAll("\\s+", " ")
                : VeterinarianNameMatcher.joinName(first, last);
    }

    private static boolean isUniqueViolation(Throwable error) {
        for (Throwable cur = error; cur != null; cur = cur.getCause()) {
            if (cur instanceof SQLException ex && "23505".equals(ex.getSQLState())) return true;
            String msg = cur.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase(Locale.ROOT);
                if (lower.contains("uk_doctor_profiles_council_reg_verified")
                        || lower.contains("duplicate key")
                        || lower.contains("unique constraint")
                        || lower.contains("unique index")) {
                    return true;
                }
            }
        }
        return false;
    }

    private <T> T runInRequiresNew(Supplier<T> action) {
        return requiresNewTx == null ? action.get() : requiresNewTx.execute(s -> action.get());
    }

    private static boolean hasText(String v) { return v != null && !v.isBlank(); }
    private static String trim(String v) { return v == null ? null : v.trim(); }
    private static String truncate(String v, int max) { return v == null || v.length() <= max ? v : v.substring(0, max); }
}
