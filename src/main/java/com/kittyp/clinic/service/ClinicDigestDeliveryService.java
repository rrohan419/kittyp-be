package com.kittyp.clinic.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.kittyp.clinic.entity.Clinic;
import com.kittyp.notification.entity.NotificationDigestDelivery;
import com.kittyp.notification.enums.NotificationChannel;
import com.kittyp.notification.enums.NotificationType;
import com.kittyp.notification.repository.NotificationDigestDeliveryRepository;
import com.kittyp.notification.service.InAppNotificationService;
import com.kittyp.user.entity.User;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ClinicDigestDeliveryService {

    private final NotificationDigestDeliveryRepository deliveryRepository;
    private final InAppNotificationService notificationService;

    /**
     * Claims and publishes in one DB transaction. A concurrent run loses safely to the
     * unique key; notification publication is never performed after a duplicate claim.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean deliver(User user, Clinic clinic, LocalDate digestDate, NotificationType type,
            String title, String body, String url, Map<String, Object> metadata) {
        boolean inAppEnabled = notificationService.channelEnabled(user, null, type, NotificationChannel.IN_APP);
        boolean pushEnabled = notificationService.channelEnabled(user, null, type, NotificationChannel.PUSH);
        if (!inAppEnabled && !pushEnabled) {
            return false;
        }
        if (deliveryRepository.existsByUser_IdAndClinic_IdAndTypeAndDigestDate(
                user.getId(), clinic.getId(), type, digestDate)) {
            return false;
        }

        // Flush the claim before publish, so competing scheduler instances cannot both publish.
        deliveryRepository.saveAndFlush(NotificationDigestDelivery.builder()
                .user(user).clinic(clinic).type(type).digestDate(digestDate)
                .publishedAt(LocalDateTime.now()).build());
        var logEntry = notificationService.publish(user, null, type, title, body, url, metadata);
        if (inAppEnabled && logEntry == null) {
            throw new IllegalStateException("In-app digest could not be persisted");
        }
        return true;
    }
}
