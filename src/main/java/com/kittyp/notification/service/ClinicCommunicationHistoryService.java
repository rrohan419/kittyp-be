package com.kittyp.notification.service;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.kittyp.email.repository.ClinicEmailActivityRepository;
import com.kittyp.notification.enums.MessageChannel;
import com.kittyp.notification.enums.MessageTenantType;
import com.kittyp.notification.model.MessagingDtos.CommunicationHistoryModel;
import com.kittyp.notification.repository.PracticeMessageRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ClinicCommunicationHistoryService {
    private final ClinicEmailActivityRepository emailActivities;
    private final PracticeMessageRepository messages;

    @Transactional(readOnly = true)
    public List<CommunicationHistoryModel> history(Long clinicId) {
        var dashboard = messages.findTop200ByTenantTypeAndTenantIdOrderByScheduledAtDesc(
                MessageTenantType.CLINIC, clinicId)
                .stream()
                .map(message -> new CommunicationHistoryModel(
                        message.getUuid(),
                        "MESSAGING_DASHBOARD",
                        message.getChannel(),
                        message.getStatus().name(),
                        message.getRecipient(),
                        message.getSubject(),
                        message.getAutomationId() == null ? "MANUAL" : message.getAutomationId(),
                        message.getProviderMessageId(),
                        message.getFailureCode(),
                        message.getCreatedAt()));
        var legacy = emailActivities.findTop200ByClinic_IdOrderByCreatedAtDesc(clinicId)
                .stream()
                .map(activity -> new CommunicationHistoryModel(
                        String.valueOf(activity.getId()),
                        "CLINIC_ACTIVITY",
                        MessageChannel.EMAIL,
                        activity.getStatus().name(),
                        activity.getRecipientEmail(),
                        null,
                        activity.getEmailType(),
                        activity.getProviderRequestId(),
                        activity.getFailureCode(),
                        activity.getCreatedAt()));
        return Stream.concat(dashboard, legacy)
                .sorted(Comparator.comparing(CommunicationHistoryModel::createdAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(200)
                .toList();
    }
}
