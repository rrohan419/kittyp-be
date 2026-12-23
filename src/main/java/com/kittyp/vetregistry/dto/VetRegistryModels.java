package com.kittyp.vetregistry.dto;

import java.time.LocalDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Cohesive DTOs and enums for the Central Indian Veterinary Registry.
 * Strictly separate from {@link com.kittyp.doctor.enums.DoctorStatus} and admin checklist booleans.
 */
public final class VetRegistryModels {

    private VetRegistryModels() {
    }

    /**
     * Registration verification lifecycle status.
     * Retains {@code ADMIN_REVIEW_REQUIRED} and {@code SOURCE_UNAVAILABLE} for safe reading
     * of existing local dev rows.
     */
    public enum VerificationStatus {
        UNVERIFIED,
        PENDING,
        MATCH,
        VERIFIED,
        NAME_MISMATCH,
        NOT_FOUND,
        AMBIGUOUS,
        STATUS_UNCLEAR,
        DATA_STALE,
        COUNCIL_NOT_INTEGRATED,
        SOURCE_UNAVAILABLE,
        MANUAL_REVIEW_REQUIRED,
        ADMIN_REVIEW_REQUIRED,
        DUPLICATE_BLOCKED,
        REJECTED
    }

    public enum OfficialStatus {
        ACTIVE,
        PROVISIONAL,
        INACTIVE,
        SUSPENDED,
        CANCELLED,
        UNKNOWN
    }

    public enum SyncMode {
        API_LISTING,
        CSV_UPLOAD,
        MANUAL_ONLY
    }

    public enum SyncTriggerType {
        SCHEDULED,
        MANUAL_ADMIN,
        CSV_UPLOAD
    }

    public enum SyncRunStatus {
        RUNNING,
        SUCCESS,
        PARTIAL_SUCCESS,
        FAILED
    }

    public enum HistoryChangeType {
        CREATED,
        UPDATED,
        MISSING_FROM_SYNC,
        REAPPEARED,
        CONFLICT_DETECTED
    }

    public enum NameResolutionAction {
        CONFIRM_OFFICIAL_NAME,
        REQUEST_ADMIN_REVIEW
    }

    public enum AdminDecision {
        APPROVE,
        REJECT,
        REQUIRE_REVIEW
    }

    /** Minimal normalized source row passed from any council adapter or file parser (zero PII). */
    public record SyncCandidateRow(
            String registrationNumberRaw,
            String registeredNameRaw,
            String registrationCategory,
            String officialStatusRaw,
            OfficialStatus officialStatusOverride,
            String sourceRecordId) {

        public SyncCandidateRow(
                String registrationNumberRaw,
                String registeredNameRaw,
                String registrationCategory,
                String officialStatusRaw,
                String sourceRecordId) {
            this(registrationNumberRaw, registeredNameRaw, registrationCategory, officialStatusRaw, null, sourceRecordId);
        }
    }

    public record CouncilPublicDto(
            Long id,
            String councilCode,
            String stateUtCode,
            String stateUtName,
            String councilName,
            boolean integrationEnabled,
            String regNoPrefix,
            int freshnessDays) {
    }

    public record CouncilAdminDto(
            Long id,
            String councilCode,
            String stateUtCode,
            String stateUtName,
            String councilName,
            String officialWebsite,
            String coverageCategory,
            boolean integrationEnabled,
            SyncMode syncMode,
            String syncCron,
            int freshnessDays,
            String regNoPrefix,
            String regNoFormatRegex,
            LocalDateTime lastSuccessfulSyncAt,
            boolean stale,
            long totalRecords,
            long presentRecords,
            long conflictRecords) {
    }

    public record RegistryRecordDto(
            Long id,
            Long councilId,
            String councilCode,
            String stateUtName,
            String registrationNumberRaw,
            String registrationNumberNormalized,
            String registeredNameRaw,
            String registrationCategory,
            String officialStatusRaw,
            OfficialStatus officialStatusNormalized,
            String sourceRecordId,
            boolean presentInLatestSync,
            boolean hasSourceConflict,
            String conflictDetails,
            LocalDateTime firstImportedAt,
            LocalDateTime lastSeenAt,
            LocalDateTime lastSourceVerifiedAt,
            LocalDateTime lastChangeDetectedAt) {
    }

    public record RecordHistoryDto(
            Long id,
            Long registryRecordId,
            Long syncRunId,
            HistoryChangeType changeType,
            String previousNameRaw,
            String newNameRaw,
            String previousStatusRaw,
            String newStatusRaw,
            String previousCategory,
            String newCategory,
            Boolean previousPresentFlag,
            Boolean newPresentFlag,
            String details,
            LocalDateTime detectedAt) {
    }

    public record SyncRunDto(
            Long id,
            Long councilId,
            String councilCode,
            String councilName,
            SyncTriggerType triggerType,
            Long triggeredByUserId,
            SyncRunStatus status,
            LocalDateTime startedAt,
            LocalDateTime completedAt,
            int recordsFetched,
            int recordsInserted,
            int recordsUpdated,
            int recordsUnchanged,
            int recordsMissing,
            int recordsConflicts,
            int recordsSkippedJunk,
            String errorSummary) {
    }

    public record DecisionDto(
            Long id,
            Long doctorProfileId,
            Long actorUserId,
            String actorEmail,
            AdminDecision decision,
            VerificationStatus verificationStatus,
            String reason,
            String evidenceReference,
            String registeredDisplayName,
            LocalDateTime createdAt) {
    }

    public record VerifyRequest(
            @Size(max = 32) String councilCode,
            @Size(max = 16) String stateUtCode,
            @NotBlank(message = "Registration number is required") @Size(max = 100) String registrationNumber,
            @NotBlank(message = "First name is required") @Size(max = 100) String firstName,
            @NotBlank(message = "Last name is required") @Size(max = 100) String lastName,
            @Size(max = 255) String registeredName) {
    }

    public record SelfVerifyRequest(
            @Size(max = 32) String councilCode,
            @Size(max = 16) String stateUtCode,
            @Size(max = 100) String registrationNumber,
            @Size(max = 255) String registeredName) {
    }

    public record NameResolutionRequest(
            @NotNull(message = "Action is required") NameResolutionAction action,
            @Size(max = 1000) String reason) {
    }

    public record AdminDecisionRequest(
            @NotNull(message = "Decision is required") AdminDecision decision,
            @NotBlank(message = "A decision reason is required") @Size(max = 2000) String reason,
            @NotBlank(message = "An evidence reference is required") @Size(max = 500) String evidenceReference,
            @Size(max = 255) String registeredDisplayName) {
    }

    public record VerificationResult(
            Long councilId,
            String councilCode,
            String councilName,
            String stateUtCode,
            String stateUtName,
            Long registryRecordId,
            String source,
            String submittedRegistrationNumber,
            String normalizedRegistrationNumber,
            VerificationStatus status,
            String outcomeCode,
            String submittedName,
            String officialSourceName,
            String registeredDisplayName,
            OfficialStatus officialStatus,
            boolean nameMatched,
            boolean exactNumberMatched,
            boolean freshnessWarning,
            LocalDateTime lastSyncedAt,
            boolean autoVerifyEnabled,
            boolean manualReviewRequired,
            boolean duplicateConflict,
            LocalDateTime checkedAt,
            LocalDateTime verifiedAt,
            String message) {
    }
}
