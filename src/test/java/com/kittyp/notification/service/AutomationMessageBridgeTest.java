package com.kittyp.notification.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kittyp.notification.entity.PracticeMessage;
import com.kittyp.notification.enums.MessageChannel;
import com.kittyp.notification.enums.MessageStatus;
import com.kittyp.notification.enums.MessageTenantType;
import com.kittyp.notification.repository.MessageSettingsRepository;
import com.kittyp.notification.repository.PracticeMessageRepository;
import com.kittyp.clinic.repository.ClinicRepository;
import com.kittyp.clinic.entity.Clinic;
import com.kittyp.clinic.enums.PracticeModel;
import com.kittyp.doctor.dao.DoctorProfileDao;
import com.kittyp.doctor.entity.DoctorProfile;
import com.kittyp.user.entity.User;
import java.util.List;

@ExtendWith(MockitoExtension.class)
class AutomationMessageBridgeTest {
    @Mock private PracticeMessageRepository messages;
    @Mock private MessageSettingsRepository settings;
    @Mock private ObjectMapper objectMapper;
    @Mock private MessagingLifecycleService lifecycle;
    @Mock private ClinicRepository clinics;
    @Mock private DoctorProfileDao doctorProfiles;
    @InjectMocks private AutomationMessageBridge bridge;

    @Test
    void failedAutomationCanBeRetriedByItsDedicatedScheduler() {
        PracticeMessage message = new PracticeMessage();
        message.setStatus(MessageStatus.FAILED);
        message.setAttempts(1);
        message.setFailureCode("DELIVERY_FAILED");
        String idempotency = "AUTO:PET_VACCINE_SCHEDULE:VACCINE_SCHEDULE_7:ONE_DAY:WHATSAPP";
        when(messages.findByTenantTypeAndTenantIdAndIdempotencyKey(
                MessageTenantType.CLINIC, 12L, idempotency)).thenReturn(Optional.of(message));
        when(settings.findByTenantTypeAndTenantId(MessageTenantType.CLINIC, 12L)).thenReturn(Optional.empty());

        boolean claimed = bridge.canDispatch(
                MessageTenantType.CLINIC, 12L, "PET_VACCINE_SCHEDULE",
                "VACCINE_SCHEDULE_7", "ONE_DAY", MessageChannel.WHATSAPP);

        assertTrue(claimed);
        assertEquals(MessageStatus.SENDING, message.getStatus());
        assertEquals(2, message.getAttempts());
        assertNull(message.getFailureCode());
        verify(lifecycle).reserveAutomation(message);
        verify(messages).save(message);
    }

    @Test
    void automationWithoutAScheduledHistoryRecordIsNotDispatched() {
        when(messages.findByTenantTypeAndTenantIdAndIdempotencyKey(
                MessageTenantType.CLINIC, 12L,
                "AUTO:PET_VACCINE_SCHEDULE:VACCINE_SCHEDULE_7:ONE_DAY:WHATSAPP"))
                .thenReturn(Optional.empty());

        assertTrue(!bridge.canDispatch(
                MessageTenantType.CLINIC, 12L, "PET_VACCINE_SCHEDULE",
                "VACCINE_SCHEDULE_7", "ONE_DAY", MessageChannel.WHATSAPP));
    }

    @Test
    void successfulAutomationSettlesCreditsBeforeEnteringHistory() {
        PracticeMessage message = new PracticeMessage();
        message.setUuid("message-1");
        message.setTenantType(MessageTenantType.CLINIC);
        message.setTenantId(12L);
        message.setStatus(MessageStatus.SENDING);
        when(messages.findByTenantTypeAndTenantIdAndIdempotencyKey(
                MessageTenantType.CLINIC, 12L,
                "AUTO:PET_VACCINE_SCHEDULE:VACCINE_SCHEDULE_7:ONE_DAY:WHATSAPP"))
                .thenReturn(Optional.of(message));

        bridge.markSent(MessageTenantType.CLINIC, 12L, "PET_VACCINE_SCHEDULE",
                "VACCINE_SCHEDULE_7", "ONE_DAY", MessageChannel.WHATSAPP, "provider-1");

        assertEquals(MessageStatus.SENT, message.getStatus());
        assertEquals("provider-1", message.getProviderMessageId());
        verify(lifecycle).settleAutomation(message);
    }

    @Test
    void personalPracticeMessagingAutomationsAreCancelledOnStartup() {
        User owner = new User();
        owner.setId(5L);
        Clinic clinic = Clinic.builder().owner(owner).build();
        clinic.setId(12L);
        clinic.setPracticeModel(PracticeModel.PERSONAL_PRACTICE);
        DoctorProfile profile = DoctorProfile.builder().user(owner).build();
        profile.setId(77L);
        PracticeMessage message = new PracticeMessage();
        message.setUuid("private-reminder");
        message.setTenantType(MessageTenantType.CLINIC);
        message.setTenantId(12L);
        message.setStatus(MessageStatus.QUEUED);
        when(clinics.findAllByPracticeModel(PracticeModel.PERSONAL_PRACTICE))
                .thenReturn(List.of(clinic));
        when(doctorProfiles.findByUserId(5L)).thenReturn(profile);
        when(messages.findByTenantTypeAndTenantId(MessageTenantType.CLINIC, 12L))
                .thenReturn(List.of(message));
        when(messages.findByTenantTypeAndTenantId(MessageTenantType.DOCTOR, 77L))
                .thenReturn(List.of());

        assertEquals(1, bridge.disablePersonalPracticeReminderAutomations());
        assertEquals(MessageStatus.CANCELLED, message.getStatus());
        verify(lifecycle).releaseAutomation(message, "PRIVATE_PRACTICE_DISABLED:private-reminder");
    }

    @Test
    void schedulingDoesNotRequeueAnAutomationAlreadySent() {
        PracticeMessage message = new PracticeMessage();
        message.setStatus(MessageStatus.SENT);
        message.setScheduledAt(java.time.LocalDateTime.now().minusDays(1));
        when(messages.findByTenantTypeAndTenantIdAndIdempotencyKey(
                MessageTenantType.CLINIC, 12L,
                "AUTO:PET_VACCINE_SCHEDULE:VACCINE_SCHEDULE_7:SEVEN_DAY:EMAIL"))
                .thenReturn(Optional.of(message));

        bridge.schedule(MessageTenantType.CLINIC, 12L, "VACCINE_REMINDER",
                "PET_VACCINE_SCHEDULE", "VACCINE_SCHEDULE_7", "SEVEN_DAY",
                "Pat", "Milo", MessageChannel.EMAIL, "pat@example.com",
                "Reminder", "Body", java.time.LocalDateTime.now());

        assertEquals(MessageStatus.SENT, message.getStatus());
        verify(messages, never()).save(message);
    }

    @Test
    void schedulingReactivatesCancelledAutomationForUpdatedSource() {
        PracticeMessage message = new PracticeMessage();
        message.setStatus(MessageStatus.CANCELLED);
        message.setAttempts(2);
        message.setFailureCode("OLD_FAILURE");
        message.setProviderMessageId("old-provider-id");
        when(messages.findByTenantTypeAndTenantIdAndIdempotencyKey(
                MessageTenantType.CLINIC, 12L,
                "AUTO:PET_VACCINE_SCHEDULE:VACCINE_SCHEDULE_7:ONE_DAY:EMAIL"))
                .thenReturn(Optional.of(message));
        when(settings.findByTenantTypeAndTenantId(MessageTenantType.CLINIC, 12L))
                .thenReturn(Optional.empty());
        java.time.LocalDateTime scheduledAt = java.time.LocalDateTime.now().plusDays(2);

        bridge.schedule(MessageTenantType.CLINIC, 12L, "VACCINE_REMINDER",
                "PET_VACCINE_SCHEDULE", "VACCINE_SCHEDULE_7", "ONE_DAY",
                "Pat", "Milo", MessageChannel.EMAIL, "pat@example.com",
                "Reminder", "Updated body", scheduledAt);

        assertEquals(MessageStatus.SCHEDULED, message.getStatus());
        assertEquals(scheduledAt, message.getScheduledAt());
        assertEquals("Updated body", message.getMessageBodySnapshot());
        assertEquals("pat@example.com", message.getRecipient());
        assertEquals(0, message.getAttempts());
        assertNull(message.getFailureCode());
        assertNull(message.getProviderMessageId());
        verify(messages).save(message);
    }

    @Test
    void schedulerReconciliationDoesNotReactivateCancelledReminder() {
        PracticeMessage message = new PracticeMessage();
        message.setStatus(MessageStatus.CANCELLED);
        when(messages.findByTenantTypeAndTenantIdAndIdempotencyKey(
                MessageTenantType.CLINIC, 12L,
                "AUTO:PET_VACCINE_SCHEDULE:VACCINE_SCHEDULE_7:ONE_DAY:EMAIL"))
                .thenReturn(Optional.of(message));

        bridge.ensureScheduled(MessageTenantType.CLINIC, 12L, "VACCINE_REMINDER",
                "PET_VACCINE_SCHEDULE", "VACCINE_SCHEDULE_7", "ONE_DAY",
                "Pat", "Milo", MessageChannel.EMAIL, "pat@example.com",
                "Reminder", "Body", java.time.LocalDateTime.now());

        assertEquals(MessageStatus.CANCELLED, message.getStatus());
        verify(messages, never()).save(message);
    }
}
