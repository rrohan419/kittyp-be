package com.kittyp.doctor.controller;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.kittyp.clinic.repository.ClinicDoctorRepository;
import com.kittyp.common.constants.ApiUrl;
import com.kittyp.common.constants.KeyConstant;
import com.kittyp.common.constants.ResponseMessage;
import com.kittyp.common.dto.ApiResponse;
import com.kittyp.common.dto.SuccessResponse;
import com.kittyp.common.exception.CustomException;
import com.kittyp.doctor.dao.DoctorProfileDao;
import com.kittyp.doctor.dto.DoctorReapplyRequest;
import com.kittyp.doctor.dto.DoctorVerificationModel;
import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.doctor.enums.DoctorStatus;
import com.kittyp.vetregistry.dao.VeterinaryRegistryDao;
import com.kittyp.vetregistry.dto.VetRegistryModels;
import com.kittyp.vetregistry.entity.VeterinaryCouncil;
import com.kittyp.vetregistry.entity.VeterinaryRegistryRecord;
import com.kittyp.vetregistry.service.VeterinaryRegistrationVerificationService;
import com.kittyp.notification.service.WhatsAppConnectionService;
import com.kittyp.notification.service.WhatsAppConnectionStatuses;
import com.kittyp.notification.service.WhatsAppCredentialsVerifier;
import com.kittyp.notification.service.WhatsAppEmbeddedSignupService;
import com.kittyp.notification.service.WhatsAppSettingsSupport;
import com.kittyp.user.dao.UserDao;
import com.kittyp.user.entity.User;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping(ApiUrl.BASE_URL)
@RequiredArgsConstructor
public class DoctorProfileController {

    private final DoctorProfileDao doctorProfileDao;
    private final ClinicDoctorRepository clinicDoctorRepository;
    private final UserDao userDao;
    private final ApiResponse<?> responseBuilder;
    private final WhatsAppCredentialsVerifier whatsAppCredentialsVerifier;
    private final WhatsAppConnectionService whatsAppConnectionService;
    private final WhatsAppEmbeddedSignupService whatsAppEmbeddedSignupService;
    private final VeterinaryRegistrationVerificationService veterinaryRegistrationVerificationService;
    private final VeterinaryRegistryDao veterinaryRegistryDao;

    @GetMapping(ApiUrl.DOCTOR_ME)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<DoctorVerificationModel>> myProfile() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userDao.userByEmail(email);
        DoctorProfile profile = doctorProfileDao.findByUserId(user.getId());
        if (profile == null) {
            throw new CustomException("Doctor profile not found", HttpStatus.NOT_FOUND);
        }
        Set<Long> clinicLinkedIds = clinicDoctorRepository.findActiveAffiliatedDoctorIds();
        boolean hasClinic = profile.getClinic() != null;
        boolean clinicPriority = hasClinic || clinicLinkedIds.contains(profile.getId());
        boolean requiresGovId = hasText(profile.getGovernmentIdUrl());
        String clinicAddress = hasClinic ? profile.getClinic().getAddress() : null;
        String clinicName = hasClinic ? profile.getClinic().getName() : null;
        String specialization = profile.getSpecialization() != null ? profile.getSpecialization().name() : null;

        VeterinaryCouncil council = profile.getRegistrationCouncilId() == null
                ? null : veterinaryRegistryDao.findCouncilById(profile.getRegistrationCouncilId()).orElse(null);
        VeterinaryRegistryRecord registryRecord = profile.getRegistrationRegistryRecordId() == null
                ? null : veterinaryRegistryDao.findRecordById(profile.getRegistrationRegistryRecordId()).orElse(null);
        boolean freshnessWarning = council != null
                && (council.getLastSuccessfulSyncAt() == null
                        || council.getLastSuccessfulSyncAt().plusDays(Math.max(1, council.getFreshnessDays()))
                                .isBefore(LocalDateTime.now()));

        DoctorVerificationModel model = new DoctorVerificationModel(
                profile.getUuid(),
                user.getFirstName(),
                user.getLastName(),
                user.getEmail(),
                profile.getPhoneNumber(),
                specialization,
                profile.getRegistrationNumber(),
                profile.getStatus(),
                profile.getDegreeCertificateUrl(),
                profile.getRegistrationCertificateUrl(),
                profile.getGovernmentIdUrl(),
                profile.getClinicPhotosUrls(),
                clinicAddress,
                clinicName,
                hasClinic || clinicPriority,
                clinicPriority,
                requiresGovId,
                false,
                false,
                profile.isEmailOtpVerified(),
                profile.isPhoneOtpVerified(),
                profile.isCheckMobileOtp(),
                profile.isCheckEmailOtp(),
                profile.isCheckGovernmentId(),
                profile.isCheckDegree(),
                profile.isCheckRegistrationCertificate(),
                profile.isCheckClinicAddress(),
                profile.isCheckRegistrationNumber(),
                profile.isCheckGoogleMapsMatch(),
                profile.isCheckClinicPhotos(),
                profile.getSubmittedAt(),
                profile.getReviewedAt(),
                profile.getReviewNotes(),
                profile.getRejectionReason(),
                profile.getRegistrationCouncilId(),
                council != null ? council.getCouncilCode() : null,
                council != null ? council.getCouncilName() : null,
                council != null ? council.getStateUtCode() : null,
                council != null ? council.getStateUtName() : null,
                profile.getRegistrationRegistryRecordId(),
                registryRecord != null ? registryRecord.getOfficialStatusNormalized() : null,
                freshnessWarning,
                council != null ? council.getLastSuccessfulSyncAt() : null,
                profile.getRegistrationNumberNormalized(),
                profile.getRegisteredDisplayName(),
                profile.getRegistrationVerificationStatus() != null
                        ? profile.getRegistrationVerificationStatus()
                        : VetRegistryModels.VerificationStatus.UNVERIFIED,
                profile.getRegistrationVerificationSource(),
                profile.getRegistrationVerificationOutcomeCode(),
                profile.getRegistrationSourceName(),
                profile.getRegistrationSubmittedNameSnapshot(),
                profile.getRegistrationCheckedAt(),
                profile.getRegistrationVerifiedAt(),
                profile.getRegistrationEvidenceReference(),
                profile.getRegistrationDecidedByUserId(),
                null,
                profile.getRegistrationDecidedAt(),
                profile.getRegistrationDecisionReason(),
                veterinaryRegistrationVerificationService.isAutoVerifyEnabled());
        return responseBuilder.buildSuccessResponse(model, ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @PostMapping(ApiUrl.DOCTOR_REGISTRATION_VERIFY)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<VetRegistryModels.VerificationResult>> verifyMyRegistration(
            @Valid @RequestBody(required = false) VetRegistryModels.SelfVerifyRequest request) {
        User user = currentUser();
        DoctorProfile profile = requireProfile(user);
        return responseBuilder.buildSuccessResponse(
                veterinaryRegistrationVerificationService.verifyForDoctor(user, profile, request),
                ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @PostMapping(ApiUrl.DOCTOR_REGISTRATION_NAME_RESOLUTION)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<VetRegistryModels.VerificationResult>> resolveRegistrationNameMismatch(
            @Valid @RequestBody VetRegistryModels.NameResolutionRequest request) {
        User user = currentUser();
        DoctorProfile profile = requireProfile(user);
        return responseBuilder.buildSuccessResponse(
                veterinaryRegistrationVerificationService.resolveNameMismatch(user, profile, request),
                ResponseMessage.SUCCESS, HttpStatus.OK);
    }

    @PostMapping(ApiUrl.DOCTOR_REAPPLY)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<DoctorVerificationModel>> reapply(
            @Valid @RequestBody DoctorReapplyRequest request) {
        User user = currentUser();
        DoctorProfile profile = requireProfile(user);
        if (profile.getStatus() != DoctorStatus.REJECTED) {
            throw new CustomException("Only rejected doctor profiles can be resubmitted", HttpStatus.BAD_REQUEST);
        }
        String previousRegistrationNumber = profile.getRegistrationNumber();
        Long previousCouncilId = profile.getRegistrationCouncilId();
        if (StringUtils.hasText(request.getRegistrationNumber())) {
            String nextRegistrationNumber = request.getRegistrationNumber().trim();
            veterinaryRegistrationVerificationService.resetIfRegistrationChanged(
                    profile, previousCouncilId, previousRegistrationNumber,
                    previousCouncilId, nextRegistrationNumber);
            profile.setRegistrationNumber(nextRegistrationNumber);
        }
        if (StringUtils.hasText(request.getDegreeCertificateUrl())) {
            profile.setDegreeCertificateUrl(request.getDegreeCertificateUrl().trim());
        }
        if (StringUtils.hasText(request.getRegistrationCertificateUrl())) {
            profile.setRegistrationCertificateUrl(request.getRegistrationCertificateUrl().trim());
        }
        if (StringUtils.hasText(request.getGovernmentIdUrl())) {
            profile.setGovernmentIdUrl(request.getGovernmentIdUrl().trim());
        }
        if (!StringUtils.hasText(profile.getRegistrationNumber())
                || !StringUtils.hasText(profile.getDegreeCertificateUrl())
                || !StringUtils.hasText(profile.getRegistrationCertificateUrl())) {
            throw new CustomException("Registration number, degree, and registration certificate are required",
                    HttpStatus.BAD_REQUEST);
        }
        profile.setCheckMobileOtp(false);
        profile.setCheckEmailOtp(false);
        profile.setCheckGovernmentId(false);
        profile.setCheckDegree(false);
        profile.setCheckRegistrationCertificate(false);
        profile.setCheckRegistrationNumber(false);
        profile.setReviewNotes(null);
        profile.setSubmittedAt(LocalDateTime.now());
        profile.setStatus(DoctorStatus.DOCUMENTS_SUBMITTED);
        doctorProfileDao.save(profile);
        return myProfile();
    }

    @GetMapping(ApiUrl.DOCTOR_WHATSAPP_SETTINGS)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<Map<String, Object>>> getWhatsAppSettings() {
        DoctorProfile profile = requireMyProfile();
        if (!WhatsAppSettingsSupport.isConfigured(
                profile.getWhatsappPhoneNumberId(),
                profile.getWhatsappBusinessAccountId(),
                profile.getWhatsappToken())) {
            return responseBuilder.buildSuccessResponse(
                    WhatsAppSettingsSupport.publicViewFull(
                            profile.getWhatsappPhoneNumberId(),
                            profile.getWhatsappBusinessAccountId(),
                            profile.getWhatsappToken(),
                            WhatsAppConnectionStatuses.DISCONNECTED,
                            profile.getWhatsappInvoiceTemplateStatus(),
                            null),
                    ResponseMessage.SUCCESS,
                    HttpStatus.OK);
        }
        return responseBuilder.buildSuccessResponse(
                whatsAppConnectionService.refreshDoctorTemplates(profile, false),
                ResponseMessage.SUCCESS,
                HttpStatus.OK);
    }

    @PostMapping(ApiUrl.DOCTOR_WHATSAPP_CONNECT_EMBEDDED)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<Map<String, Object>>> connectWhatsAppEmbedded(
            @Valid @RequestBody EmbeddedConnectRequest request) {
        DoctorProfile profile = requireMyProfile();
        WhatsAppEmbeddedSignupService.EmbeddedConnectResult result = whatsAppEmbeddedSignupService.complete(
                request.getCode(), request.getWabaId(), request.getPhoneNumberId());
        return responseBuilder.buildSuccessResponse(
                whatsAppConnectionService.connectDoctor(
                        profile, result.accessToken(), result.phoneNumberId(), result.wabaId(), true),
                ResponseMessage.SUCCESS,
                HttpStatus.OK);
    }

    @PutMapping(ApiUrl.DOCTOR_WHATSAPP_SETTINGS)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<Map<String, Object>>> updateWhatsAppSettings(
            @Valid @RequestBody WhatsAppSettingsRequest request) {
        DoctorProfile profile = requireMyProfile();
        String phoneNumberId = request.getPhoneNumberId().trim();
        String businessAccountId = request.getBusinessAccountId().trim();
        String tokenToStore;
        if (StringUtils.hasText(request.getToken())) {
            tokenToStore = request.getToken().trim();
        } else if (StringUtils.hasText(profile.getWhatsappToken())) {
            tokenToStore = profile.getWhatsappToken();
        } else {
            throw new CustomException("token is required for first-time WhatsApp setup", HttpStatus.BAD_REQUEST);
        }
        whatsAppCredentialsVerifier.verifyOrThrow(tokenToStore, phoneNumberId, businessAccountId);
        return responseBuilder.buildSuccessResponse(
                whatsAppConnectionService.connectDoctor(
                        profile, tokenToStore, phoneNumberId, businessAccountId, true),
                ResponseMessage.SUCCESS,
                HttpStatus.OK);
    }

    @PostMapping(ApiUrl.DOCTOR_WHATSAPP_SETUP_TEMPLATES)
    @PreAuthorize(KeyConstant.IS_ROLE_DOCTOR)
    public ResponseEntity<SuccessResponse<Map<String, Object>>> setupWhatsAppTemplates() {
        DoctorProfile profile = requireMyProfile();
        if (!WhatsAppSettingsSupport.isConfigured(
                profile.getWhatsappPhoneNumberId(),
                profile.getWhatsappBusinessAccountId(),
                profile.getWhatsappToken())) {
            throw new CustomException("Connect WhatsApp credentials first", HttpStatus.BAD_REQUEST);
        }
        return responseBuilder.buildSuccessResponse(
                whatsAppConnectionService.refreshDoctorTemplates(profile, true),
                ResponseMessage.SUCCESS,
                HttpStatus.OK);
    }

    private User currentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userDao.userByEmail(email);
    }

    private DoctorProfile requireProfile(User user) {
        DoctorProfile profile = doctorProfileDao.findByUserId(user.getId());
        if (profile == null) {
            throw new CustomException("Doctor profile not found", HttpStatus.NOT_FOUND);
        }
        return profile;
    }

    private DoctorProfile requireMyProfile() {
        return requireProfile(currentUser());
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    @Data
    public static class EmbeddedConnectRequest {
        @NotBlank
        @jakarta.validation.constraints.Size(max = 4096)
        private String code;
        @jakarta.validation.constraints.Size(max = 64)
        private String wabaId;
        @jakarta.validation.constraints.Size(max = 64)
        private String phoneNumberId;
    }

    @Data
    public static class WhatsAppSettingsRequest {
        @NotBlank
        @jakarta.validation.constraints.Size(max = 64)
        private String phoneNumberId;
        @NotBlank
        @jakarta.validation.constraints.Size(max = 64)
        private String businessAccountId;
        /** Optional on update if already set — omit to keep existing token. */
        @jakarta.validation.constraints.Size(max = 2048)
        private String token;
    }
}
