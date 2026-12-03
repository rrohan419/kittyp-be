package com.kittyp.visit.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import com.kittyp.booking.enums.BookingMode;
import com.kittyp.clinic.dao.ClinicDao;
import com.kittyp.clinic.dao.ClinicStaffDao;
import com.kittyp.clinic.entity.Clinic;
import com.kittyp.clinic.entity.ClinicDoctor;
import com.kittyp.clinic.entity.ClinicPetEnrollment;
import com.kittyp.clinic.entity.ClinicPetOwner;
import com.kittyp.clinic.enums.ClinicStatus;
import com.kittyp.clinic.repository.ClinicDoctorRepository;
import com.kittyp.clinic.repository.ClinicPetEnrollmentRepository;
import com.kittyp.clinic.service.ClinicOwnerUserLinkService;
import com.kittyp.common.exception.CustomException;
import com.kittyp.doctor.dao.DoctorProfileDao;
import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.doctor.enums.DoctorStatus;
import com.kittyp.doctor.repository.DoctorReviewRepository;
import com.kittyp.user.dao.UserDao;
import com.kittyp.user.entity.Pet;
import com.kittyp.user.entity.PetWeightLog;
import com.kittyp.user.entity.User;
import com.kittyp.user.repository.PetsRepository;
import com.kittyp.visit.dao.VisitDao;
import com.kittyp.visit.dto.VisitDtos.PrescriptionFirstRequest;
import com.kittyp.visit.dto.VisitDtos.WalkInOwnerRequest;
import com.kittyp.visit.dto.VisitDtos.WalkInPetRequest;
import com.kittyp.visit.dto.VisitDtos.VisitChartRequest;
import com.kittyp.visit.dto.VisitDtos.VisitModel;
import com.kittyp.visit.entity.Visit;
import com.kittyp.visit.enums.VisitSource;
import com.kittyp.visit.enums.VisitStatus;
import com.kittyp.visit.enums.VisitUrgency;

@ExtendWith(MockitoExtension.class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
class VisitServiceImplPrescriptionFirstTest {

    @Mock
    private VisitDao visitDao;
    @Mock
    private ClinicDao clinicDao;
    @Mock
    private ClinicStaffDao clinicStaffDao;
    @Mock
    private ClinicDoctorRepository clinicDoctorRepository;
    @Mock
    private ClinicPetEnrollmentRepository clinicPetEnrollmentRepository;
    @Mock
    private PetsRepository petsRepository;
    @Mock
    private DoctorProfileDao doctorProfileDao;
    @Mock
    private UserDao userDao;
    @Mock
    private ClinicOwnerUserLinkService clinicOwnerUserLinkService;
    @Mock
    private ParentBookingEnrollmentService parentBookingEnrollmentService;
    @Mock
    private DoctorReviewRepository doctorReviewRepository;
    @Mock
    private com.kittyp.clinic.repository.ClinicPetOwnerRepository clinicPetOwnerRepository;
    @Mock
    private com.kittyp.clinic.service.ClinicPetParentSignupInviteService clinicPetParentSignupInviteService;
    @Mock
    private com.kittyp.email.service.ZeptoMailService zeptoMailService;
    @Mock
    private com.kittyp.notification.repository.NotificationLogRepository notificationLogRepository;
    @Spy
    private com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
    @Mock
    private com.kittyp.user.repository.PetWeightLogRepository petWeightLogRepository;

    @Mock
    private VisitPrescriptionPhotoService prescriptionPhotoService;

    @InjectMocks
    private VisitServiceImpl visitService;

    private final AtomicReference<Visit> saved = new AtomicReference<>();
    private Clinic clinic;
    private Pet pet;
    private VisitChartRequest chart;

    @BeforeEach
    void setUp() {
        User user = User.builder().email("doc@example.com").password("x").uuid("u-doc")
                .firstName("Ajit").lastName("Attarde").build();
        user.setId(8L);
        DoctorProfile profile = DoctorProfile.builder().user(user).status(DoctorStatus.VERIFIED).build();
        profile.setId(3L);
        profile.setUuid("doc-3");

        clinic = Clinic.builder().uuid("clinic-1").name("Clinic one").status(ClinicStatus.VERIFIED).build();
        clinic.setId(10L);
        pet = Pet.builder().uuid("pet-1").name("Hulk").type("Cat").build();
        pet.setIsActive(true);
        chart = new VisitChartRequest("exam", "assessment", "medicine plan", null,
                java.util.Map.of("weightKg", 4.5), null);

        ClinicPetOwner owner = ClinicPetOwner.builder().clinic(clinic).firstName("Owner")
                .email("owner@example.com").phone("9999999999").build();
        ClinicPetEnrollment enrollment = ClinicPetEnrollment.builder()
                .clinic(clinic).pet(pet).clinicOwner(owner).build();

        when(clinicDao.findByUuid("clinic-1")).thenReturn(clinic);
        when(userDao.userByEmail("doc@example.com")).thenReturn(user);
        when(clinicDoctorRepository.existsByClinic_IdAndDoctor_User_IdAndIsActiveTrue(10L, 8L)).thenReturn(true);
        when(doctorProfileDao.findByUserId(8L)).thenReturn(profile);
        when(clinicDoctorRepository.findByClinic_IdAndDoctor_Uuid(10L, "doc-3"))
                .thenReturn(Optional.of(ClinicDoctor.builder().clinic(clinic).doctor(profile).build()));
        when(petsRepository.findByUuidIgnoreCase("pet-1")).thenReturn(Optional.of(pet));
        when(clinicPetEnrollmentRepository.existsByClinic_IdAndPet_UuidAndIsActiveTrue(10L, "pet-1"))
                .thenReturn(true);
        when(clinicPetEnrollmentRepository.findByClinic_IdAndPet_UuidAndIsActiveTrue(10L, "pet-1"))
                .thenReturn(Optional.of(enrollment));
        when(clinicOwnerUserLinkService.linkOwnerIfUserExists(owner)).thenReturn(owner);
        when(visitDao.save(any(Visit.class))).thenAnswer(inv -> {
            Visit v = inv.getArgument(0);
            saved.set(v);
            return v;
        });
        when(visitDao.findByUuid(anyString())).thenAnswer(inv -> Optional.ofNullable(saved.get()));
        when(doctorReviewRepository.findByVisit_Uuid(anyString())).thenReturn(Optional.empty());
    }

    private PrescriptionFirstRequest request(boolean confirm) {
        return new PrescriptionFirstRequest("clinic-1", "pet-1", null, null, "checkup",
                VisitUrgency.ROUTINE, confirm, chart);
    }

    @Test
    void createsWalkInVisitAndSavesChart() {
        when(visitDao.findByPetAndClinic("pet-1", 10L)).thenReturn(List.of());

        VisitModel model = visitService.createPrescriptionFirst(request(false), "doc@example.com");

        assertEquals(VisitSource.WALK_IN, model.source());
        assertEquals(VisitStatus.IN_PROGRESS, model.status());
        assertEquals("medicine plan", model.chart().plan());
        assertEquals("pet-1", model.petUuid());
        assertEquals("4.5", pet.getWeight());
        verify(petWeightLogRepository).save(any(com.kittyp.user.entity.PetWeightLog.class));
    }

    @Test
    void allowsPhotoOnlyPrescriptionWhenPhotoUploadWillFollow() {
        when(visitDao.findByPetAndClinic("pet-1", 10L)).thenReturn(List.of());
        VisitChartRequest photoOnlyChart = new VisitChartRequest(
                "exam", "assessment", null, null, java.util.Map.of("weightKg", 4.5), null);
        PrescriptionFirstRequest photoRequest = new PrescriptionFirstRequest(
                "clinic-1", "pet-1", null, null, "checkup", VisitUrgency.ROUTINE,
                false, true, photoOnlyChart);

        VisitModel model = visitService.createPrescriptionFirst(photoRequest, "doc@example.com");

        assertEquals(VisitStatus.IN_PROGRESS, model.status());
        assertEquals(null, model.chart().plan());
    }

    @Test
    void recordsTheSameWeightForAnotherVisitAndUpdatesTheProfile() {
        when(visitDao.findByPetAndClinic("pet-1", 10L)).thenReturn(List.of());
        PetWeightLog previous = PetWeightLog.builder().pet(pet).weight(4.5)
                .recordedAt(LocalDateTime.now().minusDays(1)).build();
        when(petWeightLogRepository.findFirstByPet_UuidOrderByRecordedAtDesc("pet-1"))
                .thenReturn(Optional.of(previous));

        VisitModel model = visitService.createPrescriptionFirst(request(false), "doc@example.com");

        ArgumentCaptor<PetWeightLog> captor = ArgumentCaptor.forClass(PetWeightLog.class);
        verify(petWeightLogRepository).save(captor.capture());
        assertEquals(model.uuid(), captor.getValue().getVisitUuid());
        assertEquals(4.5, captor.getValue().getWeight());
        assertEquals("4.5", pet.getWeight());
    }

    @Test
    void scheduledAppointmentChartUpdatesProfileAndWeightHistory() {
        DoctorProfile doctor = doctorProfileDao.findByUserId(8L);
        Visit visit = Visit.builder().uuid("scheduled-visit").clinic(clinic).pet(pet).doctor(doctor)
                .source(VisitSource.SCHEDULED).channel(BookingMode.IN_PERSON)
                .status(VisitStatus.IN_PROGRESS).urgency(VisitUrgency.ROUTINE).build();
        saved.set(visit);

        visitService.saveChart("scheduled-visit", chart, "doc@example.com");

        ArgumentCaptor<PetWeightLog> captor = ArgumentCaptor.forClass(PetWeightLog.class);
        verify(petWeightLogRepository).save(captor.capture());
        assertEquals("scheduled-visit", captor.getValue().getVisitUuid());
        assertEquals(4.5, captor.getValue().getWeight());
        assertEquals("4.5", pet.getWeight());
    }

    @Test
    void editingTheSameVisitUpdatesItsExistingWeightEntry() {
        when(visitDao.findByPetAndClinic("pet-1", 10L)).thenReturn(List.of());
        VisitModel model = visitService.createPrescriptionFirst(request(false), "doc@example.com");
        ArgumentCaptor<PetWeightLog> captor = ArgumentCaptor.forClass(PetWeightLog.class);
        verify(petWeightLogRepository).save(captor.capture());
        PetWeightLog existing = captor.getValue();
        when(petWeightLogRepository.findByVisitUuid(model.uuid())).thenReturn(Optional.of(existing));
        when(petWeightLogRepository.findFirstByPet_UuidOrderByRecordedAtDesc("pet-1"))
                .thenReturn(Optional.of(existing));

        visitService.saveChart(model.uuid(),
                new VisitChartRequest(null, null, null, null, java.util.Map.of("weightKg", 5.2), null),
                "doc@example.com");

        verify(petWeightLogRepository, times(2)).save(captor.capture());
        assertSame(existing, captor.getValue());
        assertEquals(5.2, existing.getWeight());
        assertEquals("5.2", pet.getWeight());
    }

    @Test
    void correctingAnOlderVisitDoesNotReplaceANewerProfileWeight() {
        when(visitDao.findByPetAndClinic("pet-1", 10L)).thenReturn(List.of());
        VisitModel model = visitService.createPrescriptionFirst(request(false), "doc@example.com");
        PetWeightLog existing = PetWeightLog.builder().pet(pet).visitUuid(model.uuid()).weight(4.5)
                .recordedAt(LocalDateTime.now().minusHours(1)).build();
        PetWeightLog newer = PetWeightLog.builder().pet(pet).weight(6.0)
                .recordedAt(LocalDateTime.now()).build();
        pet.setWeight("6.0");
        when(petWeightLogRepository.findByVisitUuid(model.uuid())).thenReturn(Optional.of(existing));
        when(petWeightLogRepository.findFirstByPet_UuidOrderByRecordedAtDesc("pet-1"))
                .thenReturn(Optional.of(newer));

        visitService.saveChart(model.uuid(),
                new VisitChartRequest(null, null, null, null, java.util.Map.of("weightKg", 5.2), null),
                "doc@example.com");

        assertEquals(5.2, existing.getWeight());
        assertEquals("6.0", pet.getWeight());
    }

    @Test
    void invalidWeightIsRejectedWithoutSavingAWeightOrUpdatingThePet() {
        when(visitDao.findByPetAndClinic("pet-1", 10L)).thenReturn(List.of());
        chart = new VisitChartRequest("exam", "assessment", "medicine plan", null,
                java.util.Map.of("weightKg", -1), null);

        CustomException error = assertThrows(CustomException.class,
                () -> visitService.createPrescriptionFirst(request(false), "doc@example.com"));

        assertEquals(HttpStatus.BAD_REQUEST, error.getHttpStatus());
        assertNull(pet.getWeight());
        verify(petWeightLogRepository, never()).save(any(PetWeightLog.class));
    }

    @Test
    void temperatureVitalsRoundTripWithEitherUnitOrNoUnit() {
        Visit visit = chartVisit(VisitStatus.IN_PROGRESS);
        for (Map<String, Object> vitals : List.of(
                Map.<String, Object>of("temperatureC", 38.5, "temperatureUnit", "C", "other", "kept"),
                Map.<String, Object>of("temperatureC", 38.5, "temperatureUnit", "F"),
                Map.<String, Object>of("temperatureC", 38.5),
                Map.<String, Object>of("temperatureUnit", "F"))) {
            VisitModel model = visitService.saveChart(visit.getUuid(), chartWithVitals(vitals), "doc@example.com");
            assertEquals(vitals, model.chart().vitals());
        }
    }

    @Test
    void legacyVitalsRemainReadableWhenChartHasNoVitalsUpdate() {
        Visit visit = chartVisit(VisitStatus.IN_PROGRESS);
        visit.setVitalsJson("{\"temperatureC\":38.5,\"other\":\"kept\"}");

        VisitModel model = visitService.saveChart(visit.getUuid(), chartWithVitals(null), "doc@example.com");

        assertEquals(Map.of("temperatureC", 38.5, "other", "kept"), model.chart().vitals());
    }

    @Test
    void legacyNullTemperatureCanBeReadAndResubmitted() {
        Visit visit = chartVisit(VisitStatus.IN_PROGRESS);
        visit.setVitalsJson("{\"temperatureC\":null,\"other\":\"kept\"}");
        Map<String, Object> legacyVitals = new HashMap<>();
        legacyVitals.put("temperatureC", null);
        legacyVitals.put("other", "kept");

        VisitModel read = visitService.saveChart(visit.getUuid(), chartWithVitals(null), "doc@example.com");
        assertEquals(legacyVitals, read.chart().vitals());

        VisitModel saved = visitService.saveChart(visit.getUuid(), chartWithVitals(read.chart().vitals()),
                "doc@example.com");
        assertEquals(legacyVitals, saved.chart().vitals());
    }

    @Test
    void invalidExplicitTemperatureAndUnitAreRejectedBeforeMutatingChart() {
        Visit visit = chartVisit(VisitStatus.WAITLIST);
        Map<String, Object> nullUnit = new HashMap<>();
        nullUnit.put("temperatureUnit", null);
        List<Map<String, Object>> invalidVitals = List.of(
                Map.of("temperatureC", "38.5"),
                Map.of("temperatureC", true),
                Map.of("temperatureC", Double.NaN),
                Map.of("temperatureC", Double.POSITIVE_INFINITY),
                Map.of("temperatureC", Double.NEGATIVE_INFINITY),
                nullUnit,
                Map.of("temperatureUnit", ""),
                Map.of("temperatureUnit", "c"),
                Map.of("temperatureUnit", "K"),
                Map.of("temperatureUnit", 1));

        for (Map<String, Object> vitals : invalidVitals) {
            CustomException error = assertThrows(CustomException.class,
                    () -> visitService.saveChart(visit.getUuid(), chartWithVitals(vitals), "doc@example.com"));
            assertEquals(HttpStatus.BAD_REQUEST, error.getHttpStatus());
            assertEquals(VisitStatus.WAITLIST, visit.getStatus());
            assertNull(visit.getPlan());
            assertNull(visit.getVitalsJson());
        }
        verify(visitDao, never()).save(any(Visit.class));
        verify(petWeightLogRepository, never()).save(any(PetWeightLog.class));
    }

    @Test
    void prescriptionFirstRejectsInvalidTemperatureBeforeCreatingVisit() {
        chart = chartWithVitals(Map.of("temperatureC", 38.5, "temperatureUnit", "K"));

        CustomException error = assertThrows(CustomException.class,
                () -> visitService.createPrescriptionFirst(request(false), "doc@example.com"));

        assertEquals(HttpStatus.BAD_REQUEST, error.getHttpStatus());
        verify(visitDao, never()).save(any(Visit.class));
    }

    private Visit chartVisit(VisitStatus status) {
        Visit visit = Visit.builder().uuid("chart-visit").clinic(clinic).pet(pet)
                .doctor(doctorProfileDao.findByUserId(8L))
                .source(VisitSource.SCHEDULED).channel(BookingMode.IN_PERSON)
                .status(status).urgency(VisitUrgency.ROUTINE).build();
        saved.set(visit);
        return visit;
    }

    private VisitChartRequest chartWithVitals(Map<String, Object> vitals) {
        return new VisitChartRequest("exam", "assessment", "medicine plan", null, vitals, null);
    }

    @Test
    void openVisitToday_conflict_nothingCreatedOrAttached() {
        Visit candidate = Visit.builder().uuid("visit-old").clinic(clinic).pet(pet)
                .source(VisitSource.WALK_IN).channel(BookingMode.IN_PERSON)
                .status(VisitStatus.IN_PROGRESS).urgency(VisitUrgency.ROUTINE).build();
        candidate.setIsActive(true);
        candidate.setCreatedAt(LocalDateTime.now());
        when(visitDao.findByPetAndClinic("pet-1", 10L)).thenReturn(List.of(candidate));

        CustomException ex = assertThrows(CustomException.class,
                () -> visitService.createPrescriptionFirst(request(false), "doc@example.com"));

        assertEquals(HttpStatus.CONFLICT, ex.getHttpStatus());
        assertNull(candidate.getPlan());
        verify(visitDao, never()).save(any(Visit.class));
    }

    @Test
    void openVisitToday_confirm_createsDistinctVisit() {
        Visit candidate = Visit.builder().uuid("visit-old").clinic(clinic).pet(pet)
                .source(VisitSource.WALK_IN).channel(BookingMode.IN_PERSON)
                .status(VisitStatus.IN_PROGRESS).urgency(VisitUrgency.ROUTINE).build();
        candidate.setIsActive(true);
        candidate.setCreatedAt(LocalDateTime.now());
        when(visitDao.findByPetAndClinic("pet-1", 10L)).thenReturn(List.of(candidate));

        VisitModel model = visitService.createPrescriptionFirst(request(true), "doc@example.com");

        assertNotEquals("visit-old", model.uuid());
        assertNull(candidate.getPlan());
    }

    @Test
    void createsNewPetWithoutOwnerPhone() {
        AtomicReference<ClinicPetOwner> newOwner = new AtomicReference<>();
        AtomicReference<Pet> newPet = new AtomicReference<>();
        when(clinicPetOwnerRepository.findByClinic_IdAndEmailIgnoreCaseAndIsActiveTrue(10L, "new@example.com"))
                .thenReturn(Optional.empty());
        when(clinicPetOwnerRepository.save(any(ClinicPetOwner.class))).thenAnswer(inv -> {
            ClinicPetOwner owner = inv.getArgument(0);
            newOwner.set(owner);
            return owner;
        });
        when(clinicOwnerUserLinkService.linkOwnerIfUserExists(any(ClinicPetOwner.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(petsRepository.save(any(Pet.class))).thenAnswer(inv -> {
            Pet savedPet = inv.getArgument(0);
            savedPet.setUuid("pet-new");
            newPet.set(savedPet);
            return savedPet;
        });
        when(clinicPetEnrollmentRepository.findByClinic_IdAndPet_UuidAndIsActiveTrue(10L, "pet-new"))
                .thenAnswer(inv -> Optional.of(ClinicPetEnrollment.builder()
                        .clinic(clinic)
                        .pet(newPet.get())
                        .clinicOwner(newOwner.get())
                        .build()));
        when(visitDao.findByPetAndClinic("pet-new", 10L)).thenReturn(List.of());

        PrescriptionFirstRequest request = new PrescriptionFirstRequest(
                "clinic-1",
                null,
                new WalkInOwnerRequest("New", null, "new@example.com", null, null),
                new WalkInPetRequest("Milo", "CAT", null, null, null, null),
                "checkup",
                VisitUrgency.ROUTINE,
                false,
                chart);

        VisitModel model = visitService.createPrescriptionFirst(request, "doc@example.com");

        assertEquals("pet-new", model.petUuid());
        assertNull(newOwner.get().getPhone());
    }
}
