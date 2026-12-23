package com.kittyp.doctor.controller;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.kittyp.clinic.entity.Clinic;
import com.kittyp.clinic.enums.PracticeModel;
import com.kittyp.clinic.repository.ClinicDoctorRepository;
import com.kittyp.common.constants.ApiUrl;
import com.kittyp.common.constants.KeyConstant;
import com.kittyp.common.constants.ResponseMessage;
import com.kittyp.common.dto.ApiResponse;
import com.kittyp.common.dto.SuccessResponse;
import com.kittyp.common.exception.CustomException;
import com.kittyp.doctor.dao.DoctorProfileDao;
import com.kittyp.doctor.dto.DoctorChecklistUpdateRequest;
import com.kittyp.doctor.dto.DoctorStatusUpdateRequest;
import com.kittyp.doctor.dto.DoctorVerificationModel;
import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.doctor.enums.DoctorStatus;
import com.kittyp.vetregistry.dao.VeterinaryRegistryDao;
import com.kittyp.vetregistry.dto.VetRegistryModels;
import com.kittyp.vetregistry.entity.VeterinaryCouncil;
import com.kittyp.vetregistry.entity.VeterinaryRegistryRecord;
import com.kittyp.vetregistry.service.VeterinaryRegistrationVerificationService;
import com.kittyp.email.service.ZeptoMailService;
import com.kittyp.user.dao.UserDao;
import com.kittyp.user.entity.User;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequestMapping(ApiUrl.BASE_URL)
@RequiredArgsConstructor
public class AdminDoctorController {

    private final DoctorProfileDao doctorProfileDao;
    private final ClinicDoctorRepository clinicDoctorRepository;
    private final ZeptoMailService zeptoMailService;
    private final UserDao userDao;
    private final VeterinaryRegistrationVerificationService veterinaryRegistrationVerificationService;
    private final VeterinaryRegistryDao veterinaryRegistryDao;
    private final ApiResponse<?> responseBuilder;

    @Value("${app.frontend.base-url:http://localhost:8080}")
    private String frontendBaseUrl;

    @GetMapping(ApiUrl.ADMIN_DOCTORS)
    @PreAuthorize(KeyConstant.IS_ROLE_ADMIN_OR_MODERATOR)
    public ResponseEntity<SuccessResponse<List<DoctorVerificationModel>>> list(
            @RequestParam(required = false) DoctorStatus status) {
        Set<Long> clinicLinkedIds = clinicDoctorRepository.findActiveOrgAffiliatedDoctorIds();
        Map<Long, String> actorEmailCache = new HashMap<>();
        Map<Long, VeterinaryCouncil> councilCache = new HashMap<>();
        List<DoctorProfile> profiles = status == null
                ? doctorProfileDao.findAllOrdered()
                : doctorProfileDao.findByStatus(status);
        return responseBuilder.buildSuccessResponse(
                profiles.stream().map(p -> toModel(p, clinicLinkedIds, actorEmailCache, councilCache)).toList(),
                ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @GetMapping(ApiUrl.ADMIN_DOCTOR_BY_UUID)
    @PreAuthorize(KeyConstant.IS_ROLE_ADMIN_OR_MODERATOR)
    public ResponseEntity<SuccessResponse<DoctorVerificationModel>> detail(@PathVariable String uuid) {
        DoctorProfile profile = doctorProfileDao.findByUuid(uuid);
        Set<Long> clinicLinkedIds = clinicDoctorRepository.findActiveOrgAffiliatedDoctorIds();
        return responseBuilder.buildSuccessResponse(
                toModel(profile, clinicLinkedIds, new HashMap<>(), new HashMap<>()),
                ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @PostMapping(ApiUrl.ADMIN_DOCTOR_REGISTRATION_RECHECK)
    @PreAuthorize(KeyConstant.IS_ROLE_ADMIN_OR_MODERATOR)
    public ResponseEntity<SuccessResponse<VetRegistryModels.VerificationResult>> recheckRegistration(
            @PathVariable String uuid) {
        DoctorProfile profile = doctorProfileDao.findByUuid(uuid);
        return responseBuilder.buildSuccessResponse(
                veterinaryRegistrationVerificationService.adminRecheck(profile),
                ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @PatchMapping(ApiUrl.ADMIN_DOCTOR_REGISTRATION_DECISION)
    @PreAuthorize(KeyConstant.IS_ROLE_ADMIN_OR_MODERATOR)
    public ResponseEntity<SuccessResponse<DoctorVerificationModel>> recordRegistrationDecision(
            @PathVariable String uuid,
            @Valid @RequestBody VetRegistryModels.AdminDecisionRequest request) {
        User admin = currentAdminUser();
        DoctorProfile profile = doctorProfileDao.findByUuid(uuid);
        veterinaryRegistrationVerificationService.adminRecordDecision(admin, profile, request);
        Set<Long> clinicLinkedIds = clinicDoctorRepository.findActiveOrgAffiliatedDoctorIds();
        return responseBuilder.buildSuccessResponse(
                toModel(profile, clinicLinkedIds, new HashMap<>(), new HashMap<>()),
                ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @GetMapping(ApiUrl.ADMIN_DOCTOR_REGISTRATION_DECISIONS)
    @PreAuthorize(KeyConstant.IS_ROLE_ADMIN_OR_MODERATOR)
    public ResponseEntity<SuccessResponse<List<VetRegistryModels.DecisionDto>>> getRegistrationDecisions(
            @PathVariable String uuid) {
        DoctorProfile profile = doctorProfileDao.findByUuid(uuid);
        return responseBuilder.buildSuccessResponse(
                veterinaryRegistrationVerificationService.getDecisionHistory(profile),
                ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @PatchMapping(ApiUrl.ADMIN_DOCTOR_CHECKLIST)
    @PreAuthorize(KeyConstant.IS_ROLE_ADMIN_OR_MODERATOR)
    public ResponseEntity<SuccessResponse<DoctorVerificationModel>> updateChecklist(
            @PathVariable String uuid, @RequestBody DoctorChecklistUpdateRequest request) {
        DoctorProfile profile = doctorProfileDao.findByUuid(uuid);
        if (request.getCheckGovernmentId() != null) profile.setCheckGovernmentId(request.getCheckGovernmentId());
        if (request.getCheckDegree() != null) profile.setCheckDegree(request.getCheckDegree());
        if (request.getCheckRegistrationCertificate() != null) {
            profile.setCheckRegistrationCertificate(request.getCheckRegistrationCertificate());
        }
        if (request.getCheckClinicAddress() != null) profile.setCheckClinicAddress(request.getCheckClinicAddress());
        if (request.getCheckRegistrationNumber() != null) {
            profile.setCheckRegistrationNumber(request.getCheckRegistrationNumber());
        }
        if (request.getCheckGoogleMapsMatch() != null) {
            profile.setCheckGoogleMapsMatch(request.getCheckGoogleMapsMatch());
        }
        if (request.getCheckClinicPhotos() != null) profile.setCheckClinicPhotos(request.getCheckClinicPhotos());

        if (profile.getStatus() == DoctorStatus.DOCUMENTS_SUBMITTED && anyChecked(profile)) {
            profile.setStatus(DoctorStatus.UNDER_REVIEW);
        }
        Set<Long> clinicLinkedIds = clinicDoctorRepository.findActiveOrgAffiliatedDoctorIds();
        return responseBuilder.buildSuccessResponse(
                toModel(doctorProfileDao.save(profile), clinicLinkedIds, new HashMap<>(), new HashMap<>()),
                ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @PatchMapping(ApiUrl.ADMIN_DOCTOR_STATUS)
    @PreAuthorize(KeyConstant.IS_ROLE_ADMIN_OR_MODERATOR)
    public ResponseEntity<SuccessResponse<DoctorVerificationModel>> updateStatus(
            @PathVariable String uuid, @Valid @RequestBody DoctorStatusUpdateRequest request) {
        DoctorProfile profile = doctorProfileDao.findByUuid(uuid);
        DoctorStatus previous = profile.getStatus();
        DoctorStatus next = request.getStatus();
        String rejectionReason = request.getRejectionReason() == null
                ? null
                : request.getRejectionReason().trim();
        if (next == DoctorStatus.REJECTED && (rejectionReason == null || rejectionReason.isBlank())) {
            throw new CustomException("A rejection reason is required", HttpStatus.BAD_REQUEST);
        }

        if (next == DoctorStatus.VERIFIED || next == DoctorStatus.PUBLISHED) {
            if (!allApplicableChecksPassed(profile)) {
                throw new CustomException(
                        "All applicable verification checklist items must be confirmed before Verified/Published",
                        HttpStatus.BAD_REQUEST);
            }
        }

        profile.setStatus(next);
        if (request.getReviewNotes() != null) {
            profile.setReviewNotes(request.getReviewNotes());
        }
        if (next == DoctorStatus.REJECTED) {
            profile.setRejectionReason(rejectionReason);
        } else if (next == DoctorStatus.VERIFIED) {
            profile.setRejectionReason(null);
        }
        if (next == DoctorStatus.VERIFIED || next == DoctorStatus.PUBLISHED || next == DoctorStatus.REJECTED) {
            profile.setReviewedAt(LocalDateTime.now());
        }

        DoctorProfile saved = doctorProfileDao.save(profile);
        if (next == DoctorStatus.VERIFIED && previous != DoctorStatus.VERIFIED) {
            notifyDoctorVerified(saved);
        } else if (next == DoctorStatus.REJECTED) {
            notifyDoctorRejected(saved, rejectionReason);
        }

        Set<Long> clinicLinkedIds = clinicDoctorRepository.findActiveOrgAffiliatedDoctorIds();
        return responseBuilder.buildSuccessResponse(
                toModel(saved, clinicLinkedIds, new HashMap<>(), new HashMap<>()),
                ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    private void notifyDoctorVerified(DoctorProfile profile) {
        User user = profile.getUser();
        if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
            return;
        }
        String name = ((user.getFirstName() != null ? user.getFirstName() : "") + " "
                + (user.getLastName() != null ? user.getLastName() : "")).trim();
        String base = frontendBaseUrl == null || frontendBaseUrl.isBlank()
                ? "http://localhost:8080"
                : frontendBaseUrl.replaceAll("/$", "");
        String dashboardUrl = base + "/doctor";
        zeptoMailService.sendDoctorProfileVerified(user.getEmail(), name, dashboardUrl);
        log.info("Doctor profile verified email queued for {}", user.getEmail());
    }

    private void notifyDoctorRejected(DoctorProfile profile, String rejectionReason) {
        User user = profile.getUser();
        if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
            log.warn("Skipping doctor rejection email for profile {}: owner email is unavailable", profile.getUuid());
            return;
        }
        String name = ((user.getFirstName() != null ? user.getFirstName() : "") + " "
                + (user.getLastName() != null ? user.getLastName() : "")).trim();
        try {
            zeptoMailService.sendDoctorProfileRejected(user.getEmail(), name, rejectionReason);
        } catch (RuntimeException e) {
            log.warn("Failed to send doctor rejection email for profile {}: {}",
                    profile.getUuid(), e.getMessage());
        }
    }

    private boolean anyChecked(DoctorProfile p) {
        return p.isCheckGovernmentId() || p.isCheckDegree()
                || p.isCheckRegistrationCertificate() || p.isCheckClinicAddress()
                || p.isCheckRegistrationNumber() || p.isCheckGoogleMapsMatch() || p.isCheckClinicPhotos();
    }

    /**
     * Doctor verification is credentials-only. Clinic address, maps,
     * and photos are verified on the clinic account, not the doctor.
     */
    private boolean allApplicableChecksPassed(DoctorProfile p) {
        if (!p.isCheckDegree() || !p.isCheckRegistrationCertificate() || !p.isCheckRegistrationNumber()) {
            return false;
        }
        if (requiresGovernmentIdCheck(p) && !p.isCheckGovernmentId()) {
            return false;
        }
        return true;
    }

    private boolean requiresGovernmentIdCheck(DoctorProfile p) {
        return hasText(p.getGovernmentIdUrl());
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private boolean isPersonalPracticeClinic(Clinic clinic, DoctorProfile p) {
        return clinic != null && clinic.getPracticeModel() == PracticeModel.PERSONAL_PRACTICE;
    }

    private User currentAdminUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userDao.userByEmail(email);
    }

    private String resolveDecidedByEmail(Long userId, Map<Long, String> cache) {
        if (userId == null) {
            return null;
        }
        if (cache.containsKey(userId)) {
            return cache.get(userId);
        }
        String email = userDao.findOptionalById(userId).map(User::getEmail).orElse(null);
        cache.put(userId, email);
        return email;
    }

    private VeterinaryCouncil resolveCouncilCached(Long councilId, Map<Long, VeterinaryCouncil> cache) {
        if (councilId == null) {
            return null;
        }
        if (cache.containsKey(councilId)) {
            return cache.get(councilId);
        }
        VeterinaryCouncil council = veterinaryRegistryDao.findCouncilById(councilId).orElse(null);
        cache.put(councilId, council);
        return council;
    }

    private DoctorVerificationModel toModel(
            DoctorProfile p,
            Set<Long> orgAffiliatedIds,
            Map<Long, String> actorEmailCache,
            Map<Long, VeterinaryCouncil> councilCache) {
        boolean linkedToOrgClinic = p.getClinic() != null && !isPersonalPracticeClinic(p.getClinic(), p);
        boolean orgAffiliated = orgAffiliatedIds.contains(p.getId());
        boolean clinicPriority = linkedToOrgClinic || orgAffiliated;
        boolean hasClinic = clinicPriority;
        String clinicAddress = linkedToOrgClinic ? p.getClinic().getAddress() : null;
        String clinicName = linkedToOrgClinic ? p.getClinic().getName() : null;
        String specialization = p.getSpecialization() != null ? p.getSpecialization().name() : null;
        var user = p.getUser();
        VeterinaryCouncil council = resolveCouncilCached(p.getRegistrationCouncilId(), councilCache);
        VeterinaryRegistryRecord registryRecord = p.getRegistrationRegistryRecordId() == null
                ? null : veterinaryRegistryDao.findRecordById(p.getRegistrationRegistryRecordId()).orElse(null);
        boolean freshnessWarning = council != null
                && (council.getLastSuccessfulSyncAt() == null
                        || council.getLastSuccessfulSyncAt().plusDays(Math.max(1, council.getFreshnessDays()))
                                .isBefore(LocalDateTime.now()));
        return new DoctorVerificationModel(
                p.getUuid(),
                user != null ? user.getFirstName() : "",
                user != null ? user.getLastName() : "",
                user != null ? user.getEmail() : "",
                p.getPhoneNumber(),
                specialization,
                p.getRegistrationNumber(),
                p.getStatus(),
                p.getDegreeCertificateUrl(),
                p.getRegistrationCertificateUrl(),
                p.getGovernmentIdUrl(),
                p.getClinicPhotosUrls(),
                clinicAddress,
                clinicName,
                hasClinic,
                clinicPriority,
                requiresGovernmentIdCheck(p),
                false,
                false,
                p.isEmailOtpVerified(),
                p.isPhoneOtpVerified(),
                p.isCheckMobileOtp(),
                p.isCheckEmailOtp(),
                p.isCheckGovernmentId(),
                p.isCheckDegree(),
                p.isCheckRegistrationCertificate(),
                p.isCheckClinicAddress(),
                p.isCheckRegistrationNumber(),
                p.isCheckGoogleMapsMatch(),
                p.isCheckClinicPhotos(),
                p.getSubmittedAt(),
                p.getReviewedAt(),
                p.getReviewNotes(),
                p.getRejectionReason(),
                p.getRegistrationCouncilId(),
                council != null ? council.getCouncilCode() : null,
                council != null ? council.getCouncilName() : null,
                council != null ? council.getStateUtCode() : null,
                council != null ? council.getStateUtName() : null,
                p.getRegistrationRegistryRecordId(),
                registryRecord != null ? registryRecord.getOfficialStatusNormalized() : null,
                freshnessWarning,
                council != null ? council.getLastSuccessfulSyncAt() : null,
                p.getRegistrationNumberNormalized(),
                p.getRegisteredDisplayName(),
                p.getRegistrationVerificationStatus() != null
                        ? p.getRegistrationVerificationStatus()
                        : VetRegistryModels.VerificationStatus.UNVERIFIED,
                p.getRegistrationVerificationSource(),
                p.getRegistrationVerificationOutcomeCode(),
                p.getRegistrationSourceName(),
                p.getRegistrationSubmittedNameSnapshot(),
                p.getRegistrationCheckedAt(),
                p.getRegistrationVerifiedAt(),
                p.getRegistrationEvidenceReference(),
                p.getRegistrationDecidedByUserId(),
                resolveDecidedByEmail(p.getRegistrationDecidedByUserId(), actorEmailCache),
                p.getRegistrationDecidedAt(),
                p.getRegistrationDecisionReason(),
                veterinaryRegistrationVerificationService.isAutoVerifyEnabled());
    }
}
