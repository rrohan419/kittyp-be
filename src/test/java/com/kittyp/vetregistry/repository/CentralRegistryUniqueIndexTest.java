package com.kittyp.vetregistry.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.EnumSet;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.doctor.enums.DoctorStatus;
import com.kittyp.doctor.repository.DoctorProfileRepository;
import com.kittyp.user.entity.User;
import com.kittyp.user.repository.UserRepository;
import com.kittyp.vetregistry.dto.VetRegistryModels.OfficialStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.VerificationStatus;
import com.kittyp.vetregistry.entity.VeterinaryCouncil;
import com.kittyp.vetregistry.entity.VeterinaryRegistryRecord;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=never"
})
class CentralRegistryUniqueIndexTest {

    @Autowired
    private VeterinaryCouncilRepository councilRepository;

    @Autowired
    private VeterinaryRegistryRecordRepository recordRepository;

    @Autowired
    private DoctorProfileRepository doctorProfileRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void allowsSameNumberAcrossDifferentCouncilsAndBlocksSameCouncilDuplicate() {
        LocalDateTime now = LocalDateTime.now();
        VeterinaryCouncil mh = saveCouncil("MH_MSVC", "MH", "Maharashtra", now);
        VeterinaryCouncil gj = saveCouncil("GJ_VC", "GJ", "Gujarat", now);

        recordRepository.saveAndFlush(record(mh, "123", "DOC ONE", now));
        recordRepository.saveAndFlush(record(gj, "123", "DOC TWO", now));
        assertEquals(2, recordRepository.count());

        assertThrows(DataIntegrityViolationException.class, () ->
                recordRepository.saveAndFlush(record(mh, "123", "DOC DUPLICATE", now)));
    }

    @Test
    void doctorConflictQueryScopesByCouncilAndClaimingStatusesOnly() {
        LocalDateTime now = LocalDateTime.now();
        VeterinaryCouncil mh = saveCouncil("MH_MSVC", "MH", "Maharashtra", now);
        VeterinaryCouncil gj = saveCouncil("GJ_VC", "GJ", "Gujarat", now);

        User u1 = saveUser("u1@test.com", now);
        User u2 = saveUser("u2@test.com", now);

        DoctorProfile manualReview = doctor(u1, mh.getId(), "MSVC123",
                VerificationStatus.MANUAL_REVIEW_REQUIRED, now);
        doctorProfileRepository.saveAndFlush(manualReview);

        // MANUAL_REVIEW_REQUIRED must NOT block another doctor
        var claiming = EnumSet.of(VerificationStatus.MATCH, VerificationStatus.VERIFIED);
        assertFalse(doctorProfileRepository.existsActiveRegistrationClaimConflictExcludingUser(
                mh.getId(), "MSVC123", claiming, u2.getId()));

        // Confirmed VERIFIED on MH must block u2 on MH, NOT on GJ, and NOT u1 itself
        DoctorProfile verified = doctor(u2, mh.getId(), "MSVC123",
                VerificationStatus.VERIFIED, now);
        doctorProfileRepository.saveAndFlush(verified);

        assertTrue(doctorProfileRepository.existsActiveRegistrationClaimConflictExcludingUser(
                mh.getId(), "MSVC123", claiming, u1.getId()));
        assertFalse(doctorProfileRepository.existsActiveRegistrationClaimConflictExcludingUser(
                mh.getId(), "MSVC123", claiming, u2.getId()));
        assertFalse(doctorProfileRepository.existsActiveRegistrationClaimConflictExcludingUser(
                gj.getId(), "MSVC123", claiming, u1.getId()));
    }

    private VeterinaryCouncil saveCouncil(String code, String stateCode, String stateName, LocalDateTime now) {
        VeterinaryCouncil c = VeterinaryCouncil.builder()
                .councilCode(code)
                .stateUtCode(stateCode)
                .stateUtName(stateName)
                .councilName(stateName + " Council")
                .integrationEnabled(true)
                .build();
        c.setCreatedAt(now);
        return councilRepository.saveAndFlush(c);
    }

    private VeterinaryRegistryRecord record(
            VeterinaryCouncil c, String norm, String name, LocalDateTime now) {
        VeterinaryRegistryRecord r = VeterinaryRegistryRecord.builder()
                .council(c)
                .registrationNumberRaw(norm)
                .registrationNumberNormalized(norm)
                .registeredNameRaw(name)
                .registeredNameNormalized(name.toLowerCase())
                .officialStatusNormalized(OfficialStatus.ACTIVE)
                .presentInLatestSync(true)
                .firstImportedAt(now)
                .lastSeenAt(now)
                .build();
        r.setCreatedAt(now);
        return r;
    }

    private User saveUser(String email, LocalDateTime now) {
        User u = new User();
        u.setFirstName("Test");
        u.setLastName("Doctor");
        u.setEmail(email);
        u.setPassword("secret");
        u.setCreatedAt(now);
        return userRepository.saveAndFlush(u);
    }

    private DoctorProfile doctor(
            User user, Long councilId, String norm, VerificationStatus status, LocalDateTime now) {
        DoctorProfile p = DoctorProfile.builder()
                .uuid("uuid-" + user.getEmail() + "-" + status.name())
                .user(user)
                .registrationCouncilId(councilId)
                .registrationNumber(norm)
                .registrationNumberNormalized(norm)
                .registrationVerificationStatus(status)
                .status(DoctorStatus.DOCUMENTS_SUBMITTED)
                .build();
        p.setCreatedAt(now);
        return p;
    }
}
