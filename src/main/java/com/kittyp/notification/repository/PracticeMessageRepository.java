package com.kittyp.notification.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import com.kittyp.notification.entity.PracticeMessage;
import com.kittyp.notification.enums.MessageChannel;
import com.kittyp.notification.enums.MessageStatus;
import com.kittyp.notification.enums.MessageTenantType;

public interface PracticeMessageRepository extends JpaRepository<PracticeMessage, Long> {
    Optional<PracticeMessage> findByUuidAndTenantTypeAndTenantId(String uuid, MessageTenantType type, Long tenantId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from PracticeMessage m where m.uuid=:uuid and m.tenantType=:type and m.tenantId=:tenantId")
    Optional<PracticeMessage> lockByUuidAndTenant(@Param("uuid") String uuid,
            @Param("type") MessageTenantType type,@Param("tenantId") Long tenantId);
    List<PracticeMessage> findTop200ByTenantTypeAndTenantIdOrderByScheduledAtDesc(MessageTenantType type, Long tenantId);
    Page<PracticeMessage> findByTenantTypeAndTenantIdOrderByScheduledAtDesc(
            MessageTenantType type, Long tenantId, Pageable pageable);
    Page<PracticeMessage> findByTenantTypeAndTenantIdAndChannelOrderByScheduledAtDesc(
            MessageTenantType type, Long tenantId, MessageChannel channel, Pageable pageable);
    Page<PracticeMessage> findByTenantTypeAndTenantIdAndStatusInOrderByScheduledAtDesc(
            MessageTenantType type, Long tenantId, List<MessageStatus> statuses, Pageable pageable);
    Page<PracticeMessage> findByTenantTypeAndTenantIdAndChannelAndStatusInOrderByScheduledAtDesc(
            MessageTenantType type, Long tenantId, MessageChannel channel, List<MessageStatus> statuses,
            Pageable pageable);
    List<PracticeMessage> findByTenantTypeAndTenantId(MessageTenantType type, Long tenantId);
    Page<PracticeMessage> findByTenantTypeAndTenantIdAndChannelOrderByCreatedAtDesc(
            MessageTenantType type, Long tenantId, MessageChannel channel, Pageable pageable);
    long countByTenantTypeAndTenantIdAndChannel(MessageTenantType type, Long tenantId, MessageChannel channel);
    List<PracticeMessage> findTop200ByTenantTypeAndTenantIdAndStatusInOrderByScheduledAtAsc(
            MessageTenantType type, Long tenantId, List<MessageStatus> statuses);
    Page<PracticeMessage> findByTenantTypeAndTenantIdAndStatusInOrderByScheduledAtAsc(
            MessageTenantType type, Long tenantId, List<MessageStatus> statuses, Pageable pageable);
    Page<PracticeMessage> findByTenantTypeAndTenantIdAndChannelAndStatusInOrderByScheduledAtAsc(
            MessageTenantType type, Long tenantId, MessageChannel channel, List<MessageStatus> statuses,
            Pageable pageable);
    @Query(value = """
            select cast(m.uuid as varchar) as id, 'MESSAGING_DASHBOARD' as source, m.channel as channel,
                   m.status as status, m.recipient as recipient, m.subject as subject,
                   case when m.source_type = 'TREATMENT_INVOICE' then 'INVOICE_NOTIFICATION'
                        when m.source_type = 'TRANSACTIONAL_EMAIL' then m.source_uuid
                        when m.automation_id is null then 'MANUAL' else m.automation_id end as type,
                   m.provider_message_id as providerReference, m.failure_code as failureCode,
                   m.created_at as createdAt
              from practice_messages m
             where m.tenant_type = 'CLINIC' and m.tenant_id = :clinicId
            union all
            select concat('', a.id) as id, 'CLINIC_ACTIVITY' as source, 'EMAIL' as channel,
                   a.status as status, a.recipient_email as recipient, null as subject,
                   a.email_type as type, a.provider_request_id as providerReference,
                   a.failure_code as failureCode, a.created_at as createdAt
              from clinic_email_activity a
             where a.clinic_id = :clinicId
               and (a.provider_request_id is null or not exists (
                   select 1 from practice_messages pm
                    where pm.tenant_type = 'CLINIC' and pm.tenant_id = :clinicId
                      and pm.provider_message_id = a.provider_request_id
               ))
            order by createdAt desc
            """,
            countQuery = """
            select count(*) from (
              select m.id from practice_messages m
               where m.tenant_type = 'CLINIC' and m.tenant_id = :clinicId
              union all
              select a.id from clinic_email_activity a
               where a.clinic_id = :clinicId
                 and (a.provider_request_id is null or not exists (
                     select 1 from practice_messages pm
                      where pm.tenant_type = 'CLINIC' and pm.tenant_id = :clinicId
                        and pm.provider_message_id = a.provider_request_id
                 ))
            ) communication_history
            """,
            nativeQuery = true)
    Page<CommunicationHistoryProjection> findCommunicationHistory(@Param("clinicId") Long clinicId,
            Pageable pageable);

    interface CommunicationHistoryProjection {
        String getId();
        String getSource();
        String getChannel();
        String getStatus();
        String getRecipient();
        String getSubject();
        String getType();
        String getProviderReference();
        String getFailureCode();
        LocalDateTime getCreatedAt();
    }
    long countByTenantTypeAndTenantIdAndStatus(MessageTenantType type, Long tenantId, MessageStatus status);
    long countByTenantTypeAndTenantIdAndChannelAndCreatedAtGreaterThanEqualAndStatusIn(
            MessageTenantType type, Long tenantId, com.kittyp.notification.enums.MessageChannel channel,
            LocalDateTime from, List<MessageStatus> statuses);
    Optional<PracticeMessage> findByTenantTypeAndTenantIdAndIdempotencyKey(
            MessageTenantType type, Long tenantId, String idempotencyKey);
    Optional<PracticeMessage> findByProviderMessageId(String providerMessageId);
    Optional<PracticeMessage> findByTenantTypeAndTenantIdAndSourceTypeAndSourceUuidAndAutomationId(
            MessageTenantType tenantType, Long tenantId, String sourceType, String sourceUuid, String automationId);
    List<PracticeMessage> findByTenantTypeAndTenantIdAndSourceTypeAndSourceUuid(
            MessageTenantType tenantType, Long tenantId, String sourceType, String sourceUuid);
    List<PracticeMessage> findByTenantTypeAndTenantIdAndAutomationId(
            MessageTenantType tenantType, Long tenantId, String automationId);

    @Modifying(clearAutomatically=true, flushAutomatically=true)
    @Query("""
        update PracticeMessage m set m.status = com.kittyp.notification.enums.MessageStatus.SENDING,
            m.attempts = m.attempts + 1
        where m.id = :id and m.status in
            (com.kittyp.notification.enums.MessageStatus.QUEUED, com.kittyp.notification.enums.MessageStatus.SCHEDULED)
            and m.scheduledAt <= :now
            and m.automationId is null
            and not exists (select s.id from MessageSettings s
                where s.tenantType = m.tenantType and s.tenantId = m.tenantId and s.paused = true)
        """)
    int claim(@Param("id") Long id, @Param("now") LocalDateTime now);

    List<PracticeMessage> findTop100ByAutomationIdIsNullAndStatusInAndScheduledAtLessThanEqualOrderByScheduledAtAsc(
            List<MessageStatus> statuses, LocalDateTime now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        update PracticeMessage m
        set m.status = com.kittyp.notification.enums.MessageStatus.CANCELLED
        where m.automationId in ('VACCINE_REMINDER', 'PET_REMINDER')
          and m.status in (
            com.kittyp.notification.enums.MessageStatus.QUEUED,
            com.kittyp.notification.enums.MessageStatus.SCHEDULED,
            com.kittyp.notification.enums.MessageStatus.PAUSED,
            com.kittyp.notification.enums.MessageStatus.FAILED
          )
          and m.scheduledAt < :cutoff
        """)
    int cancelExpiredReminderAutomations(@Param("cutoff") LocalDateTime cutoff);
}
