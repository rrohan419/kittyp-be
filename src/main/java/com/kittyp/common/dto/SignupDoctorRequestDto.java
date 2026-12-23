package com.kittyp.common.dto;

import com.kittyp.common.enums.DoctorSpecialization;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SignupDoctorRequestDto extends SignupRequestDto {

    private String phoneNumber;

    private String licenseNumber;

    @NotBlank
    private String registrationNumber;

    /** Optional veterinary council code (e.g. MH_MSVC) and state/UT code (e.g. MH). */
    private String councilCode;
    private String stateUtCode;

    /** Optional registered name override as shown on council register (never overwrites User names). */
    private String registeredName;

    private DoctorSpecialization specialization;
    private Double experience;
    /** Ignored on doctor signup — clinics register separately. Kept for backward-compatible payloads. */
    private String clinicName;
    /** Ignored on doctor signup — clinics register separately. */
    private String clinicAddress;
    private String professionalSummary;

    @NotBlank
    private String degreeCertificateUrl;

    @NotBlank
    private String registrationCertificateUrl;

    private String governmentIdUrl;
    /** Ignored on doctor signup — clinic photos belong to clinic verification. */
    private String clinicPhotosUrls;
    private String photoUrl;

    /** Optional clinic invite token — joins that clinic instead of creating a new one. */
    private String inviteToken;

    /**
     * Optional explicit doctor choice to adopt the official MSVC registered name as a
     * doctor-only display name when a name mismatch occurs. Never trusted as a verified flag.
     */
    private Boolean confirmRegisteredDisplayName;
}
