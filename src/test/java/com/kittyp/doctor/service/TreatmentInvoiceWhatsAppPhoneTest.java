package com.kittyp.doctor.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kittyp.clinic.entity.Clinic;
import com.kittyp.clinic.entity.ClinicPetEnrollment;
import com.kittyp.clinic.entity.ClinicPetOwner;
import com.kittyp.clinic.repository.ClinicPetEnrollmentRepository;
import com.kittyp.common.exception.CustomException;
import com.kittyp.doctor.dto.CreateConsultationInvoiceDto;
import com.kittyp.doctor.entity.ConsultationInvoice;
import com.kittyp.user.entity.User;

import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TreatmentInvoiceWhatsAppPhoneTest {

    @InjectMocks
    private TreatmentInvoiceService service;

    @Mock
    private ClinicPetEnrollmentRepository clinicPetEnrollmentRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void rejectsArbitraryOverridePhone() throws Exception {
        ReflectionTestUtils.setField(service, "objectMapper", objectMapper);
        ConsultationInvoice invoice = ConsultationInvoice.builder()
                .ownerSnapshot(objectMapper.writeValueAsString(Map.of("ownerPhone", "9876543210")))
                .build();

        CustomException ex = assertThrows(CustomException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "resolveOwnerPhone", invoice, "9123456789"));
        assertEquals("WhatsApp destination must match the invoice owner phone", ex.getMessage());
    }

    @Test
    void allowsSameNumberWithDifferentFormatting() throws Exception {
        ReflectionTestUtils.setField(service, "objectMapper", objectMapper);
        ConsultationInvoice invoice = ConsultationInvoice.builder()
                .ownerSnapshot(objectMapper.writeValueAsString(Map.of("ownerPhone", "9876543210")))
                .build();

        String phone = ReflectionTestUtils.invokeMethod(
                service, "resolveOwnerPhone", invoice, "+91 98765-43210");
        assertEquals("9876543210", phone);
    }

    @Test
    void usesLinkedOwnerWhenSnapshotMissing() {
        ReflectionTestUtils.setField(service, "objectMapper", objectMapper);
        User owner = new User();
        owner.setPhoneNumber("9988776655");
        ConsultationInvoice invoice = ConsultationInvoice.builder()
                .ownerSnapshot("{}")
                .owner(owner)
                .build();

        String phone = ReflectionTestUtils.invokeMethod(service, "resolveOwnerPhone", invoice, null);
        assertEquals("9988776655", phone);
    }

    @Test
    void prefersLinkedOwnersVerifiedWhatsappNumber() {
        ReflectionTestUtils.setField(service, "objectMapper", objectMapper);
        User owner = new User();
        owner.setPhoneNumber("9988776655");
        owner.setWhatsappNumber("8877665544");
        ConsultationInvoice invoice = ConsultationInvoice.builder()
                .ownerSnapshot("{}")
                .owner(owner)
                .build();

        String phone = ReflectionTestUtils.invokeMethod(service, "resolveOwnerPhone", invoice, null);
        assertEquals("8877665544", phone);
    }

    @Test
    void snapshotsUnlinkedClinicOwnerWhatsappInsteadOfDistinctNormalPhone() {
        ClinicPetOwner clinicOwner = ClinicPetOwner.builder()
                .phone("9876543210")
                .whatsappNumber("8877665544")
                .build();
        CreateConsultationInvoiceDto request = new CreateConsultationInvoiceDto();
        request.setOwnerPhone("9876543210");

        String phone = ReflectionTestUtils.invokeMethod(
                service, "resolveSnapshotPhone", request, null, clinicOwner);

        assertEquals("8877665544", phone);
    }

    @Test
    void existingInvoiceUsesCurrentClinicOwnerWhatsappInsteadOfSnapshotPhone() throws Exception {
        ReflectionTestUtils.setField(service, "objectMapper", objectMapper);
        Clinic clinic = new Clinic();
        clinic.setId(42L);
        ClinicPetOwner clinicOwner = ClinicPetOwner.builder()
                .phone("9876543210")
                .whatsappNumber("8877665544")
                .build();
        ClinicPetEnrollment enrollment = ClinicPetEnrollment.builder()
                .clinic(clinic)
                .clinicOwner(clinicOwner)
                .build();
        when(clinicPetEnrollmentRepository.findByClinic_IdAndPet_UuidAndIsActiveTrue(42L, "pet-1"))
                .thenReturn(Optional.of(enrollment));
        ConsultationInvoice invoice = ConsultationInvoice.builder()
                .clinic(clinic)
                .petUuid("pet-1")
                .ownerSnapshot(objectMapper.writeValueAsString(Map.of("ownerPhone", "9876543210")))
                .build();

        String phone = ReflectionTestUtils.invokeMethod(
                service, "resolveOwnerPhone", invoice, null);

        assertEquals("8877665544", phone);
    }
}
