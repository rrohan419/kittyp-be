package com.kittyp.clinic.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.kittyp.clinic.entity.Clinic;
import com.kittyp.notification.entity.NotificationDigestDelivery;
import com.kittyp.notification.entity.NotificationLog;
import com.kittyp.notification.enums.NotificationChannel;
import com.kittyp.notification.enums.NotificationType;
import com.kittyp.notification.repository.NotificationDigestDeliveryRepository;
import com.kittyp.notification.service.InAppNotificationService;
import com.kittyp.user.entity.User;

@ExtendWith(MockitoExtension.class)
class ClinicDigestDeliveryServiceTest {
    @Mock private NotificationDigestDeliveryRepository repository;
    @Mock private InAppNotificationService notificationService;

    @InjectMocks
    private ClinicDigestDeliveryService service;

    @Test
    void durableIdentityPreventsRepublish() {
        User user = user();
        Clinic clinic = clinic();
        LocalDate date = LocalDate.of(2026, 12, 8);
        NotificationType type = NotificationType.CLINIC_INVENTORY_EXPIRY_DIGEST;
        when(notificationService.channelEnabled(user, null, type, NotificationChannel.IN_APP)).thenReturn(true);
        when(notificationService.channelEnabled(user, null, type, NotificationChannel.PUSH)).thenReturn(false);
        when(repository.existsByUser_IdAndClinic_IdAndTypeAndDigestDate(7L, 9L, type, date)).thenReturn(true);

        boolean delivered = service.deliver(user, clinic, date, type, "title", "body", "/clinic/inventory", Map.of());

        assertFalse(delivered);
        verify(repository, never()).saveAndFlush(any());
        verify(notificationService, never()).publish(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void claimIsStoredBeforePublication() {
        User user = user();
        Clinic clinic = clinic();
        LocalDate date = LocalDate.of(2026, 12, 8);
        NotificationType type = NotificationType.CLINIC_INVENTORY_LOW_STOCK_DIGEST;
        when(notificationService.channelEnabled(user, null, type, NotificationChannel.IN_APP)).thenReturn(true);
        when(notificationService.channelEnabled(user, null, type, NotificationChannel.PUSH)).thenReturn(true);
        when(repository.existsByUser_IdAndClinic_IdAndTypeAndDigestDate(7L, 9L, type, date)).thenReturn(false);
        NotificationDigestDelivery claim = NotificationDigestDelivery.builder()
                .user(user).clinic(clinic).type(type).digestDate(date).build();
        claim.setId(11L);
        when(repository.saveAndFlush(any())).thenReturn(claim);
        when(notificationService.publish(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(NotificationLog.builder().user(user).type(type).build());

        service.deliver(user, clinic, date, type, "title", "body", "/clinic/inventory", Map.of("itemCount", 2));

        var inOrder = org.mockito.Mockito.inOrder(repository, notificationService);
        inOrder.verify(repository).saveAndFlush(any(NotificationDigestDelivery.class));
        inOrder.verify(notificationService).publish(user, null, type, "title", "body",
                "/clinic/inventory", Map.of("itemCount", 2));
    }

    private static User user() {
        User user = User.builder().uuid("user").email("u@example.com").password("secret").build();
        user.setId(7L);
        return user;
    }

    private static Clinic clinic() {
        Clinic clinic = Clinic.builder().uuid("clinic").name("Clinic").build();
        clinic.setId(9L);
        return clinic;
    }
}
