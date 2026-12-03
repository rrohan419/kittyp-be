package com.kittyp.notification.service;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import com.kittyp.common.exception.CustomException;
import com.kittyp.common.model.PaginationModel;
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
        List<CommunicationHistoryModel> dashboard = messages.findTop200ByTenantTypeAndTenantIdOrderByScheduledAtDesc(
                MessageTenantType.CLINIC, clinicId)
                .stream()
                .map(message -> new CommunicationHistoryModel(
                        message.getUuid(),
                        "MESSAGING_DASHBOARD",
                        message.getChannel(),
                        message.getStatus().name(),
                        message.getRecipient(),
                        message.getSubject(),
                        "TREATMENT_INVOICE".equals(message.getSourceType())
                                ? "INVOICE_NOTIFICATION"
                                : "TRANSACTIONAL_EMAIL".equals(message.getSourceType())
                                        ? message.getSourceUuid()
                                        : message.getAutomationId() == null ? "MANUAL" : message.getAutomationId(),
                        message.getProviderMessageId(),
                        message.getFailureCode(),
                        message.getCreatedAt()))
                .toList();
        Set<String> dashboardReferences = dashboard.stream()
                .map(CommunicationHistoryModel::providerReference)
                .filter(Objects::nonNull)
                .filter(reference -> !reference.isBlank())
                .collect(java.util.stream.Collectors.toSet());
        var legacy = emailActivities.findTop200ByClinic_IdOrderByCreatedAtDesc(clinicId)
                .stream()
                .filter(activity -> activity.getProviderRequestId() == null
                        || !dashboardReferences.contains(activity.getProviderRequestId()))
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
        return Stream.concat(dashboard.stream(), legacy)
                .sorted(Comparator.comparing(CommunicationHistoryModel::createdAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(200)
                .toList();
    }

    @Transactional(readOnly = true)
    public PaginationModel<CommunicationHistoryModel> historyPage(
            Long clinicId, Integer pageNumber, Integer pageSize) {
        int page = pageNumber == null ? 0 : pageNumber;
        int size = pageSize == null ? 20 : Math.min(100, pageSize);
        if (page < 0 || page > 10_000 || size < 1) {
            throw new CustomException("Invalid pagination parameters", HttpStatus.BAD_REQUEST);
        }
        Page<CommunicationHistoryModel> result = messages
                .findCommunicationHistory(clinicId, PageRequest.of(page, size))
                .map(item -> new CommunicationHistoryModel(
                        item.getId(), item.getSource(), MessageChannel.valueOf(item.getChannel()),
                        item.getStatus(), item.getRecipient(), item.getSubject(), item.getType(),
                        item.getProviderReference(), item.getFailureCode(), item.getCreatedAt()));
        return PaginationModel.<CommunicationHistoryModel>builder()
                .models(result.getContent())
                .pageNumber(result.getNumber())
                .pageSize(result.getSize())
                .totalElements(result.getTotalElements())
                .totalPages(result.getTotalPages())
                .isFirst(result.isFirst())
                .isLast(result.isLast())
                .build();
    }
}
