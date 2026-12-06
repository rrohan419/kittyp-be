package com.kittyp.clinic.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.kittyp.clinic.dao.ClinicDao;
import com.kittyp.clinic.dao.ClinicStaffDao;
import com.kittyp.clinic.dto.ClinicDtos.AddVaccineDueRequest;
import com.kittyp.clinic.dto.ClinicDtos.MarkVaccineGivenRequest;
import com.kittyp.clinic.dto.ClinicDtos.UpdateVaccineRequest;
import com.kittyp.clinic.dto.ClinicDtos.VaccineScheduleModel;
import com.kittyp.common.exception.CustomException;
import com.kittyp.clinic.entity.Clinic;
import com.kittyp.clinic.entity.ClinicPetOwner;
import com.kittyp.clinic.enums.ClinicStatus;
import com.kittyp.clinic.repository.ClinicDoctorRepository;
import com.kittyp.clinic.repository.ClinicPetEnrollmentRepository;
import com.kittyp.clinic.entity.ClinicPetEnrollment;
import com.kittyp.notification.enums.MessageChannel;
import com.kittyp.notification.enums.MessageTenantType;
import com.kittyp.notification.service.AutomationMessageBridge;
import com.kittyp.clinic.enums.PracticeModel;
import com.kittyp.doctor.dao.DoctorProfileDao;
import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.user.dao.UserDao;
import com.kittyp.user.entity.Pet;
import com.kittyp.user.entity.Role;
import com.kittyp.user.entity.User;
import com.kittyp.user.entity.UserRole;
import com.kittyp.user.enums.ERole;
import com.kittyp.user.repository.PetsRepository;
import com.kittyp.vaccine.dao.PetVaccineScheduleDao;
import com.kittyp.vaccine.entity.PetVaccineSchedule;
import com.kittyp.vaccine.entity.VaccineMaster;
import com.kittyp.vaccine.repository.VaccineMasterRepository;

@ExtendWith(MockitoExtension.class)
class ClinicServiceImplVaccinesTest {

    private static final String CLINIC_UUID = "clinic-1";
    private static final String PET_UUID = "9AP1AU";
    private static final String EMAIL = "clinic@example.com";

    @Mock
    private ClinicDao clinicDao;
    @Mock
    private ClinicStaffDao clinicStaffDao;
    @Mock
    private ClinicDoctorRepository clinicDoctorRepository;
    @Mock
    private UserDao userDao;
    @Mock
    private PetsRepository petsRepository;
    @Mock
    private ClinicPetEnrollmentRepository clinicPetEnrollmentRepository;
    @Mock
    private PetVaccineScheduleDao petVaccineScheduleDao;
    @Mock
    private VaccineMasterRepository vaccineMasterRepository;
    @Mock
    private AutomationMessageBridge automationMessageBridge;
    @Mock
    private DoctorProfileDao doctorProfileDao;

    @InjectMocks
    private ClinicServiceImpl clinicService;

    @Test
    void addVaccineDue_createsScheduleRow() {
        User admin = user(1L, EMAIL);
        Clinic clinic = clinic(admin);
        Pet pet = pet(clinic);
        VaccineMaster master = VaccineMaster.builder().name("Rabies").species("DOG").build();
        master.setId(3L);
        stubAccess(admin, clinic, pet);
        when(vaccineMasterRepository.findById(3L)).thenReturn(Optional.of(master));
        when(petVaccineScheduleDao.save(any(PetVaccineSchedule.class))).thenAnswer(inv -> {
            PetVaccineSchedule saved = inv.getArgument(0);
            saved.setId(11L);
            return saved;
        });

        VaccineScheduleModel model = clinicService.addVaccineDue(CLINIC_UUID, PET_UUID,
                new AddVaccineDueRequest(3L, LocalDate.of(2026, 9, 15)), EMAIL);

        assertEquals(11L, model.id());
        assertEquals("Rabies", model.vaccineName());
        assertEquals(LocalDate.of(2026, 9, 15), model.dueDate());
        assertEquals(false, model.completed());
        assertEquals(CLINIC_UUID, model.clinicUuid());
        assertEquals("Branch", model.clinicName());
    }

    @Test
    void addVaccineDue_skipsPastStagesAndKeepsTodaysCatchUpStage() {
        User admin = user(1L, EMAIL);
        Clinic clinic = clinic(admin);
        Pet pet = pet(clinic);
        ClinicPetEnrollment enrollment = ClinicPetEnrollment.builder()
                .clinic(clinic).pet(pet).clinicOwner(pet.getClinicOwner()).build();
        enrollment.setIsActive(true);
        VaccineMaster master = VaccineMaster.builder().name("Rabies").species("DOG").build();
        master.setId(3L);
        stubAccess(admin, clinic, pet);
        when(vaccineMasterRepository.findById(3L)).thenReturn(Optional.of(master));
        when(petVaccineScheduleDao.save(any(PetVaccineSchedule.class))).thenAnswer(inv -> {
            PetVaccineSchedule saved = inv.getArgument(0);
            saved.setId(12L);
            return saved;
        });
        when(clinicPetEnrollmentRepository.findByClinic_IdAndPet_IdAndIsActiveTrue(clinic.getId(), pet.getId()))
                .thenReturn(Optional.of(enrollment));

        clinicService.addVaccineDue(CLINIC_UUID, PET_UUID,
                new AddVaccineDueRequest(3L, LocalDate.now().plusDays(1)), EMAIL);

        verify(automationMessageBridge, never()).schedule(
                any(), any(), any(), any(), any(), eq("SEVEN_DAY"), any(), any(),
                any(), any(), any(), any(), any());
        verify(automationMessageBridge, times(2)).schedule(
                eq(MessageTenantType.CLINIC), eq(clinic.getId()), eq("VACCINE_REMINDER"),
                eq("PET_VACCINE_SCHEDULE"), eq("VACCINE_SCHEDULE_12"), eq("ONE_DAY"),
                eq("Pat"), eq(pet.getName()), any(MessageChannel.class), any(),
                eq("Pet vaccination reminder"), any(), eq(LocalDate.now().atStartOfDay()));
    }

    @Test
    void addVaccineDueSchedulesImmediateReminderWhenDueToday() {
        User admin = user(1L, EMAIL);
        Clinic clinic = clinic(admin);
        Pet pet = pet(clinic);
        pet.getClinicOwner().setWhatsappNumber("919876543210");
        ClinicPetEnrollment enrollment = ClinicPetEnrollment.builder()
                .clinic(clinic).pet(pet).clinicOwner(pet.getClinicOwner()).build();
        enrollment.setIsActive(true);
        VaccineMaster master = VaccineMaster.builder().name("Rabies").species("DOG").build();
        master.setId(3L);
        stubAccess(admin, clinic, pet);
        when(vaccineMasterRepository.findById(3L)).thenReturn(Optional.of(master));
        when(petVaccineScheduleDao.save(any(PetVaccineSchedule.class))).thenAnswer(inv -> {
            PetVaccineSchedule saved = inv.getArgument(0);
            saved.setId(14L);
            return saved;
        });
        when(clinicPetEnrollmentRepository.findByClinic_IdAndPet_IdAndIsActiveTrue(clinic.getId(), pet.getId()))
                .thenReturn(Optional.of(enrollment));

        clinicService.addVaccineDue(CLINIC_UUID, PET_UUID,
                new AddVaccineDueRequest(3L, LocalDate.now()), EMAIL);

        verify(automationMessageBridge, times(2)).schedule(
                eq(MessageTenantType.CLINIC), eq(clinic.getId()), eq("VACCINE_REMINDER"),
                eq("PET_VACCINE_SCHEDULE"), eq("VACCINE_SCHEDULE_14"), eq("ONE_DAY"),
                eq("Pat"), eq("Milo"), any(MessageChannel.class), any(),
                eq("Pet vaccination reminder"), any(), eq(LocalDate.now().atStartOfDay()));
        verify(automationMessageBridge).schedule(
                eq(MessageTenantType.CLINIC), eq(clinic.getId()), eq("VACCINE_REMINDER"),
                eq("PET_VACCINE_SCHEDULE"), eq("VACCINE_SCHEDULE_14"), eq("ONE_DAY"),
                eq("Pat"), eq("Milo"), eq(MessageChannel.WHATSAPP), eq("919876543210"),
                eq("Pet vaccination reminder"), any(), eq(LocalDate.now().atStartOfDay()));
    }

    @Test
    void personalPracticeVaccineReminderDoesNotUseMessagingDashboard() {
        User admin = user(1L, EMAIL);
        Clinic clinic = clinic(admin);
        clinic.setPracticeModel(PracticeModel.PERSONAL_PRACTICE);
        Pet pet = pet(clinic);
        ClinicPetEnrollment enrollment = ClinicPetEnrollment.builder()
                .clinic(clinic).pet(pet).clinicOwner(pet.getClinicOwner()).build();
        enrollment.setIsActive(true);
        VaccineMaster master = VaccineMaster.builder().name("Rabies").species("DOG").build();
        master.setId(3L);
        stubAccess(admin, clinic, pet);
        when(vaccineMasterRepository.findById(3L)).thenReturn(Optional.of(master));
        when(petVaccineScheduleDao.save(any(PetVaccineSchedule.class))).thenAnswer(inv -> {
            PetVaccineSchedule saved = inv.getArgument(0);
            saved.setId(13L);
            return saved;
        });
        when(clinicPetEnrollmentRepository.findByClinic_IdAndPet_IdAndIsActiveTrue(clinic.getId(), pet.getId()))
                .thenReturn(Optional.of(enrollment));
        clinicService.addVaccineDue(CLINIC_UUID, PET_UUID,
                new AddVaccineDueRequest(3L, LocalDate.now().plusDays(1)), EMAIL);

        verify(automationMessageBridge, never()).schedule(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any());
    }

    @Test
    void markVaccineGiven_setsCompletedAndCertificate() {
        User admin = user(1L, EMAIL);
        Clinic clinic = clinic(admin);
        Pet pet = pet(clinic);
        VaccineMaster master = VaccineMaster.builder().name("Rabies").species("DOG").build();
        PetVaccineSchedule schedule = PetVaccineSchedule.builder()
                .pet(pet)
                .clinic(clinic)
                .vaccine(master)
                .dueDate(LocalDate.of(2026, 8, 1))
                .completed(false)
                .build();
        schedule.setId(11L);
        stubAccess(admin, clinic, pet);
        when(petVaccineScheduleDao.findById(11L)).thenReturn(Optional.of(schedule));
        when(petVaccineScheduleDao.save(any(PetVaccineSchedule.class))).thenAnswer(inv -> inv.getArgument(0));

        VaccineScheduleModel model = clinicService.markVaccineGiven(CLINIC_UUID, PET_UUID, 11L,
                new MarkVaccineGivenRequest(LocalDate.of(2026, 8, 20), "https://s3.example/rabies.pdf"), EMAIL);

        assertTrue(model.completed());
        assertEquals(LocalDate.of(2026, 8, 20), model.completedDate());
        assertEquals("https://s3.example/rabies.pdf", model.certificateUrl());
        verify(automationMessageBridge).cancelSource(
                MessageTenantType.CLINIC, clinic.getId(), "PET_VACCINE_SCHEDULE", "VACCINE_SCHEDULE_11");
        verify(automationMessageBridge, never()).cancelSource(
                eq(MessageTenantType.DOCTOR), any(), any(), any());
    }

    @Test
    void markVaccineGiven_doesNotTouchMessagingTenantsForPersonalPractice() {
        User admin = user(1L, EMAIL);
        Clinic clinic = clinic(admin);
        clinic.setPracticeModel(PracticeModel.PERSONAL_PRACTICE);
        Pet pet = pet(clinic);
        VaccineMaster master = VaccineMaster.builder().name("Rabies").species("DOG").build();
        PetVaccineSchedule schedule = PetVaccineSchedule.builder()
                .pet(pet)
                .clinic(clinic)
                .vaccine(master)
                .dueDate(LocalDate.of(2026, 8, 1))
                .completed(false)
                .build();
        schedule.setId(11L);
        stubAccess(admin, clinic, pet);
        when(petVaccineScheduleDao.findById(11L)).thenReturn(Optional.of(schedule));
        when(petVaccineScheduleDao.save(any(PetVaccineSchedule.class))).thenAnswer(inv -> inv.getArgument(0));
        clinicService.markVaccineGiven(CLINIC_UUID, PET_UUID, 11L,
                new MarkVaccineGivenRequest(LocalDate.of(2026, 8, 20), null), EMAIL);

        verify(automationMessageBridge, never()).cancelSource(any(), any(), any(), any());
    }

    @Test
    void updateVaccine_changesScheduleAndCompletedStatus() {
        User admin = user(1L, EMAIL);
        Clinic clinic = clinic(admin);
        Pet pet = pet(clinic);
        VaccineMaster oldMaster = VaccineMaster.builder().name("Rabies").species("DOG").build();
        oldMaster.setId(3L);
        VaccineMaster newMaster = VaccineMaster.builder().name("DHPP").species("DOG").build();
        newMaster.setId(4L);
        PetVaccineSchedule schedule = PetVaccineSchedule.builder()
                .pet(pet).clinic(clinic).vaccine(oldMaster).dueDate(LocalDate.of(2026, 1, 1)).completed(false).build();
        schedule.setId(11L);
        schedule.setIsActive(true);
        stubAccess(admin, clinic, pet);
        when(petVaccineScheduleDao.findById(11L)).thenReturn(Optional.of(schedule));
        when(vaccineMasterRepository.findById(4L)).thenReturn(Optional.of(newMaster));
        when(petVaccineScheduleDao.save(any(PetVaccineSchedule.class))).thenAnswer(inv -> inv.getArgument(0));

        VaccineScheduleModel model = clinicService.updateVaccine(
                CLINIC_UUID, PET_UUID, 11L,
                new UpdateVaccineRequest(4L, LocalDate.of(2026, 2, 1), true,
                        LocalDate.of(2026, 2, 2), "https://s3.example/dhpp.pdf", false),
                EMAIL);

        assertEquals(4L, model.vaccineMasterId());
        assertEquals("DHPP", model.vaccineName());
        assertTrue(model.completed());
        assertEquals(LocalDate.of(2026, 2, 2), model.completedDate());
        verify(automationMessageBridge).cancelSource(
                MessageTenantType.CLINIC, clinic.getId(), "PET_VACCINE_SCHEDULE", "VACCINE_SCHEDULE_11");
    }

    @Test
    void updateDueVaccineReschedulesAutomationAfterCancellation() {
        User admin = user(1L, EMAIL);
        Clinic clinic = clinic(admin);
        Pet pet = pet(clinic);
        ClinicPetEnrollment enrollment = ClinicPetEnrollment.builder()
                .clinic(clinic).pet(pet).clinicOwner(pet.getClinicOwner()).build();
        enrollment.setIsActive(true);
        VaccineMaster master = VaccineMaster.builder().name("Rabies").species("DOG").build();
        master.setId(3L);
        PetVaccineSchedule schedule = PetVaccineSchedule.builder()
                .pet(pet).clinic(clinic).vaccine(master).dueDate(LocalDate.now().plusDays(5)).completed(false).build();
        schedule.setId(15L);
        schedule.setIsActive(true);
        stubAccess(admin, clinic, pet);
        when(petVaccineScheduleDao.findById(15L)).thenReturn(Optional.of(schedule));
        when(vaccineMasterRepository.findById(3L)).thenReturn(Optional.of(master));
        when(petVaccineScheduleDao.save(any(PetVaccineSchedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(clinicPetEnrollmentRepository.findByClinic_IdAndPet_IdAndIsActiveTrue(clinic.getId(), pet.getId()))
                .thenReturn(Optional.of(enrollment));

        clinicService.updateVaccine(
                CLINIC_UUID, PET_UUID, 15L,
                new UpdateVaccineRequest(3L, LocalDate.now().plusDays(3), false, null, null, false),
                EMAIL);

        verify(automationMessageBridge).cancelSource(
                MessageTenantType.CLINIC, clinic.getId(), "PET_VACCINE_SCHEDULE", "VACCINE_SCHEDULE_15");
        verify(automationMessageBridge, times(2)).schedule(
                eq(MessageTenantType.CLINIC), eq(clinic.getId()), eq("VACCINE_REMINDER"),
                eq("PET_VACCINE_SCHEDULE"), eq("VACCINE_SCHEDULE_15"), eq("SEVEN_DAY"),
                any(), eq(pet.getName()), any(MessageChannel.class), any(),
                eq("Pet vaccination reminder"), any(), eq(LocalDate.now().atStartOfDay()));
    }

    @Test
    void deleteVaccine_softDeletesAndCancelsReminders() {
        User admin = user(1L, EMAIL);
        Clinic clinic = clinic(admin);
        Pet pet = pet(clinic);
        VaccineMaster master = VaccineMaster.builder().name("Rabies").species("DOG").build();
        PetVaccineSchedule schedule = PetVaccineSchedule.builder()
                .pet(pet).clinic(clinic).vaccine(master).dueDate(LocalDate.now().plusDays(2)).completed(false).build();
        schedule.setId(12L);
        schedule.setIsActive(true);
        stubAccess(admin, clinic, pet);
        when(petVaccineScheduleDao.findById(12L)).thenReturn(Optional.of(schedule));
        when(petVaccineScheduleDao.save(any(PetVaccineSchedule.class))).thenAnswer(inv -> inv.getArgument(0));

        clinicService.deleteVaccine(CLINIC_UUID, PET_UUID, 12L, EMAIL);

        assertEquals(false, schedule.getIsActive());
        verify(automationMessageBridge).cancelSource(
                MessageTenantType.CLINIC, clinic.getId(), "PET_VACCINE_SCHEDULE", "VACCINE_SCHEDULE_12");
    }

    @Test
    void givenVaccineCannotBeEditedOrDeleted() {
        User admin = user(1L, EMAIL);
        Clinic clinic = clinic(admin);
        Pet pet = pet(clinic);
        VaccineMaster master = VaccineMaster.builder().name("Rabies").species("DOG").build();
        PetVaccineSchedule schedule = PetVaccineSchedule.builder()
                .pet(pet).clinic(clinic).vaccine(master).dueDate(LocalDate.now().minusDays(10)).completed(true)
                .completedDate(LocalDate.now().minusDays(1)).build();
        schedule.setId(13L);
        schedule.setIsActive(true);
        stubAccess(admin, clinic, pet);
        when(petVaccineScheduleDao.findById(13L)).thenReturn(Optional.of(schedule));

        UpdateVaccineRequest request = new UpdateVaccineRequest(
                3L, LocalDate.now(), true, LocalDate.now(), null, false);
        CustomException editError = assertThrows(CustomException.class,
                () -> clinicService.updateVaccine(CLINIC_UUID, PET_UUID, 13L, request, EMAIL));
        CustomException deleteError = assertThrows(CustomException.class,
                () -> clinicService.deleteVaccine(CLINIC_UUID, PET_UUID, 13L, EMAIL));

        assertEquals("A vaccine that has been marked given cannot be edited or deleted.", editError.getMessage());
        assertEquals("A vaccine that has been marked given cannot be edited or deleted.", deleteError.getMessage());
        verify(petVaccineScheduleDao, never()).save(any());
        verify(automationMessageBridge, never()).cancelSource(any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void enrolledDoctorOrStaffSchedulesForTheirClinic(boolean doctor) {
        User actor = user(2L, EMAIL);
        Clinic clinic = clinic(user(1L, "owner@example.com"));
        Pet pet = pet(clinic);
        pet.getClinicOwner().setLinkedUser(User.builder().firstName("Pat").email("pat@example.com").build());
        ClinicPetEnrollment enrollment = ClinicPetEnrollment.builder()
                .clinic(clinic).pet(pet).clinicOwner(pet.getClinicOwner()).build();
        VaccineMaster master = VaccineMaster.builder().name("Rabies").build();
        master.setId(3L);
        stubAccess(actor, clinic, pet);
        when(clinicStaffDao.isActiveMember(clinic.getId(), actor.getId())).thenReturn(!doctor);
        when(clinicDoctorRepository.existsByClinic_IdAndDoctor_User_IdAndIsActiveTrue(clinic.getId(), actor.getId()))
                .thenReturn(doctor);
        when(clinicPetEnrollmentRepository.findByClinic_IdAndPet_IdAndIsActiveTrue(clinic.getId(), pet.getId()))
                .thenReturn(Optional.of(enrollment));
        when(vaccineMasterRepository.findById(3L)).thenReturn(Optional.of(master));
        when(petVaccineScheduleDao.save(any(PetVaccineSchedule.class))).thenAnswer(inv -> {
            PetVaccineSchedule saved = inv.getArgument(0);
            assertEquals(clinic, saved.getClinic());
            saved.setId(50L);
            return saved;
        });

        clinicService.addVaccineDue(CLINIC_UUID, PET_UUID,
                new AddVaccineDueRequest(3L, LocalDate.now().plusDays(14)), EMAIL);

        verify(automationMessageBridge, times(4)).schedule(
                eq(MessageTenantType.CLINIC), eq(clinic.getId()), eq("VACCINE_REMINDER"),
                eq("PET_VACCINE_SCHEDULE"), eq("VACCINE_SCHEDULE_50"), any(), eq("Pat"),
                eq("Milo"), any(MessageChannel.class), any(), any(), any(), any());
        verify(automationMessageBridge).schedule(
                eq(MessageTenantType.CLINIC), eq(clinic.getId()), eq("VACCINE_REMINDER"),
                eq("PET_VACCINE_SCHEDULE"), eq("VACCINE_SCHEDULE_50"), eq("ONE_DAY"), eq("Pat"),
                eq("Milo"), eq(MessageChannel.WHATSAPP), eq("9876543210"), any(), any(), any());
        verify(clinicPetEnrollmentRepository, never()).findByPet_IdAndIsActiveTrue(pet.getId());
    }

    @Test
    void anotherClinicCannotChangeOrCancelTheOriginatingClinicsSchedule() {
        User admin = user(1L, EMAIL);
        Clinic currentClinic = clinic(admin);
        Clinic originClinic = Clinic.builder().name("Origin").build();
        originClinic.setId(200L);
        Pet pet = pet(currentClinic);
        PetVaccineSchedule schedule = PetVaccineSchedule.builder().pet(pet).clinic(originClinic)
                .vaccine(VaccineMaster.builder().name("Rabies").build())
                .dueDate(LocalDate.now().plusDays(1)).completed(false).build();
        schedule.setId(21L);
        stubAccess(admin, currentClinic, pet);
        when(petVaccineScheduleDao.findById(21L)).thenReturn(Optional.of(schedule));
        UpdateVaccineRequest request = new UpdateVaccineRequest(3L, LocalDate.now(), false, null, null, false);
        assertThrows(CustomException.class, () -> clinicService.markVaccineGiven(CLINIC_UUID, PET_UUID, 21L, null, EMAIL));
        assertThrows(CustomException.class, () -> clinicService.updateVaccine(CLINIC_UUID, PET_UUID, 21L, request, EMAIL));
        assertThrows(CustomException.class, () -> clinicService.deleteVaccine(CLINIC_UUID, PET_UUID, 21L, EMAIL));
        verify(petVaccineScheduleDao, never()).save(any());
        verify(automationMessageBridge, never()).cancelSource(any(), any(), any(), any());
    }

    @Test
    void unknownOriginScheduleIsReadOnly() {
        User admin = user(1L, EMAIL);
        Clinic clinic = clinic(admin);
        Pet pet = pet(clinic);
        PetVaccineSchedule schedule = PetVaccineSchedule.builder().pet(pet)
                .vaccine(VaccineMaster.builder().name("Rabies").build())
                .dueDate(LocalDate.now().plusDays(1)).completed(false).build();
        schedule.setId(21L);
        stubAccess(admin, clinic, pet);
        when(petVaccineScheduleDao.findById(21L)).thenReturn(Optional.of(schedule));
        UpdateVaccineRequest request = new UpdateVaccineRequest(3L, LocalDate.now(), false, null, null, false);
        assertThrows(CustomException.class, () -> clinicService.markVaccineGiven(CLINIC_UUID, PET_UUID, 21L, null, EMAIL));
        assertThrows(CustomException.class, () -> clinicService.updateVaccine(CLINIC_UUID, PET_UUID, 21L, request, EMAIL));
        assertThrows(CustomException.class, () -> clinicService.deleteVaccine(CLINIC_UUID, PET_UUID, 21L, EMAIL));
        verify(petVaccineScheduleDao, never()).save(any());
        verify(automationMessageBridge, never()).cancelSource(any(), any(), any(), any());
    }

    @Test
    void twoClinicsCanScheduleTheSameVaccineIndependently() {
        User actor = user(1L, EMAIL);
        Clinic first = clinic(actor);
        Clinic second = Clinic.builder().uuid("clinic-2").name("Second").status(ClinicStatus.VERIFIED)
                .owner(actor).build();
        second.setId(200L);
        Pet pet = pet(first);
        ClinicPetOwner secondOwner = ClinicPetOwner.builder().clinic(second).firstName("Sam")
                .email("sam@example.com").phone("1234567890").build();
        ClinicPetEnrollment firstEnrollment = ClinicPetEnrollment.builder()
                .clinic(first).pet(pet).clinicOwner(pet.getClinicOwner()).build();
        ClinicPetEnrollment secondEnrollment = ClinicPetEnrollment.builder()
                .clinic(second).pet(pet).clinicOwner(secondOwner).build();
        VaccineMaster master = VaccineMaster.builder().name("Rabies").build();
        master.setId(3L);
        stubAccess(actor, first, pet);
        when(clinicDao.findByUuid("clinic-2")).thenReturn(second);
        when(clinicPetEnrollmentRepository.findByClinic_IdAndPet_UuidAndIsActiveTrue(200L, PET_UUID))
                .thenReturn(Optional.of(secondEnrollment));
        when(clinicPetEnrollmentRepository.findByClinic_IdAndPet_IdAndIsActiveTrue(100L, pet.getId()))
                .thenReturn(Optional.of(firstEnrollment));
        when(clinicPetEnrollmentRepository.findByClinic_IdAndPet_IdAndIsActiveTrue(200L, pet.getId()))
                .thenReturn(Optional.of(secondEnrollment));
        when(vaccineMasterRepository.findById(3L)).thenReturn(Optional.of(master));
        when(petVaccineScheduleDao.save(any(PetVaccineSchedule.class))).thenAnswer(inv -> {
            PetVaccineSchedule saved = inv.getArgument(0);
            saved.setId(saved.getClinic().getId().equals(100L) ? 50L : 51L);
            return saved;
        });
        AddVaccineDueRequest request = new AddVaccineDueRequest(3L, LocalDate.now().plusDays(14));

        assertEquals(50L, clinicService.addVaccineDue(CLINIC_UUID, PET_UUID, request, EMAIL).id());
        assertEquals(51L, clinicService.addVaccineDue("clinic-2", PET_UUID, request, EMAIL).id());

        verify(automationMessageBridge, times(4)).schedule(eq(MessageTenantType.CLINIC), eq(100L),
                eq("VACCINE_REMINDER"), eq("PET_VACCINE_SCHEDULE"), eq("VACCINE_SCHEDULE_50"),
                any(), eq("Pat"), eq("Milo"), any(MessageChannel.class), any(), any(), any(), any());
        verify(automationMessageBridge, times(4)).schedule(eq(MessageTenantType.CLINIC), eq(200L),
                eq("VACCINE_REMINDER"), eq("PET_VACCINE_SCHEDULE"), eq("VACCINE_SCHEDULE_51"),
                any(), eq("Sam"), eq("Milo"), any(MessageChannel.class), any(), any(), any(), any());
    }

    private void stubAccess(User admin, Clinic clinic, Pet pet) {
        when(userDao.userByEmail(EMAIL)).thenReturn(admin);
        when(clinicDao.findByUuid(CLINIC_UUID)).thenReturn(clinic);
        when(clinicStaffDao.isActiveMember(clinic.getId(), admin.getId())).thenReturn(false);
        when(clinicDoctorRepository.existsByClinic_IdAndDoctor_User_IdAndIsActiveTrue(clinic.getId(), admin.getId()))
                .thenReturn(false);
        ClinicPetEnrollment enrollment = ClinicPetEnrollment.builder()
                .clinic(clinic).pet(pet).clinicOwner(pet.getClinicOwner()).build();
        enrollment.setIsActive(true);
        when(clinicPetEnrollmentRepository
                .findByClinic_IdAndPet_UuidAndIsActiveTrue(clinic.getId(), PET_UUID))
                .thenReturn(Optional.of(enrollment));
    }

    private static Clinic clinic(User owner) {
        Clinic clinic = Clinic.builder().uuid(CLINIC_UUID).name("Branch").status(ClinicStatus.VERIFIED).owner(owner)
                .build();
        clinic.setId(100L);
        return clinic;
    }

    private static Pet pet(Clinic clinic) {
        ClinicPetOwner owner = ClinicPetOwner.builder().uuid("owner-1").clinic(clinic).firstName("Pat").lastName("Owner")
                .email("pat@example.com").phone("9876543210").build();
        Pet pet = Pet.builder().uuid(PET_UUID).clinic(clinic).clinicOwner(owner).name("Milo").type("DOG").build();
        pet.setId(5L);
        return pet;
    }

    private static User user(Long id, String email) {
        User user = User.builder().email(email).password("x").uuid("u-" + id).firstName("First").lastName("Last").build();
        user.setId(id);
        Set<UserRole> userRoles = new HashSet<>();
        Role role = new Role();
        role.setName(ERole.ROLE_CLINIC_ADMIN);
        userRoles.add(new UserRole(user, role));
        user.setUserRoles(userRoles);
        return user;
    }
}
