package com.kittyp.vetregistry.service;

import java.util.List;

import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.user.entity.User;
import com.kittyp.vetregistry.dto.VetRegistryModels.AdminDecisionRequest;
import com.kittyp.vetregistry.dto.VetRegistryModels.DecisionDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.NameResolutionRequest;
import com.kittyp.vetregistry.dto.VetRegistryModels.SelfVerifyRequest;
import com.kittyp.vetregistry.dto.VetRegistryModels.VerificationResult;
import com.kittyp.vetregistry.dto.VetRegistryModels.VerifyRequest;

/**
 * Local-registry veterinary registration verification service.
 * Strictly separate from {@link com.kittyp.doctor.enums.DoctorStatus}, document checklist
 * booleans, booking eligibility, and shared {@code User.firstName}/{@code lastName}.
 */
public interface VeterinaryRegistrationVerificationService {

    String SOURCE_LOCAL_REGISTRY = "CENTRAL_REGISTRY";

    boolean isAutoVerifyEnabled();

    void enforceSignupRateLimit(String clientIp);

    VerificationResult previewForSignup(VerifyRequest request);

    VerificationResult prepareForSignup(
            String councilCode,
            String stateUtCode,
            String registrationNumber,
            String firstName,
            String lastName,
            String registeredNameOverride,
            Long existingUserId);

    void applySignupVerification(
            DoctorProfile savedProfile,
            String submittedName,
            VerificationResult evaluatedResult,
            boolean confirmOfficialDisplayName);

    VerificationResult verifyForDoctor(User actor, DoctorProfile profile, SelfVerifyRequest request);

    VerificationResult resolveNameMismatch(User actor, DoctorProfile profile, NameResolutionRequest request);

    void resetIfRegistrationChanged(DoctorProfile profile, Long previousCouncilId, String previousRaw,
            Long nextCouncilId, String nextRaw);

    VerificationResult adminRecheck(DoctorProfile profile);

    VerificationResult adminRecordDecision(User adminActor, DoctorProfile profile, AdminDecisionRequest request);

    List<DecisionDto> getDecisionHistory(DoctorProfile profile);
}
