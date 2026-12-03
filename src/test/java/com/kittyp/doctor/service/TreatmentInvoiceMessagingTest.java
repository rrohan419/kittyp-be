package com.kittyp.doctor.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kittyp.clinic.entity.Clinic;
import com.kittyp.clinic.enums.PracticeModel;
import com.kittyp.common.service.S3StorageService;
import com.kittyp.doctor.dto.CreateInvoiceResultDto;
import com.kittyp.doctor.entity.ConsultationInvoice;
import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.doctor.repository.ConsultationInvoiceRepository;
import com.kittyp.doctor.repository.DoctorProfileRepository;
import com.kittyp.notification.entity.PracticeMessage;
import com.kittyp.notification.enums.MessageTenantType;
import com.kittyp.notification.service.MessagingLifecycleService;
import com.kittyp.notification.service.OutboundMessageService;
import com.kittyp.user.repository.PetsRepository;

@ExtendWith(MockitoExtension.class)
class TreatmentInvoiceMessagingTest {
    @Mock ConsultationInvoiceRepository invoices;
    @Mock S3StorageService storage;
    @Mock OutboundMessageService outbound;
    @Mock MessagingLifecycleService lifecycle;
    @Mock DoctorProfileRepository doctorProfiles;
    @Mock PetsRepository pets;
    @Spy ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks TreatmentInvoiceService service;

    private ConsultationInvoice invoice;
    private PracticeMessage attempt;

    @BeforeEach
    void setUp() throws Exception {
        invoice = ConsultationInvoice.builder()
                .uuid("invoice-1")
                .invoiceNumber("INV-1")
                .pdfUrl("https://bucket/invoices/invoice-1.pdf")
                .ownerSnapshot(objectMapper.writeValueAsString(Map.of(
                        "ownerPhone", "9876543210",
                        "ownerName", "Alex")))
                .petSnapshot(objectMapper.writeValueAsString(Map.of("petName", "Milo")))
                .amount(new java.math.BigDecimal("500.00"))
                .build();
        attempt = new PracticeMessage();
        attempt.setUuid("attempt-1");
        attempt.setTenantType(MessageTenantType.CLINIC);
        attempt.setTenantId(7L);
        when(invoices.findByUuid("invoice-1")).thenReturn(Optional.of(invoice));
        when(storage.downloadTreatmentInvoice(any())).thenReturn(new byte[] { 1, 2, 3 });
    }

    @Test
    void clinicInvoiceReservesOnceThenSettlesAfterProviderAcceptance() {
        Clinic clinic = Clinic.builder().practiceModel(PracticeModel.ORGANIZATION).name("Happy Paws").build();
        clinic.setId(7L);
        invoice.setClinic(clinic);
        when(lifecycle.beginInvoiceWhatsApp(
                eq(MessageTenantType.CLINIC), eq(7L), eq("9876543210"), eq("Alex"), eq("Milo"),
                any(), eq("invoice-1"), eq("staff@example.test"))).thenReturn(attempt);
        when(outbound.sendInvoiceWhatsApp(
                eq("9876543210"), any(), any(), any(), eq(null), eq(null)))
                .thenReturn("wamid-1");

        CreateInvoiceResultDto result = service.sendInvoiceToOwner(
                invoice, null, user("staff@example.test"));

        assertTrue(result.isWhatsappSent());
        InOrder order = inOrder(lifecycle, outbound);
        order.verify(lifecycle).beginInvoiceWhatsApp(
                eq(MessageTenantType.CLINIC), eq(7L), eq("9876543210"), eq("Alex"), eq("Milo"),
                any(), eq("invoice-1"), eq("staff@example.test"));
        order.verify(outbound).sendInvoiceWhatsApp(
                eq("9876543210"), any(), any(), any(), eq(null), eq(null));
        order.verify(lifecycle).completeInvoiceWhatsApp(attempt, "wamid-1");
        verify(lifecycle, never()).failInvoiceWhatsApp(any(), any());
        verify(outbound, never()).requireInvoiceTemplateApproved();
    }

    @Test
    void personalPracticeInvoiceUsesDoctorWalletEvenThoughNoDoctorHistoryRouteIsEnabled() {
        Clinic clinic = Clinic.builder().practiceModel(PracticeModel.PERSONAL_PRACTICE).name("Dr Rao").build();
        clinic.setId(8L);
        com.kittyp.user.entity.User doctor = user("doctor@example.test");
        doctor.setId(11L);
        invoice.setClinic(clinic);
        invoice.setDoctor(doctor);
        DoctorProfile profile = new DoctorProfile();
        profile.setId(22L);
        when(doctorProfiles.findByUser_Id(11L)).thenReturn(profile);
        attempt.setTenantType(MessageTenantType.DOCTOR);
        attempt.setTenantId(22L);
        when(lifecycle.beginInvoiceWhatsApp(
                eq(MessageTenantType.DOCTOR), eq(22L), eq("9876543210"), eq("Alex"), eq("Milo"),
                any(), eq("invoice-1"), eq("doctor@example.test"))).thenReturn(attempt);

        CreateInvoiceResultDto result = service.sendInvoiceToOwner(
                invoice, null, doctor);

        assertTrue(result.isWhatsappSent());
        verify(lifecycle).completeInvoiceWhatsApp(attempt, null);
    }

    @Test
    void providerFailureReleasesInvoiceReservationAndKeepsFailedHistory() {
        Clinic clinic = Clinic.builder().practiceModel(PracticeModel.ORGANIZATION).name("Happy Paws").build();
        clinic.setId(7L);
        invoice.setClinic(clinic);
        when(lifecycle.beginInvoiceWhatsApp(
                eq(MessageTenantType.CLINIC), eq(7L), eq("9876543210"), eq("Alex"), eq("Milo"),
                any(), eq("invoice-1"), eq("staff@example.test"))).thenReturn(attempt);
        when(outbound.sendInvoiceWhatsApp(
                eq("9876543210"), any(), any(), any(), eq(null), eq(null)))
                .thenThrow(new IllegalStateException("provider unavailable"));

        CreateInvoiceResultDto result = service.sendInvoiceToOwner(
                invoice, null, user("staff@example.test"));

        assertFalse(result.isWhatsappSent());
        assertEquals("provider unavailable", result.getWhatsappError());
        verify(lifecycle).failInvoiceWhatsApp(eq(attempt), eq("WHATSAPP_SEND_FAILED"));
        verify(lifecycle, never()).completeInvoiceWhatsApp(any(), any());
    }

    private static com.kittyp.user.entity.User user(String email) {
        com.kittyp.user.entity.User user = new com.kittyp.user.entity.User();
        user.setEmail(email);
        return user;
    }
}
