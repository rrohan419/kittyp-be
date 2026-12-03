package com.kittyp.email.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.kittyp.clinic.entity.Clinic;
import com.kittyp.clinic.repository.ClinicRepository;
import com.kittyp.email.entity.ClinicEmailActivity;
import com.kittyp.email.repository.ClinicEmailActivityRepository;
import com.kittyp.notification.entity.PracticeMessage;
import com.kittyp.notification.enums.MessageChannel;
import com.kittyp.notification.enums.MessageStatus;
import com.kittyp.notification.enums.MessageTenantType;
import com.kittyp.notification.repository.PracticeMessageRepository;
import org.springframework.data.domain.PageImpl;

@ExtendWith(MockitoExtension.class)
class ClinicEmailUsageServiceTest {
    @Mock ClinicRepository clinics;
    @Mock ClinicEmailActivityRepository activities;
    @Mock PracticeMessageRepository messages;
    @InjectMocks ClinicEmailUsageService service;

    @Test
    void reservesCreditUntilProviderResultIsKnown() {
        when(clinics.lockById(3L)).thenReturn(Optional.of(new Clinic()));
        when(activities.countByClinic_IdAndPeriodStartAndStatusIn(anyLong(), any(), anyList())).thenReturn(1_999L);
        when(activities.save(any(ClinicEmailActivity.class))).thenAnswer(invocation -> {
            ClinicEmailActivity activity = invocation.getArgument(0);
            activity.setId(11L);
            return activity;
        });

        ClinicEmailUsageService.Reservation reservation =
                service.reserve(3L, "owner@example.com", "invoice");

        assertTrue(reservation.allowed());
        assertEquals(11L, reservation.activityId());
        ArgumentCaptor<ClinicEmailActivity> activityCaptor = ArgumentCaptor.forClass(ClinicEmailActivity.class);
        verify(activities).save(activityCaptor.capture());
        assertEquals(ClinicEmailActivity.Status.RESERVED, activityCaptor.getValue().getStatus());
        assertEquals("invoice", activityCaptor.getValue().getEmailType());
    }

    @Test
    void recordsBlockedEmailWithoutReservingOrConsumingCreditAtLimit() {
        when(clinics.lockById(3L)).thenReturn(Optional.of(new Clinic()));
        when(activities.countByClinic_IdAndPeriodStartAndStatusIn(anyLong(), any(), anyList())).thenReturn(2_000L);
        when(activities.save(any(ClinicEmailActivity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ClinicEmailUsageService.Reservation reservation =
                service.reserve(3L, "owner@example.com", "invoice");

        assertFalse(reservation.allowed());
        assertNull(reservation.activityId());
        ArgumentCaptor<ClinicEmailActivity> activityCaptor = ArgumentCaptor.forClass(ClinicEmailActivity.class);
        verify(activities).save(activityCaptor.capture());
        assertEquals(ClinicEmailActivity.Status.BLOCKED, activityCaptor.getValue().getStatus());
    }

    @Test
    void includesUnifiedMessagingEmailsInUsageAndActivity() {
        when(activities.countByClinic_IdAndPeriodStartAndStatus(anyLong(), any(), any()))
                .thenReturn(2L);
        when(messages.countByTenantTypeAndTenantIdAndChannelAndCreatedAtGreaterThanEqualAndStatusIn(
                any(), anyLong(), any(), any(), anyList()))
                .thenAnswer(invocation -> {
                    List<MessageStatus> statuses = invocation.getArgument(4);
                    return statuses.contains(MessageStatus.SENT) ? 3L : 1L;
                });
        when(activities.findAllByClinic_IdOrderByCreatedAtDesc(anyLong(), any()))
                .thenReturn(new PageImpl<>(List.of()));
        PracticeMessage email = new PracticeMessage();
        email.setId(91L);
        email.setUuid("message-91");
        email.setTenantType(MessageTenantType.CLINIC);
        email.setTenantId(3L);
        email.setChannel(MessageChannel.EMAIL);
        email.setStatus(MessageStatus.SENT);
        email.setRecipient("owner@example.com");
        email.setSourceUuid("INVOICE_EMAIL");
        email.setCreatedAt(java.time.LocalDateTime.now());
        when(messages.findByTenantTypeAndTenantIdAndChannelOrderByCreatedAtDesc(
                any(), anyLong(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(email)));
        when(activities.countByClinic_Id(3L)).thenReturn(2L);
        when(messages.countByTenantTypeAndTenantIdAndChannel(
                MessageTenantType.CLINIC, 3L, MessageChannel.EMAIL)).thenReturn(4L);

        var usage = service.getUsage(3L, 0, 20);

        assertEquals(5, usage.sentThisMonth());
        assertEquals(3, usage.reservedThisMonth());
        assertEquals(1992, usage.availableCredits());
        assertEquals(1, usage.activities().size());
        assertEquals("INVOICE_EMAIL", usage.activities().get(0).emailType());
        assertEquals(ClinicEmailActivity.Status.ACCEPTED, usage.activities().get(0).status());
    }
}
