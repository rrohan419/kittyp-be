package com.kittyp.notification.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.kittyp.notification.entity.NotificationPreference;
import com.kittyp.notification.enums.NotificationChannel;
import com.kittyp.notification.enums.NotificationType;

public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreference, Long> {
    List<NotificationPreference> findByUser_IdAndIsActiveTrueOrderByChannelAscTypeAsc(Long userId);

    Optional<NotificationPreference> findByUser_IdAndChannelAndTypeAndPet_IdAndIsActiveTrue(
            Long userId, NotificationChannel channel, NotificationType type, Long petId);

    Optional<NotificationPreference> findByUser_IdAndChannelAndTypeAndPetIsNullAndIsActiveTrue(
            Long userId, NotificationChannel channel, NotificationType type);
}
