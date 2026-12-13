package com.kittyp.notification.repository;

import java.time.LocalDate;

import org.springframework.data.jpa.repository.JpaRepository;

import com.kittyp.notification.entity.NotificationDigestDelivery;
import com.kittyp.notification.enums.NotificationType;

public interface NotificationDigestDeliveryRepository extends JpaRepository<NotificationDigestDelivery, Long> {

    boolean existsByUser_IdAndClinic_IdAndTypeAndDigestDate(
            Long userId, Long clinicId, NotificationType type, LocalDate digestDate);
}
