package com.kittyp.user.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.kittyp.ai.dao.NutritionPlanDao;
import com.kittyp.clinic.entity.Clinic;
import com.kittyp.common.dto.ApiResponse;
import com.kittyp.common.exception.CustomException;
import com.kittyp.common.service.S3StorageService;
import com.kittyp.nutrition.dao.PetFeedingLogDao;
import com.kittyp.user.dao.PetDao;
import com.kittyp.user.dao.UserDao;
import com.kittyp.user.entity.Pet;
import com.kittyp.user.entity.User;
import com.kittyp.user.models.ParentVaccinationPageModel;
import com.kittyp.user.repository.PetWeightLogRepository;
import com.kittyp.vaccine.dao.PetVaccineScheduleDao;
import com.kittyp.vaccine.entity.PetVaccineSchedule;
import com.kittyp.vaccine.entity.VaccineMaster;

@ExtendWith(MockitoExtension.class)
class PetDashboardVaccinationsTest {
    @Mock UserDao users;
    @Mock PetDao pets;
    @Mock PetWeightLogRepository weights;
    @Mock PetVaccineScheduleDao schedules;
    @Mock NutritionPlanDao nutrition;
    @Mock PetFeedingLogDao feeding;
    @Mock S3StorageService storage;

    PetDashboardController controller;
    User parent;
    Pet pet;

    @BeforeEach
    void setUp() {
        controller = new PetDashboardController(new ApiResponse<>(), users, pets, weights, schedules,
                nutrition, feeding, storage);
        parent = User.builder().uuid("parent").build();
        pet = Pet.builder().uuid("pet-1").build();
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("parent@example.test", "unused"));
        lenient().when(users.userByEmail("parent@example.test")).thenReturn(parent);
        lenient().when(users.userByPetUuid("pet-1")).thenReturn(parent);
        lenient().when(pets.petByUuid("pet-1")).thenReturn(pet);
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    private PetVaccineSchedule schedule(long id, Clinic clinic, boolean completed, LocalDate due) {
        VaccineMaster vaccine = VaccineMaster.builder().name("Rabies").build();
        vaccine.setId(7L);
        PetVaccineSchedule result = PetVaccineSchedule.builder().pet(pet).clinic(clinic).vaccine(vaccine)
                .dueDate(due).completed(completed).completedDate(completed ? LocalDate.of(2026, 1, 1) : null)
                .build();
        result.setId(id);
        return result;
    }

    @Test
    void listsFutureOverdueCompletedAndUnknownClinicSeparately() {
        Clinic a = Clinic.builder().uuid("clinic-a").name("Clinic A").build();
        Clinic b = Clinic.builder().uuid("clinic-b").name("Clinic B").build();
        PetVaccineSchedule future = schedule(1L, a, false, LocalDate.now().plusDays(10));
        PetVaccineSchedule overdue = schedule(2L, b, false, LocalDate.now().minusDays(1));
        PetVaccineSchedule completed = schedule(3L, null, true, LocalDate.now().minusDays(5));
        completed.setCertificateUrl("https://example.test/record");
        when(schedules.findByPetUuid("pet-1")).thenReturn(List.of(future, overdue, completed));

        var result = controller.vaccinations("pet-1").getBody().getData();
        assertEquals(3, result.size());
        assertEquals("Clinic A", result.get(0).clinicName());
        assertEquals("clinic-b", result.get(1).clinicUuid());
        assertTrue(result.get(2).completed());
        assertNull(result.get(2).clinicUuid());
        assertTrue(result.get(2).hasCertificate());
    }

    @Test
    void otherParentCannotListOrAccessCertificate() {
        when(users.userByEmail("parent@example.test")).thenReturn(User.builder().uuid("other").build());
        assertThrows(CustomException.class, () -> controller.vaccinations("pet-1"));
        assertThrows(CustomException.class, () -> controller.vaccinationPage("pet-1", false, "all", 1, 10));
        assertThrows(CustomException.class, () -> controller.vaccinationCertificate("pet-1", 1L));
        verifyNoInteractions(schedules, storage);
    }

    @Test
    void pagedRecordsRetainCrossClinicOverlapAndPaginationMetadata() {
        Clinic clinic = Clinic.builder().uuid("clinic-a").name("Clinic A").build();
        PetVaccineSchedule record = schedule(1L, clinic, false, LocalDate.now());
        when(schedules.findParentPage("pet-1", false, "clinic-a", PageRequest.of(1, 1)))
                .thenReturn(new PageImpl<>(List.of(record), PageRequest.of(1, 1), 3));
        when(schedules.findOverlappingVaccineIds("pet-1", List.of(7L))).thenReturn(List.of(7L));
        when(schedules.findParentClinics("pet-1")).thenReturn(
                List.of(new ParentVaccinationPageModel.ClinicOption("clinic-a", "Clinic A")));

        var result = controller.vaccinationPage("pet-1", false, "clinic-a", 2, 1).getBody().getData();
        assertEquals(2, result.page());
        assertEquals(3, result.totalPages());
        assertEquals(3, result.totalRecords());
        assertTrue(result.records().get(0).hasOverlap());
        assertEquals("clinic-a", result.clinics().get(0).uuid());
    }

    @Test
    void rejectsInvalidPageAndSize() {
        assertThrows(CustomException.class, () -> controller.vaccinationPage("pet-1", false, "all", 0, 10));
        assertThrows(CustomException.class, () -> controller.vaccinationPage("pet-1", false, "all", 1, 51));
        verifyNoInteractions(schedules);
    }

    @Test
    void completedCertificateReturnsShortLivedSignedUrl() throws Exception {
        Clinic clinic = Clinic.builder().uuid("clinic-a").build();
        PetVaccineSchedule record = schedule(1L, clinic, true, LocalDate.now());
        record.setCertificateUrl("https://bucket.s3.amazonaws.com/clinical/clinic-a/pet-1/vaccines/2026/01/cert.pdf");
        String key = "clinical/clinic-a/pet-1/vaccines/2026/01/cert.pdf";
        when(schedules.findById(1L)).thenReturn(Optional.of(record));
        when(storage.userObjectKeyFromUrl(record.getCertificateUrl())).thenReturn(key);
        when(storage.presignedUserObjectUrl(eq(key), any())).thenReturn(URI.create("https://signed.test/cert").toURL());

        assertEquals("https://signed.test/cert", controller.vaccinationCertificate("pet-1", 1L).getBody().getData());
        verify(storage).presignedUserObjectUrl(key, java.time.Duration.ofMinutes(10));
    }

    @Test
    void certificateForAnotherPetOrMismatchedObjectCannotBeSigned() {
        Clinic clinic = Clinic.builder().uuid("clinic-a").build();
        PetVaccineSchedule record = schedule(1L, clinic, true, LocalDate.now());
        record.setCertificateUrl("https://bucket.s3.amazonaws.com/file");
        when(schedules.findById(1L)).thenReturn(Optional.of(record));
        when(storage.userObjectKeyFromUrl(record.getCertificateUrl()))
                .thenReturn("clinical/clinic-b/pet-1/vaccines/2026/01/cert.pdf");
        assertThrows(CustomException.class, () -> controller.vaccinationCertificate("pet-1", 1L));
        verify(storage, never()).presignedUserObjectUrl(anyString(), any());

        record.setPet(Pet.builder().uuid("another-pet").build());
        assertThrows(CustomException.class, () -> controller.vaccinationCertificate("pet-1", 1L));
        verify(storage, never()).presignedUserObjectUrl(anyString(), any());
    }
}
