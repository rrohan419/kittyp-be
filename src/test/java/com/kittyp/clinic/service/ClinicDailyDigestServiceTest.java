package com.kittyp.clinic.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.kittyp.clinic.entity.Clinic;
import com.kittyp.clinic.entity.ClinicDoctor;
import com.kittyp.clinic.entity.ClinicInventoryBatch;
import com.kittyp.clinic.entity.ClinicInventoryItem;
import com.kittyp.clinic.enums.ClinicStatus;
import com.kittyp.clinic.repository.ClinicDoctorRepository;
import com.kittyp.clinic.repository.ClinicInventoryBatchRepository;
import com.kittyp.clinic.repository.ClinicInventoryItemRepository;
import com.kittyp.clinic.repository.ClinicRepository;
import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.notification.enums.NotificationType;
import com.kittyp.user.entity.Pet;
import com.kittyp.user.entity.User;
import com.kittyp.vaccine.entity.PetVaccineSchedule;
import com.kittyp.vaccine.entity.VaccineMaster;
import com.kittyp.vaccine.repository.PetVaccineScheduleRepository;

@ExtendWith(MockitoExtension.class)
class ClinicDailyDigestServiceTest {
    @Mock private ClinicRepository clinicRepository;
    @Mock private ClinicDoctorRepository doctorRepository;
    @Mock private PetVaccineScheduleRepository vaccineRepository;
    @Mock private ClinicInventoryItemRepository itemRepository;
    @Mock private ClinicInventoryBatchRepository batchRepository;
    @Mock private ClinicInventoryStockSupport stockSupport;
    @Mock private ClinicDigestDeliveryService deliveryService;

    @InjectMocks
    private ClinicDailyDigestService service;

    private Clinic clinic;
    private User owner;
    private User doctorUser;

    @BeforeEach
    void setUp() {
        owner = user(10L, "owner");
        doctorUser = user(20L, "doctor");
        clinic = Clinic.builder().uuid("clinic-1").name("Care Clinic").owner(owner)
                .status(ClinicStatus.VERIFIED).timezone("Asia/Kolkata").build();
        clinic.setId(1L);
        clinic.setIsActive(true);
    }

    @Test
    void vaccinationDigestDeduplicatesDoctorMembershipsAndUsesLocalDate() {
        ClinicDoctor membership = doctorMembership(doctorUser, false);
        ClinicDoctor duplicateMembership = doctorMembership(doctorUser, false);
        Pet pet = Pet.builder().uuid("pet-1").name("Milo").build();
        VaccineMaster vaccine = VaccineMaster.builder().name("Rabies").build();
        PetVaccineSchedule schedule = PetVaccineSchedule.builder()
                .pet(pet).clinic(clinic).vaccine(vaccine).dueDate(LocalDate.of(2026, 12, 8))
                .completed(false).build();

        when(clinicRepository.findByIsActiveTrue()).thenReturn(List.of(clinic));
        when(doctorRepository.findByClinic_IdAndIsActiveTrue(1L))
                .thenReturn(List.of(membership, duplicateMembership));
        when(vaccineRepository.findClinicDigestDue(1L, LocalDate.of(2026, 12, 15)))
                .thenReturn(List.of(schedule));
        when(batchRepository.findExpiringForDailyDigest(any(), any(), any())).thenReturn(List.of());
        when(itemRepository.findByClinic_IdAndIsActiveTrue(1L)).thenReturn(List.of());
        when(deliveryService.deliver(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(true);

        int delivered = service.processDailyDigests(Instant.parse("2026-12-08T04:00:00Z"));

        assertEquals(1, delivered);
        verify(deliveryService).deliver(eq(doctorUser), eq(clinic), eq(LocalDate.of(2026, 12, 8)),
                eq(NotificationType.CLINIC_VACCINATION_DUE_DIGEST), any(), any(),
                eq("/doctor/patients"), org.mockito.ArgumentMatchers.argThat(metadata ->
                        metadata.get("patientCount").equals(1)
                                && metadata.get("dueTodayCount").equals(1L)));
        verify(deliveryService, never()).deliver(eq(owner), any(), any(),
                eq(NotificationType.CLINIC_VACCINATION_DUE_DIGEST), any(), any(), any(), any());
    }

    @Test
    void inventoryDigestsGoToOwnerAndInventoryAuthorizedDoctorOnly() {
        ClinicDoctor authorized = doctorMembership(doctorUser, true);
        User ordinaryDoctor = user(30L, "ordinary-doctor");
        ClinicInventoryItem item = ClinicInventoryItem.builder()
                .uuid("item-1").clinic(clinic).name("Antibiotic").category("Medication")
                .quantity(5).reorderLevel(6).unit("units").unitPrice(BigDecimal.ONE).build();
        item.setId(5L);
        ClinicInventoryBatch batch = ClinicInventoryBatch.builder()
                .uuid("batch-1").clinic(clinic).item(item).batchNumber("B-1")
                .expiryDate(LocalDate.of(2026, 12, 20)).nonExpiring(false).reviewRequired(false)
                .quantityReceived(5).quantityOnHand(5).unitCost(BigDecimal.ONE).build();
        batch.setId(7L);

        when(clinicRepository.findByIsActiveTrue()).thenReturn(List.of(clinic));
        when(doctorRepository.findByClinic_IdAndIsActiveTrue(1L))
                .thenReturn(List.of(authorized, doctorMembership(ordinaryDoctor, false)));
        when(vaccineRepository.findClinicDigestDue(any(), any())).thenReturn(List.of());
        when(batchRepository.findExpiringForDailyDigest(
                1L, LocalDate.of(2026, 12, 8), LocalDate.of(2027, 1, 7)))
                .thenReturn(List.of(batch));
        when(itemRepository.findByClinic_IdAndIsActiveTrue(1L)).thenReturn(List.of(item));
        when(stockSupport.batches(item)).thenReturn(List.of(batch));
        when(stockSupport.summarize(eq(item), eq(List.of(batch)), eq(LocalDate.of(2026, 12, 8))))
                .thenReturn(new ClinicInventoryStockSupport.ItemStock(5, 5, 4, 0, 0, 5,
                        LocalDate.of(2026, 12, 20)));
        when(deliveryService.deliver(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(true);

        int delivered = service.processDailyDigests(Instant.parse("2026-12-08T04:00:00Z"));

        assertEquals(4, delivered);
        verify(deliveryService).deliver(eq(owner), eq(clinic), any(),
                eq(NotificationType.CLINIC_INVENTORY_EXPIRY_DIGEST), any(), any(),
                eq("/clinic/inventory"), any());
        verify(deliveryService).deliver(eq(doctorUser), eq(clinic), any(),
                eq(NotificationType.CLINIC_INVENTORY_EXPIRY_DIGEST), any(), any(),
                eq("/doctor/inventory"), any());
        verify(deliveryService, never()).deliver(eq(ordinaryDoctor), any(), any(),
                eq(NotificationType.CLINIC_INVENTORY_EXPIRY_DIGEST), any(), any(), any(), any());
    }

    @Test
    void noFindingsDoNotCreateDigestClaims() {
        when(clinicRepository.findByIsActiveTrue()).thenReturn(List.of(clinic));
        when(doctorRepository.findByClinic_IdAndIsActiveTrue(1L))
                .thenReturn(List.of(doctorMembership(doctorUser, true)));
        when(vaccineRepository.findClinicDigestDue(any(), any())).thenReturn(List.of());
        when(batchRepository.findExpiringForDailyDigest(any(), any(), any())).thenReturn(List.of());
        when(itemRepository.findByClinic_IdAndIsActiveTrue(1L)).thenReturn(List.of());

        assertEquals(0, service.processDailyDigests(Instant.parse("2026-12-08T04:00:00Z")));

        verify(deliveryService, never()).deliver(any(), any(), any(), any(), any(), any(), any(), any());
    }

    private ClinicDoctor doctorMembership(User user, boolean inventory) {
        DoctorProfile profile = DoctorProfile.builder().uuid("profile-" + user.getId()).user(user).build();
        profile.setId(100L + user.getId());
        profile.setIsActive(true);
        return ClinicDoctor.builder().clinic(clinic).doctor(profile).isActive(true)
                .canEditInventory(inventory).build();
    }

    private static User user(Long id, String slug) {
        User user = User.builder().uuid(slug).email(slug + "@example.com")
                .password("secret").enabled(true).build();
        user.setId(id);
        user.setIsActive(true);
        return user;
    }
}
