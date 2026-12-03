package com.kittyp.clinic.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import com.kittyp.clinic.dao.ClinicDao;
import com.kittyp.clinic.dao.ClinicStaffDao;
import com.kittyp.clinic.entity.Clinic;
import com.kittyp.clinic.entity.ClinicDoctor;
import com.kittyp.clinic.entity.ClinicStaff;
import com.kittyp.clinic.enums.PracticeModel;
import com.kittyp.clinic.repository.ClinicDoctorRepository;
import com.kittyp.common.exception.CustomException;
import com.kittyp.user.dao.UserDao;
import com.kittyp.user.entity.User;

@ExtendWith(MockitoExtension.class)
class ClinicMessagingAccessTest {
    @Mock ClinicDao clinicDao;
    @Mock ClinicStaffDao clinicStaffDao;
    @Mock ClinicDoctorRepository clinicDoctorRepository;
    @Mock UserDao userDao;
    @InjectMocks ClinicServiceImpl service;

    @Test
    void privatePracticeOwnerCannotUseMessaging() {
        User owner = user(1L, "owner@example.com");
        Clinic clinic = clinic(10L, "private", PracticeModel.PERSONAL_PRACTICE, owner);
        when(clinicDao.findByUuid("private")).thenReturn(clinic);
        when(userDao.userByEmail(owner.getEmail())).thenReturn(owner);

        CustomException error = assertThrows(CustomException.class,
                () -> service.requireMessagingAccess("private", owner.getEmail()));

        assertEquals(HttpStatus.FORBIDDEN, error.getHttpStatus());
    }

    @Test
    void existingStaffIsDeniedUntilOwnerGrantsMessagingAccess() {
        User owner = user(1L, "owner@example.com");
        User staff = user(2L, "staff@example.com");
        Clinic clinic = clinic(10L, "org", PracticeModel.ORGANIZATION, owner);
        ClinicStaff membership = ClinicStaff.builder().clinic(clinic).user(staff).build();
        membership.setIsActive(true);
        when(clinicDao.findByUuid("org")).thenReturn(clinic);
        when(userDao.userByEmail(staff.getEmail())).thenReturn(staff);
        when(clinicStaffDao.isActiveMember(10L, 2L)).thenReturn(true);
        when(clinicStaffDao.findLatestByClinicAndUser(10L, 2L)).thenReturn(Optional.of(membership));
        when(clinicDoctorRepository.existsByClinic_IdAndDoctor_User_IdAndIsActiveTrue(10L, 2L))
                .thenReturn(false);
        when(clinicDoctorRepository.findFirstByClinic_IdAndDoctor_User_IdAndIsActiveTrue(10L, 2L))
                .thenReturn(Optional.empty());

        CustomException error = assertThrows(CustomException.class,
                () -> service.requireMessagingAccess("org", staff.getEmail()));
        assertEquals(HttpStatus.FORBIDDEN, error.getHttpStatus());
        assertThrows(CustomException.class,
                () -> service.requireMessagingBillingAccess("org", staff.getEmail()));

        membership.setCanUseMessaging(true);
        assertDoesNotThrow(() -> service.requireMessagingAccess("org", staff.getEmail()));
        assertDoesNotThrow(() -> service.requireMessagingBillingAccess("org", staff.getEmail()));
    }

    @Test
    void associatedDoctorIsDeniedUntilOwnerGrantsMessagingAccess() {
        User owner = user(1L, "owner@example.com");
        User doctor = user(3L, "doctor@example.com");
        Clinic clinic = clinic(10L, "org", PracticeModel.ORGANIZATION, owner);
        ClinicDoctor affiliation = ClinicDoctor.builder()
                .clinic(clinic)
                .isActive(true)
                .canUseMessaging(false)
                .build();
        when(clinicDao.findByUuid("org")).thenReturn(clinic);
        when(userDao.userByEmail(doctor.getEmail())).thenReturn(doctor);
        when(clinicStaffDao.isActiveMember(10L, 3L)).thenReturn(false);
        when(clinicDoctorRepository.existsByClinic_IdAndDoctor_User_IdAndIsActiveTrue(10L, 3L))
                .thenReturn(true);
        when(clinicDoctorRepository.findFirstByClinic_IdAndDoctor_User_IdAndIsActiveTrue(10L, 3L))
                .thenReturn(Optional.of(affiliation));

        CustomException error = assertThrows(CustomException.class,
                () -> service.requireMessagingAccess("org", doctor.getEmail()));
        assertEquals(HttpStatus.FORBIDDEN, error.getHttpStatus());
        assertThrows(CustomException.class,
                () -> service.requireMessagingBillingAccess("org", doctor.getEmail()));

        affiliation.setCanUseMessaging(true);
        assertDoesNotThrow(() -> service.requireMessagingAccess("org", doctor.getEmail()));
        assertDoesNotThrow(() -> service.requireMessagingBillingAccess("org", doctor.getEmail()));
    }

    private static Clinic clinic(Long id, String uuid, PracticeModel model, User owner) {
        Clinic clinic = Clinic.builder().owner(owner).practiceModel(model).build();
        clinic.setId(id);
        clinic.setUuid(uuid);
        return clinic;
    }

    private static User user(Long id, String email) {
        User user = new User();
        user.setId(id);
        user.setEmail(email);
        return user;
    }
}
