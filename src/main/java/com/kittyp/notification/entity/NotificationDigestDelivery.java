package com.kittyp.notification.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.kittyp.clinic.entity.Clinic;
import com.kittyp.common.entity.BaseEntity;
import com.kittyp.notification.enums.NotificationType;
import com.kittyp.user.entity.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * Durable identity for one scheduled digest delivery. The unique key deliberately uses
 * the clinic's local date rather than scheduler UTC time.
 */
@Entity
@Table(
        name = "notification_digest_deliveries",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_notification_digest_daily",
                columnNames = { "user_id", "clinic_id", "type", "digest_date" }))
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(callSuper = true)
public class NotificationDigestDelivery extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "clinic_id", nullable = false)
    private Clinic clinic;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private NotificationType type;

    @Column(name = "digest_date", nullable = false)
    private LocalDate digestDate;

    @Column(name = "published_at", nullable = false)
    private LocalDateTime publishedAt;
}
