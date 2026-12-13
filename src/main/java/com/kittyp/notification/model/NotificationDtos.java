package com.kittyp.notification.model;

import java.time.LocalDateTime;
import java.util.Map;

import com.kittyp.notification.enums.NotificationChannel;
import com.kittyp.notification.enums.NotificationType;

import jakarta.validation.constraints.NotNull;

public final class NotificationDtos {
    private NotificationDtos() {
    }

    public record InboxNotification(
            Long id,
            NotificationType type,
            String title,
            String body,
            String url,
            String petUuid,
            LocalDateTime sentAt,
            LocalDateTime readAt,
            Map<String, Object> payload,
            Map<String, Object> metadata) {
    }

    public record InboxPage(
            java.util.List<InboxNotification> content,
            int number,
            int size,
            long totalElements,
            int totalPages,
            boolean first,
            boolean last) {
    }

    public record UnreadCount(long count) {
    }

    public record PreferenceModel(
            Long id,
            NotificationChannel channel,
            NotificationType type,
            String petUuid,
            boolean enabled) {
    }

    public record PreferenceRequest(
            @NotNull NotificationChannel channel,
            @NotNull NotificationType type,
            String petUuid,
            @NotNull Boolean enabled) {
    }

}
