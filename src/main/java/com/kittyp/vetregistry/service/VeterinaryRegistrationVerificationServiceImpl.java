package com.kittyp.vetregistry.service;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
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
 * Verifies doctor registrations primarily against KittyP's local central veterinary registry.
 * Never calls external council websites during signup/settings/admin verification.
 */
@Slf4j
@Service
public class VeterinaryRegistrationVerificationServiceImpl implements VeterinaryRegistrationVerificationService {

    private static final int SIGNUP_RATE_LIMIT_PER_MIN = 10;

    /**
     * Only confirmed MATCH / VERIFIED claims lock a (council_id, normalized_reg_no).
     * MANUAL_REVIEW_REQUIRED is intentionally excluded so unresolved reviews never lock
     * out the legitimate veterinarian.
     */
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
            throw new CustomException(
                    "Too many registration verification attempts. Please wait a minute and try again.",
                    HttpStatus.TOO_MANY_REQUESTS);
        }
    }

    @Override
    public VerificationResult previewForSignup(VerifyRequest request) {
        return evaluate(
                request.councilCode(),
                request.stateUtCode(),
                request.registrationNumber(),
                request.firstName(),
                request.lastName(),
                request.registeredName(),
                null);
    }

    @Override
    public VerificationResult prepareForSignup(
            String councilCode,
            String stateUtCode,
            String registrationNumber,
            String firstName,
            String lastName,
            String registeredNameOverride,
            Long existingUserId) {
        String submittedName = resolveSubmittedName(firstName, lastName, registeredNameOverride);
        try {
            return evaluate(councilCode, stateUtCode, registrationNumber,
                    firstName, lastName, registeredNameOverride, existingUserId);
        } catch (RuntimeException e) {
            log.warn("Central registry signup preparation failed: {}", e.getClass().getSimpleName());
            return buildResult(null, null, safeTrim(registrationNumber), null,
                    VerificationStatus.SOURCE_UNAVAILABLE, "REGISTRY_LOOKUP_ERROR",
                    submittedName, null, null,
                    false, false, false, true, false, LocalDateTime.now(), null,
                    "Registration verification is temporarily unavailable. Signup can continue and verification remains pending.");
        }
    }

    @Override
    public void applySignupVerification(
            DoctorProfile savedProfile,
            String submittedName,
            VerificationResult evaluatedResult,
            boolean confirmOfficialDisplayName) {
        if (savedProfile == null || evaluatedResult == null) {
            return;
        }
        Runnable persist = () -> {
            VerificationResult toSave = evaluatedResult;
            if (confirmOfficialDisplayName
                    && evaluatedResult.status() == VerificationStatus.NAME_MISMATCH
                    && evaluatedResult.exactNumberMatched()
                    && !evaluatedResult.duplicateConflict()
                    && hasText(evaluatedResult.officialSourceName())) {
                toSave = buildConfirmedNameResult(evaluatedResult, submittedName, LocalDateTime.now());
            }
            saveWithDuplicateGuard(savedProfile, toSave, null);
        };
        if (TransactionSynchronizationManager.isSynchronizationActive() && requiresNewTx != null) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        persist.run();
                    } catch (RuntimeException e) {
                        log.warn("Deferred registry verification save failed for profile {}: {}",
                                savedProfile.getUuid(), e.getClass().getSimpleName());
                    }
                }
            });
        } else {
            persist.run();
        }
    }

    @Override
    public VerificationResult verifyForDoctor(User actor, DoctorProfile profile, SelfVerifyRequest request) {
        String rawInput = (request != null && hasText(request.registrationNumber()))
                ? request.registrationNumber().trim()
                : safeTrim(profile.getRegistrationNumber());
        String councilCode = request != null ? request.councilCode() : null;
        String stateUtCode = request != null ? request.stateUtCode() : null;
        String registeredNameOverride = request != null ? request.registeredName() : null;

        VeterinaryCouncil existingCouncil = profile.getRegistrationCouncilId() == null
                ? null
                : registryDao.findCouncilById(profile.getRegistrationCouncilId()).orElse(null);
        VeterinaryCouncil targetCouncil = resolveCouncil(councilCode, stateUtCode);
        if (targetCouncil == null && !hasText(councilCode) && !hasText(stateUtCode)) {
            targetCouncil = existingCouncil;
        }

        String nextNorm = RegistrationNumberNormalizer.normalizeForCouncil(targetCouncil, rawInput);
        String prevNorm = RegistrationNumberNormalizer.normalizeForCouncil(existingCouncil, profile.getRegistrationNumber());
        boolean identityChanged = !Objects.equals(
                existingCouncil != null ? existingCouncil.getId() : null,
                targetCouncil != null ? targetCouncil.getId() : null)
                || !Objects.equals(prevNorm, nextNorm);

        if (identityChanged && (profile.getStatus() == DoctorStatus.VERIFIED
                || profile.getStatus() == DoctorStatus.PUBLISHED)) {
            throw new CustomException(
                    "Registration details cannot be changed after approval. Contact admin for assistance.",
                    HttpStatus.BAD_REQUEST);
        }

        User owner = profile.getUser() != null ? profile.getUser() : actor;
        VerificationResult evaluated = evaluate(
                targetCouncil != null ? targetCouncil.getCouncilCode() : councilCode,
                stateUtCode,
                rawInput,
                owner.getFirstName(),
                owner.getLastName(),
                registeredNameOverride,
                actor.getId());
        return saveWithDuplicateGuard(profile, evaluated, identityChanged ? rawInput : null);
    }

    @Override
    public VerificationResult resolveNameMismatch(User actor, DoctorProfile profile, NameResolutionRequest request) {
        if (profile.getRegistrationVerificationStatus() != VerificationStatus.NAME_MISMATCH
                || !hasText(profile.getRegistrationSourceName())
                || !hasText(profile.getRegistrationNumberNormalized())) {
            throw new CustomException("No pending name mismatch is available to resolve.", HttpStatus.BAD_REQUEST);
        }
        VeterinaryCouncil council = profile.getRegistrationCouncilId() == null
                ? null
                : registryDao.findCouncilById(profile.getRegistrationCouncilId()).orElse(null);
        VeterinaryRegistryRecord record = profile.getRegistrationRegistryRecordId() == null
                ? null
                : registryDao.findRecordById(profile.getRegistrationRegistryRecordId()).orElse(null);

        String normalized = profile.getRegistrationNumberNormalized();
        String submittedName = hasText(profile.getRegistrationSubmittedNameSnapshot())
                ? profile.getRegistrationSubmittedNameSnapshot()
                : VeterinarianNameMatcher.joinName(actor.getFirstName(), actor.getLastName());

        if (council != null && doctorProfileDao.existsActiveRegistrationClaimConflict(
                council.getId(), normalized, CLAIMING_STATUSES, actor.getId())) {
            return saveWithDuplicateGuard(profile,
                    duplicateResult(council, profile.getRegistrationNumber(), normalized, submittedName,
                            "DUPLICATE_CONFLICT", LocalDateTime.now()),
                    null);
        }

        LocalDateTime now = LocalDateTime.now();
        VerificationResult currentEvidence = buildResult(council, record,
                profile.getRegistrationNumber(), normalized, VerificationStatus.NAME_MISMATCH, "NAME_MISMATCH",
                submittedName, profile.getRegistrationSourceName(), profile.getRegisteredDisplayName(),
                false, true, RegistrySyncServiceImpl.isStale(council, now), true, false, now, null, null);

        VerificationResult result = request.action() == NameResolutionAction.CONFIRM_OFFICIAL_NAME
                ? buildConfirmedNameResult(currentEvidence, submittedName, now)
                : buildResult(council, record, profile.getRegistrationNumber(), normalized,
                        VerificationStatus.MANUAL_REVIEW_REQUIRED, "DOCTOR_REQUESTED_REVIEW",
                        submittedName, profile.getRegistrationSourceName(), profile.getRegisteredDisplayName(),
                        false, true, RegistrySyncServiceImpl.isStale(council, now), true, false, now, null,
                        "Admin review requested for the name mismatch.");
        return saveWithDuplicateGuard(profile, result, null);
    }

    @Override
    public void resetIfRegistrationChanged(
            DoctorProfile profile, Long previousCouncilId, String previousRaw,
            Long nextCouncilId, String nextRaw) {
        VeterinaryCouncil prevCouncil = previousCouncilId == null
                ? null : registryDao.findCouncilById(previousCouncilId).orElse(null);
        VeterinaryCouncil nextCouncil = nextCouncilId == null
                ? null : registryDao.findCouncilById(nextCouncilId).orElse(null);
        String prevNorm = RegistrationNumberNormalizer.normalizeForCouncil(prevCouncil, previousRaw);
        String nextNorm = RegistrationNumberNormalizer.normalizeForCouncil(nextCouncil, nextRaw);
        if (!Objects.equals(previousCouncilId, nextCouncilId) || !Objects.equals(prevNorm, nextNorm)) {
            clearVerificationState(profile);
        }
    }

    @Override
    public VerificationResult adminRecheck(DoctorProfile profile) {
        String raw = safeTrim(profile.getRegistrationNumber());
        if (!hasText(raw)) {
            throw new CustomException("Doctor profile does not have a registration number.", HttpStatus.BAD_REQUEST);
        }
        VeterinaryCouncil council = profile.getRegistrationCouncilId() == null
                ? null : registryDao.findCouncilById(profile.getRegistrationCouncilId()).orElse(null);
        Long ownerUserId = profile.getUser() != null ? profile.getUser().getId() : null;
        String firstName = profile.getUser() != null ? profile.getUser().getFirstName() : null;
        String lastName = profile.getUser() != null ? profile.getUser().getLastName() : null;
        VerificationResult evaluated = evaluate(
                council != null ? council.getCouncilCode() : null,
                council != null ? council.getStateUtCode() : null,
                raw, firstName, lastName, profile.getRegisteredDisplayName(), ownerUserId);
        return saveWithDuplicateGuard(profile, evaluated, null);
    }

    @Override
    public VerificationResult adminRecordDecision(
            User adminActor, DoctorProfile profile, AdminDecisionRequest request) {
        String reason = safeTrim(request.reason());
        String evidenceReference = safeTrim(request.evidenceReference());
        VeterinaryCouncil council = profile.getRegistrationCouncilId() == null
                ? null : registryDao.findCouncilById(profile.getRegistrationCouncilId()).orElse(null);
        VeterinaryRegistryRecord record = profile.getRegistrationRegistryRecordId() == null
                ? null : registryDao.findRecordById(profile.getRegistrationRegistryRecordId()).orElse(null);
        String normalized = council != null
                ? RegistrationNumberNormalizer.normalizeForCouncil(council, profile.getRegistrationNumber())
                : profile.getRegistrationNumberNormalized();
        Long ownerUserId = profile.getUser() != null ? profile.getUser().getId() : null;
        LocalDateTime now = LocalDateTime.now();

        VerificationStatus targetStatus;
        String outcomeCode;
        switch (request.decision()) {
            case APPROVE -> {
                if (!RegistrationNumberNormalizer.hasValidCharacters(profile.getRegistrationNumber())) {
                    throw new CustomException("Cannot approve registration without a valid registration number.",
                            HttpStatus.BAD_REQUEST);
                }
                if (council != null && normalized != null
                        && doctorProfileDao.existsActiveRegistrationClaimConflict(
                                council.getId(), normalized, CLAIMING_STATUSES, ownerUserId)) {
                    throw new CustomException(
                            "This registration number is already verified against another active KittyP doctor identity.",
                            HttpStatus.CONFLICT);
                }
                targetStatus = VerificationStatus.VERIFIED;
                outcomeCode = "ADMIN_APPROVED";
            }
            case REJECT -> {
                targetStatus = VerificationStatus.REJECTED;
                outcomeCode = "ADMIN_REJECTED";
            }
            case REQUIRE_REVIEW -> {
                targetStatus = VerificationStatus.MANUAL_REVIEW_REQUIRED;
                outcomeCode = "ADMIN_REQUIRED_REVIEW";
            }
            default -> throw new CustomException("Unsupported decision.", HttpStatus.BAD_REQUEST);
        }

        String displayName = hasText(request.registeredDisplayName())
                ? request.registeredDisplayName().trim()
                : (hasText(profile.getRegisteredDisplayName())
                        ? profile.getRegisteredDisplayName()
                        : profile.getRegistrationSourceName());
        String submittedName = hasText(profile.getRegistrationSubmittedNameSnapshot())
                ? profile.getRegistrationSubmittedNameSnapshot()
                : (profile.getUser() == null ? ""
                        : VeterinarianNameMatcher.joinName(profile.getUser().getFirstName(), profile.getUser().getLastName()));
        boolean hasSource = hasText(profile.getRegistrationSourceName());
        boolean nameMatched = hasSource && VeterinarianNameMatcher.matches(submittedName, profile.getRegistrationSourceName());

        VerificationResult result = buildResult(
                council, record, profile.getRegistrationNumber(), normalized,
                targetStatus, outcomeCode, submittedName, profile.getRegistrationSourceName(),
                targetStatus == VerificationStatus.VERIFIED ? displayName : profile.getRegisteredDisplayName(),
                nameMatched, hasSource, RegistrySyncServiceImpl.isStale(council, now),
                targetStatus == VerificationStatus.MANUAL_REVIEW_REQUIRED, false,
                profile.getRegistrationCheckedAt() != null ? profile.getRegistrationCheckedAt() : now,
                targetStatus == VerificationStatus.VERIFIED ? now : null,
                "Admin recorded registration decision: " + targetStatus.name() + ".");

        try {
            VerificationResult saved = runInRequiresNew(() -> {
                DoctorProfile target = requiresNewTx != null
                        ? doctorProfileDao.findByUuid(profile.getUuid())
                        : profile;
                applyResultToProfile(target, result);
                target.setRegistrationDecidedByUserId(adminActor.getId());
                target.setRegistrationDecidedAt(now);
                target.setRegistrationDecisionReason(reason);
                target.setRegistrationEvidenceReference(evidenceReference);
                DoctorProfile persisted = doctorProfileDao.saveAndFlush(target);

                registryDao.saveDecision(DoctorRegistrationDecision.builder()
                        .doctorProfileId(persisted.getId())
                        .actorUserId(adminActor.getId())
                        .decision(request.decision())
                        .verificationStatus(targetStatus)
                        .reason(reason)
                        .evidenceReference(evidenceReference)
                        .registeredDisplayName(truncate(result.registeredDisplayName(), 255))
                        .build());
                return result;
            });
            applyResultToProfile(profile, saved);
            profile.setRegistrationDecidedByUserId(adminActor.getId());
            profile.setRegistrationDecidedAt(now);
            profile.setRegistrationDecisionReason(reason);
            profile.setRegistrationEvidenceReference(evidenceReference);
            return saved;
        } catch (DataIntegrityViolationException e) {
            if (!isUniqueConstraintViolation(e)) {
                throw e;
            }
            throw new CustomException(
                    "Concurrent duplicate registration conflict detected. Refresh and reconcile before approving.",
                    HttpStatus.CONFLICT);
        }
    }

    @Override
    public List<DecisionDto> getDecisionHistory(DoctorProfile profile) {
        Map<Long, String> emailCache = new HashMap<>();
        return registryDao.findDecisionsByDoctorProfileId(profile.getId()).stream()
                .map(d -> {
                    String email = emailCache.computeIfAbsent(d.getActorUserId(),
                            id -> userDao.findOptionalById(id).map(User::getEmail).orElse(null));
                    return new DecisionDto(
                            d.getId(),
                            d.getDoctorProfileId(),
                            d.getActorUserId(),
                            email,
                            d.getDecision(),
                            d.getVerificationStatus(),
                            d.getReason(),
                            d.getEvidenceReference(),
                            d.getRegisteredDisplayName(),
                            d.getCreatedAt());
                })
                .toList();
    }

    private VerificationResult evaluate(
            String councilCode,
            String stateUtCode,
            String rawRegNo,
            String firstName,
            String lastName,
            String registeredNameOverride,
            Long excludeUserId) {
        LocalDateTime now = LocalDateTime.now();
        String submitted = safeTrim(rawRegNo);
        String submittedName = resolveSubmittedName(firstName, lastName, registeredNameOverride);
        VeterinaryCouncil council = resolveCouncil(councilCode, stateUtCode);

        if (council == null || !council.isIntegrationEnabled()) {
            String normalizedFallback = council == null ? null
                    : RegistrationNumberNormalizer.normalizeForCouncil(council, submitted);
            return buildResult(council, null, submitted, normalizedFallback,
                    VerificationStatus.COUNCIL_NOT_INTEGRATED, "COUNCIL_NOT_INTEGRATED",
                    submittedName, null, null,
                    false, false, false, true, false, now, null,
                    "Automated verification is not yet available for the selected council. Signup can continue and your registration will be reviewed manually.");
        }

        String normalized = RegistrationNumberNormalizer.normalizeForCouncil(council, submitted);
        if (!RegistrationNumberNormalizer.isFormatResolvable(council, normalized)) {
            return buildResult(council, null, submitted, normalized,
                    VerificationStatus.MANUAL_REVIEW_REQUIRED, "UNRESOLVED_REG_NO_FORMAT",
                    submittedName, null, null,
                    false, false, RegistrySyncServiceImpl.isStale(council, now), true, false, now, null,
                    "This registration number format could not be resolved safely for " + council.getCouncilName()
                            + ". Routed for manual admin review.");
        }

        if (doctorProfileDao.existsActiveRegistrationClaimConflict(
                council.getId(), normalized, CLAIMING_STATUSES, excludeUserId)) {
            return duplicateResult(council, submitted, normalized, submittedName, "DUPLICATE_CONFLICT", now);
        }

        if (council.getLastSuccessfulSyncAt() == null) {
            return buildResult(council, null, submitted, normalized,
                    VerificationStatus.SOURCE_UNAVAILABLE, "REGISTRY_NOT_YET_SYNCED",
                    submittedName, null, null,
                    false, false, true, true, false, now, null,
                    "The local registry for " + council.getCouncilName()
                            + " has not completed its initial synchronization yet. Pending manual review.");
        }

        boolean stale = RegistrySyncServiceImpl.isStale(council, now);
        var maybeRecord = registryDao.findRecordByCouncilAndNormalizedRegNo(council.getId(), normalized);
        if (maybeRecord.isEmpty()) {
            return buildResult(council, null, submitted, normalized,
                    VerificationStatus.NOT_FOUND, "NO_EXACT_MATCH",
                    submittedName, null, null,
                    false, false, stale, true, false, now, null,
                    "No exact registration number match was found in KittyP's " + council.getCouncilName() + " registry.");
        }

        VeterinaryRegistryRecord record = maybeRecord.get();
        if (record.isHasSourceConflict()) {
            return buildResult(council, record, submitted, normalized,
                    VerificationStatus.AMBIGUOUS, "SOURCE_CONFLICT",
                    submittedName, record.getRegisteredNameRaw(), null,
                    false, true, stale, true, false, now, null,
                    "Multiple conflicting source entries exist for this registration number. Admin review is required.");
        }

        if (!record.isPresentInLatestSync()) {
            return buildResult(council, record, submitted, normalized,
                    VerificationStatus.STATUS_UNCLEAR, "HISTORICAL_RECORD_MISSING_FROM_LATEST_SYNC",
                    submittedName, record.getRegisteredNameRaw(), null,
                    VeterinarianNameMatcher.matches(submittedName, record.getRegisteredNameRaw()),
                    true, stale, true, false, now, null,
                    "A historical record was found, but it was absent from the latest registry sync. Admin review is required.");
        }

        String officialName = record.getRegisteredNameRaw();
        boolean exactNameMatch = VeterinarianNameMatcher.matches(submittedName, officialName);
        boolean firstLastMatch = !exactNameMatch
                && !hasText(registeredNameOverride)
                && VeterinarianNameMatcher.matchesFirstAndLast(firstName, lastName, officialName);
        if (!exactNameMatch && !firstLastMatch) {
            return buildResult(council, record, submitted, normalized,
                    VerificationStatus.NAME_MISMATCH, "NAME_MISMATCH",
                    submittedName, officialName, null,
                    false, true, stale, true, false, now, null,
                    "Exact registration number found, but the registered name differs from the submitted name. Confirm the official display name or request admin review.");
        }

        // Provisional registrations must NEVER qualify for automatic MATCH / VERIFIED.
        if (record.getOfficialStatusNormalized() == OfficialStatus.PROVISIONAL) {
            return buildResult(council, record, submitted, normalized,
                    VerificationStatus.STATUS_UNCLEAR, "PROVISIONAL_REGISTRATION_REQUIRES_REVIEW",
                    submittedName, officialName, officialName,
                    true, true, stale, true, false, now, null,
                    "Provisional registration matched in the local registry. Provisional entries require manual administrator review.");
        }

        if (record.getOfficialStatusNormalized() != OfficialStatus.ACTIVE) {
            return buildResult(council, record, submitted, normalized,
                    VerificationStatus.STATUS_UNCLEAR, "STATUS_" + record.getOfficialStatusNormalized().name(),
                    submittedName, officialName, officialName,
                    true, true, stale, true, false, now, null,
                    "Registration number and name matched, but the official registration status ("
                            + record.getOfficialStatusNormalized().name() + ") requires administrator review.");
        }

        if (stale) {
            return buildResult(council, record, submitted, normalized,
                    VerificationStatus.DATA_STALE, "EXACT_MATCH_DATA_STALE",
                    submittedName, officialName, officialName,
                    true, true, true, true, false, now, null,
                    "Registration number and name matched, but the local registry data is overdue for synchronization. Captured for admin review.");
        }

        String outcomeCode = firstLastMatch ? "FIRST_LAST_MATCH_PENDING_REVIEW" : "EXACT_MATCH_PENDING_REVIEW";
        String message = firstLastMatch
                ? "Registration number and first/last name matched the local registry. Evidence captured for administrator review."
                : "Exact registration number and name matched the local registry. Evidence captured for administrator review.";
        return buildResult(council, record, submitted, normalized,
                VerificationStatus.MATCH, outcomeCode,
                submittedName, officialName, officialName,
                true, true, false, true, false, now, null,
                message);
    }

    private VerificationResult buildConfirmedNameResult(
            VerificationResult current, String submittedName, LocalDateTime now) {
        return new VerificationResult(
                current.councilId(),
                current.councilCode(),
                current.councilName(),
                current.stateUtCode(),
                current.stateUtName(),
                current.registryRecordId(),
                SOURCE_LOCAL_REGISTRY,
                current.submittedRegistrationNumber(),
                current.normalizedRegistrationNumber(),
                VerificationStatus.MANUAL_REVIEW_REQUIRED,
                "NAME_CONFIRMED_PENDING_REVIEW",
                submittedName,
                current.officialSourceName(),
                current.officialSourceName(),
                current.officialStatus(),
                false,
                true,
                current.freshnessWarning(),
                current.lastSyncedAt(),
                autoVerifyEnabled,
                true,
                false,
                now,
                null,
                "Official registered name saved on your doctor profile (account name unchanged) and queued for admin review.");
    }

    private VeterinaryCouncil resolveCouncil(String councilCode, String stateUtCode) {
        if (hasText(councilCode)) {
            return registryDao.findCouncilByCode(councilCode).orElse(null);
        }
        if (hasText(stateUtCode)) {
            List<VeterinaryCouncil> matches = registryDao.findActiveCouncilsByStateUtCode(stateUtCode);
            return matches.size() == 1 ? matches.get(0) : null;
        }
        return null;
    }

    private VerificationResult saveWithDuplicateGuard(
            DoctorProfile profile, VerificationResult result, String updatedRegistrationNumber) {
        try {
            VerificationResult saved = runInRequiresNew(() -> {
                DoctorProfile target = requiresNewTx != null
                        ? doctorProfileDao.findByUuid(profile.getUuid())
                        : profile;
                if (updatedRegistrationNumber != null) {
                    clearVerificationState(target);
                    target.setRegistrationNumber(updatedRegistrationNumber);
                }
                applyResultToProfile(target, result);
                doctorProfileDao.saveAndFlush(target);
                return result;
            });
            if (updatedRegistrationNumber != null) {
                clearVerificationState(profile);
                profile.setRegistrationNumber(updatedRegistrationNumber);
            }
            applyResultToProfile(profile, saved);
            return saved;
        } catch (DataIntegrityViolationException e) {
            if (!isUniqueConstraintViolation(e)) {
                throw e;
            }
            log.warn("Concurrent duplicate registration conflict for profile {}", profile.getUuid());
            VeterinaryCouncil council = result.councilId() == null ? null
                    : registryDao.findCouncilById(result.councilId()).orElse(null);
            VerificationResult blocked = duplicateResult(council,
                    result.submittedRegistrationNumber(),
                    result.normalizedRegistrationNumber(),
                    result.submittedName(),
                    "CONCURRENT_DUPLICATE_CONFLICT",
                    LocalDateTime.now());
            VerificationResult saved = runInRequiresNew(() -> {
                DoctorProfile target = requiresNewTx != null
                        ? doctorProfileDao.findByUuid(profile.getUuid())
                        : profile;
                if (updatedRegistrationNumber != null) {
                    clearVerificationState(target);
                    target.setRegistrationNumber(updatedRegistrationNumber);
                }
                applyResultToProfile(target, blocked);
                doctorProfileDao.saveAndFlush(target);
                return blocked;
            });
            if (updatedRegistrationNumber != null) {
                clearVerificationState(profile);
                profile.setRegistrationNumber(updatedRegistrationNumber);
            }
            applyResultToProfile(profile, saved);
            return saved;
        }
    }

    private void applyResultToProfile(DoctorProfile profile, VerificationResult result) {
        profile.setRegistrationCouncilId(result.councilId());
        profile.setRegistrationRegistryRecordId(result.registryRecordId());
        profile.setRegistrationNumberNormalized(result.normalizedRegistrationNumber());
        profile.setRegistrationVerificationStatus(result.status());
        profile.setRegistrationVerificationSource(result.councilCode() != null ? SOURCE_LOCAL_REGISTRY : null);
        profile.setRegistrationVerificationOutcomeCode(result.outcomeCode());
        profile.setRegistrationSubmittedNameSnapshot(truncate(result.submittedName(), 255));
        profile.setRegistrationSourceName(truncate(result.officialSourceName(), 255));
        profile.setRegistrationCheckedAt(result.checkedAt());
        profile.setRegistrationVerifiedAt(result.status() == VerificationStatus.VERIFIED
                ? (result.verifiedAt() != null ? result.verifiedAt() : LocalDateTime.now())
                : null);
        if (hasText(result.registeredDisplayName())) {
            profile.setRegisteredDisplayName(truncate(result.registeredDisplayName(), 255));
        }
    }

    private void clearVerificationState(DoctorProfile profile) {
        profile.setRegistrationCouncilId(null);
        profile.setRegistrationRegistryRecordId(null);
        profile.setRegistrationNumberNormalized(null);
        profile.setRegisteredDisplayName(null);
        profile.setRegistrationVerificationStatus(VerificationStatus.UNVERIFIED);
        profile.setRegistrationVerificationSource(null);
        profile.setRegistrationVerificationOutcomeCode(null);
        profile.setRegistrationSourceName(null);
        profile.setRegistrationSubmittedNameSnapshot(null);
        profile.setRegistrationCheckedAt(null);
        profile.setRegistrationVerifiedAt(null);
        profile.setRegistrationEvidenceReference(null);
        profile.setRegistrationDecidedByUserId(null);
        profile.setRegistrationDecidedAt(null);
        profile.setRegistrationDecisionReason(null);
    }

    private VerificationResult duplicateResult(
            VeterinaryCouncil council, String submitted, String normalized,
            String submittedName, String outcomeCode, LocalDateTime now) {
        return buildResult(council, null, submitted, normalized,
                VerificationStatus.DUPLICATE_BLOCKED, outcomeCode,
                submittedName, null, null,
                false, false, RegistrySyncServiceImpl.isStale(council, now), true, true, now, null,
                "This registration number is already verified against another active KittyP doctor identity. Automatic verification is blocked pending admin reconciliation.");
    }

    private VerificationResult buildResult(
            VeterinaryCouncil council,
            VeterinaryRegistryRecord record,
            String submittedRegNo,
            String normalizedRegNo,
            VerificationStatus status,
            String outcomeCode,
            String submittedName,
            String officialSourceName,
            String registeredDisplayName,
            boolean nameMatched,
            boolean exactNumberMatched,
            boolean freshnessWarning,
            boolean manualReviewRequired,
            boolean duplicateConflict,
            LocalDateTime checkedAt,
            LocalDateTime verifiedAt,
            String message) {
        return new VerificationResult(
                council != null ? council.getId() : null,
                council != null ? council.getCouncilCode() : null,
                council != null ? council.getCouncilName() : null,
                council != null ? council.getStateUtCode() : null,
                council != null ? council.getStateUtName() : null,
                record != null ? record.getId() : null,
                SOURCE_LOCAL_REGISTRY,
                submittedRegNo,
                normalizedRegNo,
                status,
                outcomeCode,
                submittedName,
                officialSourceName,
                registeredDisplayName,
                record != null ? record.getOfficialStatusNormalized() : null,
                nameMatched,
                exactNumberMatched,
                freshnessWarning,
                council != null ? council.getLastSuccessfulSyncAt() : null,
                autoVerifyEnabled,
                manualReviewRequired,
                duplicateConflict,
                checkedAt,
                verifiedAt,
                message);
    }

    private static String resolveSubmittedName(String firstName, String lastName, String override) {
        if (hasText(override)) {
            return override.trim().replaceAll("\\s+", " ");
        }
        return VeterinarianNameMatcher.joinName(firstName, lastName);
    }

    private static boolean isUniqueConstraintViolation(Throwable error) {
        for (Throwable cur = error; cur != null; cur = cur.getCause()) {
            if (cur instanceof java.sql.SQLException sqlEx && "23505".equals(sqlEx.getSQLState())) {
                return true;
            }
            String msg = cur.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase(java.util.Locale.ROOT);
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

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String safeTrim(String value) {
        return value == null ? null : value.trim();
    }

    private static String truncate(String value, int maxLen) {
        return value == null || value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
