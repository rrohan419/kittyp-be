package com.kittyp.notification.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.kittyp.notification.entity.NotificationLog;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, Long> {
    Page<NotificationLog> findByUser_IdAndIsActiveTrue(Long userId, Pageable pageable);

    Page<NotificationLog> findByUser_IdAndReadAtIsNullAndIsActiveTrue(Long userId, Pageable pageable);

    Optional<NotificationLog> findByIdAndUser_IdAndIsActiveTrue(Long id, Long userId);

    long countByUser_IdAndReadAtIsNullAndIsActiveTrue(Long userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE NotificationLog n
            SET n.readAt = :readAt
            WHERE n.user.id = :userId AND n.isActive = true AND n.readAt IS NULL
            """)
    int markAllRead(@Param("userId") Long userId, @Param("readAt") LocalDateTime readAt);
}
