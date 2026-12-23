package com.kittyp.vetregistry.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import com.kittyp.common.exception.CustomException;
import com.kittyp.doctor.dao.DoctorProfileDao;
import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.doctor.enums.DoctorStatus;
import com.kittyp.user.dao.UserDao;
import com.kittyp.user.entity.User;
import com.kittyp.vetregistry.dao.VeterinaryRegistryDao;
import com.kittyp.vetregistry.dto.VetRegistryModels.AdminDecision;
import com.kittyp.vetregistry.dto.VetRegistryModels.AdminDecisionRequest;
import com.kittyp.vetregistry.dto.VetRegistryModels.DecisionDto;
import com.kittyp.vetregistry.dto.VetRegistryModels.NameResolutionAction;
import com.kittyp.vetregistry.dto.VetRegistryModels.NameResolutionRequest;
import com.kittyp.vetregistry.dto.VetRegistryModels.OfficialStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.VerificationResult;
import com.kittyp.vetregistry.dto.VetRegistryModels.VerificationStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.VerifyRequest;
import com.kittyp.vetregistry.entity.DoctorRegistrationDecision;
import com.kittyp.vetregistry.entity.VeterinaryCouncil;
import com.kittyp.vetregistry.entity.VeterinaryRegistryRecord;

class VeterinaryRegistrationVerificationServiceTest {

    private DoctorProfileDao doctorProfileDao;
    private VeterinaryRegistryDao registryDao;
    private UserDao userDao;
    private VeterinaryCouncil mhCouncil;
    private VeterinaryCouncil unintegratedCouncil;
    private List<DoctorRegistrationDecision> savedDecisions;
    private VeterinaryRegistrationVerificationServiceImpl service;

    @BeforeEach
    void setUp() {
        doctorProfileDao = mock(DoctorProfileDao.class);
        registryDao = mock(VeterinaryRegistryDao.class);
        userDao = mock(UserDao.class);
        savedDecisions = new ArrayList<>();

        mhCouncil = VeterinaryCouncil.builder()
                .councilCode("MH_MSVC")
                .stateUtCode("MH")
                .stateUtName("Maharashtra")
                .councilName("Maharashtra State Veterinary Council")
                .integrationEnabled(true)
                .freshnessDays(45)
                .regNoPrefix("MSVC")
                .regNoFormatRegex("^MSVC\\d+$")
                .lastSuccessfulSyncAt(LocalDateTime.now().minusDays(2))
                .build();
        mhCouncil.setId(1L);

        unintegratedCouncil = VeterinaryCouncil.builder()
                .councilCode("UP_VC")
                .stateUtCode("UP")
                .stateUtName("Uttar Pradesh")
                .councilName("Uttar Pradesh Veterinary Council")
                .integrationEnabled(false)
                .freshnessDays(45)
                .build();
        unintegratedCouncil.setId(2L);

        when(registryDao.findCouncilByCode("MH_MSVC")).thenReturn(Optional.of(mhCouncil));
        when(registryDao.findCouncilByCode("UP_VC")).thenReturn(Optional.of(unintegratedCouncil));
        when(registryDao.findCouncilById(1L)).thenReturn(Optional.of(mhCouncil));
        when(registryDao.findCouncilById(2L)).thenReturn(Optional.of(unintegratedCouncil));
        when(doctorProfileDao.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(registryDao.saveDecision(any())).thenAnswer(inv -> {
            DoctorRegistrationDecision d = inv.getArgument(0);
            d.setId((long) (savedDecisions.size() + 1));
            savedDecisions.add(d);
            return d;
        });
        when(registryDao.findDecisionsByDoctorProfileId(any())).thenAnswer(inv -> savedDecisions);

        service = new VeterinaryRegistrationVerificationServiceImpl(
                doctorProfileDao, registryDao, userDao, false, null);
    }

    private VeterinaryRegistryRecord activeRecord(String normalized, String name) {
        VeterinaryRegistryRecord r = VeterinaryRegistryRecord.builder()
                .council(mhCouncil)
                .registrationNumberRaw(normalized)
                .registrationNumberNormalized(normalized)
                .registeredNameRaw(name)
                .registeredNameNormalized("norm")
                .officialStatusNormalized(OfficialStatus.ACTIVE)
                .presentInLatestSync(true)
                .hasSourceConflict(false)
                .firstImportedAt(LocalDateTime.now().minusDays(10))
                .lastSeenAt(LocalDateTime.now().minusDays(2))
                .build();
        r.setId(50L);
        return r;
    }

    @Test
    void returnsMatchRoutedToAdminReviewWithoutAutoApproval() {
        when(registryDao.findRecordByCouncilAndNormalizedRegNo(1L, "MSVC123"))
                .thenReturn(Optional.of(activeRecord("MSVC123", "DOE JOHN")));

        VerificationResult result = service.previewForSignup(
                new VerifyRequest("MH_MSVC", "MH", "msvc 123", "Dr. John", "Doe", null));

        assertEquals(VerificationStatus.MATCH, result.status());
        assertEquals("MSVC123", result.normalizedRegistrationNumber());
        assertTrue(result.nameMatched());
        assertTrue(result.exactNumberMatched());
        assertTrue(result.manualReviewRequired());
        assertFalse(result.autoVerifyEnabled());
        assertFalse(result.freshnessWarning());
    }

    @Test
    void returnsMatchForFirstAndLastNameOptionAAndStillRoutesToAdminReview() {
        when(registryDao.findRecordByCouncilAndNormalizedRegNo(1L, "MSVC10884"))
                .thenReturn(Optional.of(activeRecord("MSVC10884", "NITURE SUMEDH SANJAY")));

        VerificationResult preview = service.previewForSignup(
                new VerifyRequest("MH_MSVC", "MH", "10884", "Sumedh", "Niture", null));
        assertEquals(VerificationStatus.MATCH, preview.status());
        assertEquals("FIRST_LAST_MATCH_PENDING_REVIEW", preview.outcomeCode());
        assertTrue(preview.exactNumberMatched());
        assertTrue(preview.nameMatched());
        assertTrue(preview.manualReviewRequired());
        assertFalse(preview.autoVerifyEnabled());
    }

    @Test
    void returnsNameMismatchWhenFirstOrLastDiffersAndAllowsExplicitDisplayNameConfirmation() {
        when(registryDao.findRecordByCouncilAndNormalizedRegNo(1L, "MSVC10884"))
                .thenReturn(Optional.of(activeRecord("MSVC10884", "NITURE SUMEDH SANJAY")));

        VerificationResult preview = service.previewForSignup(
                new VerifyRequest("MH_MSVC", "MH", "10884", "Rohan", "Niture", null));
        assertEquals(VerificationStatus.NAME_MISMATCH, preview.status());
        assertTrue(preview.exactNumberMatched());
        assertFalse(preview.nameMatched());

        User doctorUser = new User();
        doctorUser.setId(10L);
        doctorUser.setFirstName("Rohan");
        doctorUser.setLastName("Niture");
        DoctorProfile profile = DoctorProfile.builder()
                .uuid("doc-1")
                .user(doctorUser)
                .status(DoctorStatus.DOCUMENTS_SUBMITTED)
                .registrationNumber("10884")
                .registrationCouncilId(1L)
                .registrationRegistryRecordId(50L)
                .registrationNumberNormalized("MSVC10884")
                .registrationVerificationStatus(VerificationStatus.NAME_MISMATCH)
                .registrationSourceName("NITURE SUMEDH SANJAY")
                .registrationSubmittedNameSnapshot("Rohan Niture")
                .checkDegree(false)
                .checkRegistrationNumber(false)
                .build();

        VerificationResult resolved = service.resolveNameMismatch(
                doctorUser, profile, new NameResolutionRequest(NameResolutionAction.CONFIRM_OFFICIAL_NAME, null));
        assertEquals(VerificationStatus.MANUAL_REVIEW_REQUIRED, resolved.status());
        assertEquals("NITURE SUMEDH SANJAY", profile.getRegisteredDisplayName());
        assertEquals("Rohan", doctorUser.getFirstName());
        assertEquals("Niture", doctorUser.getLastName());
        assertEquals(DoctorStatus.DOCUMENTS_SUBMITTED, profile.getStatus());
        assertFalse(profile.isCheckDegree());
        assertFalse(profile.isCheckRegistrationNumber());
    }

    @Test
    void returnsCouncilNotIntegratedNotFoundInsteadOfNotFound() {
        VerificationResult result = service.previewForSignup(
                new VerifyRequest("UP_VC", "UP", "UP-999", "Asha", "Verma", null));
        assertEquals(VerificationStatus.COUNCIL_NOT_INTEGRATED, result.status());
        assertTrue(result.manualReviewRequired());
    }

    @Test
    void returnsManualReviewRequiredForUnresolvableOrForeignFormat() {
        VerificationResult result = service.previewForSignup(
                new VerifyRequest("MH_MSVC", "MH", "GVC-123", "Asha", "Verma", null));
        assertEquals(VerificationStatus.MANUAL_REVIEW_REQUIRED, result.status());
        assertEquals("UNRESOLVED_REG_NO_FORMAT", result.outcomeCode());
    }

    @Test
    void provisionalRecordNeverQualifiesForAutomaticMatch() {
        VeterinaryRegistryRecord prov = activeRecord("MSVC55", "JOHN DOE");
        prov.setOfficialStatusNormalized(OfficialStatus.PROVISIONAL);
        when(registryDao.findRecordByCouncilAndNormalizedRegNo(1L, "MSVC55"))
                .thenReturn(Optional.of(prov));

        VerificationResult result = service.previewForSignup(
                new VerifyRequest("MH_MSVC", "MH", "MSVC-55", "John", "Doe", null));
        assertEquals(VerificationStatus.STATUS_UNCLEAR, result.status());
        assertEquals("PROVISIONAL_REGISTRATION_REQUIRES_REVIEW", result.outcomeCode());
        assertTrue(result.manualReviewRequired());
    }

    @Test
    void returnsDataStaleAmbiguousNotFoundAndSourceUnavailableProperly() {
        when(registryDao.findRecordByCouncilAndNormalizedRegNo(1L, "MSVC404")).thenReturn(Optional.empty());
        assertEquals(VerificationStatus.NOT_FOUND, service.previewForSignup(
                new VerifyRequest("MH_MSVC", "MH", "MSVC-404", "John", "Doe", null)).status());

        VeterinaryRegistryRecord conflict = activeRecord("MSVC777", "JOHN DOE");
        conflict.setHasSourceConflict(true);
        when(registryDao.findRecordByCouncilAndNormalizedRegNo(1L, "MSVC777")).thenReturn(Optional.of(conflict));
        assertEquals(VerificationStatus.AMBIGUOUS, service.previewForSignup(
                new VerifyRequest("MH_MSVC", "MH", "MSVC-777", "John", "Doe", null)).status());

        VeterinaryRegistryRecord missing = activeRecord("MSVC888", "JOHN DOE");
        missing.setPresentInLatestSync(false);
        when(registryDao.findRecordByCouncilAndNormalizedRegNo(1L, "MSVC888")).thenReturn(Optional.of(missing));
        assertEquals(VerificationStatus.STATUS_UNCLEAR, service.previewForSignup(
                new VerifyRequest("MH_MSVC", "MH", "MSVC-888", "John", "Doe", null)).status());

        mhCouncil.setLastSuccessfulSyncAt(LocalDateTime.now().minusDays(60));
        when(registryDao.findRecordByCouncilAndNormalizedRegNo(1L, "MSVC123"))
                .thenReturn(Optional.of(activeRecord("MSVC123", "JOHN DOE")));
        VerificationResult stale = service.previewForSignup(
                new VerifyRequest("MH_MSVC", "MH", "MSVC-123", "John", "Doe", null));
        assertEquals(VerificationStatus.DATA_STALE, stale.status());
        assertTrue(stale.freshnessWarning());

        mhCouncil.setLastSuccessfulSyncAt(null);
        assertEquals(VerificationStatus.SOURCE_UNAVAILABLE, service.previewForSignup(
                new VerifyRequest("MH_MSVC", "MH", "MSVC-123", "John", "Doe", null)).status());
    }

    @Test
    void checksDuplicatesOnlyAgainstConfirmedMatchAndVerifiedAndAllowsSameUserReverify() {
        assertEquals(EnumSet.of(VerificationStatus.MATCH, VerificationStatus.VERIFIED),
                VeterinaryRegistrationVerificationServiceImpl.CLAIMING_STATUSES);

        when(doctorProfileDao.existsActiveRegistrationClaimConflict(
                eq(1L), eq("MSVC123"), eq(VeterinaryRegistrationVerificationServiceImpl.CLAIMING_STATUSES), eq(null)))
                .thenReturn(true);
        VerificationResult blocked = service.previewForSignup(
                new VerifyRequest("MH_MSVC", "MH", "123", "John", "Doe", null));
        assertEquals(VerificationStatus.DUPLICATE_BLOCKED, blocked.status());
        assertTrue(blocked.duplicateConflict());

        // Same user (multi-role) excluded from conflict check
        when(doctorProfileDao.existsActiveRegistrationClaimConflict(
                eq(1L), eq("MSVC123"), eq(VeterinaryRegistrationVerificationServiceImpl.CLAIMING_STATUSES), eq(10L)))
                .thenReturn(false);
        when(registryDao.findRecordByCouncilAndNormalizedRegNo(1L, "MSVC123"))
                .thenReturn(Optional.of(activeRecord("MSVC123", "JOHN DOE")));
        VerificationResult sameUser = service.prepareForSignup(
                "MH_MSVC", "MH", "123", "John", "Doe", null, 10L);
        assertEquals(VerificationStatus.MATCH, sameUser.status());
    }

    @Test
    void adminDecisionWritesAuditRowWithoutTouchingDoctorStatusOrChecklist() {
        User admin = new User();
        admin.setId(99L);
        admin.setEmail("admin@kittyp.com");
        User docUser = new User();
        docUser.setId(10L);
        docUser.setFirstName("John");
        docUser.setLastName("Doe");
        DoctorProfile profile = DoctorProfile.builder()
                .uuid("doc-2")
                .user(docUser)
                .status(DoctorStatus.UNDER_REVIEW)
                .registrationCouncilId(1L)
                .registrationNumber("MSVC-123")
                .registrationNumberNormalized("MSVC123")
                .registrationSourceName("JOHN DOE")
                .checkDegree(false)
                .checkRegistrationCertificate(false)
                .checkRegistrationNumber(false)
                .build();
        profile.setId(20L);
        when(userDao.findOptionalById(99L)).thenReturn(Optional.of(admin));

        VerificationResult approved = service.adminRecordDecision(
                admin, profile, new AdminDecisionRequest(
                        AdminDecision.APPROVE, "Verified with certificate", "CERT-REF-1", "DR. JOHN DOE"));
        assertEquals(VerificationStatus.VERIFIED, approved.status());
        assertEquals(DoctorStatus.UNDER_REVIEW, profile.getStatus()); // Unchanged!
        assertFalse(profile.isCheckRegistrationNumber()); // Unchanged!
        assertEquals("John", docUser.getFirstName()); // Unchanged!
        assertEquals(1, savedDecisions.size());

        List<DecisionDto> history = service.getDecisionHistory(profile);
        assertEquals(1, history.size());
        assertEquals("admin@kittyp.com", history.get(0).actorEmail());
        assertEquals("CERT-REF-1", history.get(0).evidenceReference());
        assertNotNull(history.get(0).verificationStatus());
    }

    @Test
    void adminDecisionMapsConcurrentUniqueViolationToConflict() {
        User admin = new User();
        admin.setId(99L);
        DoctorProfile profile = DoctorProfile.builder()
                .uuid("doc-3")
                .status(DoctorStatus.UNDER_REVIEW)
                .registrationCouncilId(1L)
                .registrationNumber("MSVC-123")
                .registrationNumberNormalized("MSVC123")
                .build();
        when(doctorProfileDao.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("unique constraint uk_doctor_profiles_council_reg_verified"));

        assertThrows(CustomException.class, () -> service.adminRecordDecision(
                admin, profile, new AdminDecisionRequest(
                        AdminDecision.APPROVE, "Looks valid", "REF-2", null)));
        verify(doctorProfileDao).saveAndFlush(any());
    }

    @Test
    void rethrowsNonUniqueDataIntegrityViolationInsteadOfMaskingAsDuplicate() {
        User admin = new User();
        admin.setId(99L);
        DoctorProfile profile = DoctorProfile.builder()
                .uuid("doc-4")
                .status(DoctorStatus.UNDER_REVIEW)
                .registrationCouncilId(1L)
                .registrationNumber("MSVC-456")
                .registrationNumberNormalized("MSVC456")
                .build();
        when(doctorProfileDao.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("violates check constraint doctor_profiles_registration_verification_status_check"));

        assertThrows(DataIntegrityViolationException.class, () -> service.adminRecordDecision(
                admin, profile, new AdminDecisionRequest(
                        AdminDecision.APPROVE, "Looks valid", "REF-3", null)));
    }
}
