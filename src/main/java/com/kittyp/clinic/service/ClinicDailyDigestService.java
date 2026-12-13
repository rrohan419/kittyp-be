package com.kittyp.clinic.service;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.kittyp.clinic.entity.Clinic;
import com.kittyp.clinic.entity.ClinicDoctor;
import com.kittyp.clinic.entity.ClinicInventoryBatch;
import com.kittyp.clinic.entity.ClinicInventoryItem;
import com.kittyp.clinic.repository.ClinicDoctorRepository;
import com.kittyp.clinic.repository.ClinicInventoryBatchRepository;
import com.kittyp.clinic.repository.ClinicInventoryItemRepository;
import com.kittyp.clinic.repository.ClinicRepository;
import com.kittyp.notification.enums.NotificationType;
import com.kittyp.user.entity.User;
import com.kittyp.vaccine.entity.PetVaccineSchedule;
import com.kittyp.vaccine.repository.PetVaccineScheduleRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Produces clinic-scoped operational digests without touching the existing owner
 * vaccination-reminder lifecycle or its reminderSent timestamps.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClinicDailyDigestService {
    private static final int VACCINE_WINDOW_DAYS = 7;
    private static final int EXPIRY_WINDOW_DAYS = 30;
    private static final int METADATA_ITEM_LIMIT = 50;
    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Kolkata");

    private final ClinicRepository clinicRepository;
    private final ClinicDoctorRepository clinicDoctorRepository;
    private final PetVaccineScheduleRepository vaccineRepository;
    private final ClinicInventoryItemRepository itemRepository;
    private final ClinicInventoryBatchRepository batchRepository;
    private final ClinicInventoryStockSupport stockSupport;
    private final ClinicDigestDeliveryService deliveryService;

    @Transactional(readOnly = true)
    public int processDailyDigests() {
        return processDailyDigests(Instant.now());
    }

    @Transactional(readOnly = true)
    public int processDailyDigests(Instant now) {
        int delivered = 0;
        for (Clinic clinic : clinicRepository.findByIsActiveTrue()) {
            if (!activeClinic(clinic)) {
                continue;
            }
            LocalDate today = LocalDate.ofInstant(now, clinicZone(clinic));
            try {
                List<ClinicDoctor> activeDoctors = clinicDoctorRepository
                        .findByClinic_IdAndIsActiveTrue(clinic.getId()).stream()
                        .filter(this::activeDoctor)
                        .toList();

                delivered += deliverVaccineDigests(clinic, today, activeDoctors);
                delivered += deliverInventoryDigests(clinic, today, activeDoctors);
            } catch (RuntimeException e) {
                log.error("Clinic digest generation failed clinic={} localDate={}",
                        clinic.getUuid(), today, e);
            }
        }
        return delivered;
    }

    private int deliverVaccineDigests(Clinic clinic, LocalDate today, List<ClinicDoctor> doctors) {
        List<PetVaccineSchedule> schedules = vaccineRepository
                .findClinicDigestDue(clinic.getId(), today.plusDays(VACCINE_WINDOW_DAYS)).stream()
                .filter(schedule -> schedule.getPet() != null && schedule.getDueDate() != null)
                .toList();
        if (schedules.isEmpty() || doctors.isEmpty()) {
            return 0;
        }

        Set<String> patientUuids = schedules.stream().map(PetVaccineSchedule::getPet)
                .filter(Objects::nonNull).map(pet -> pet.getUuid()).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        long overdue = schedules.stream().filter(schedule -> schedule.getDueDate().isBefore(today)).count();
        long dueToday = schedules.stream().filter(schedule -> schedule.getDueDate().isEqual(today)).count();
        long upcoming = schedules.size() - overdue - dueToday;
        List<Map<String, Object>> findings = schedules.stream().limit(METADATA_ITEM_LIMIT)
                .map(schedule -> vaccineFinding(schedule, today)).toList();
        Map<String, Object> metadata = baseMetadata(clinic, today);
        metadata.put("patientCount", patientUuids.size());
        metadata.put("scheduleCount", schedules.size());
        metadata.put("overdueCount", overdue);
        metadata.put("dueTodayCount", dueToday);
        metadata.put("next7DaysCount", upcoming);
        metadata.put("items", findings);
        metadata.put("omittedItemCount", Math.max(0, schedules.size() - findings.size()));

        String title = patientUuids.size() == 1 ? "1 patient needs vaccination attention"
                : patientUuids.size() + " patients need vaccination attention";
        String body = clinic.getName() + ": " + overdue + " overdue, " + dueToday
                + " due today, and " + upcoming + " due in the next 7 days.";

        int delivered = 0;
        for (User recipient : uniqueUsers(doctors, false)) {
            delivered += deliverSafely(recipient, clinic, today,
                    NotificationType.CLINIC_VACCINATION_DUE_DIGEST,
                    title, body, "/doctor/patients", metadata);
        }
        return delivered;
    }

    private int deliverInventoryDigests(Clinic clinic, LocalDate today, List<ClinicDoctor> doctors) {
        int delivered = 0;
        Map<Long, Recipient> recipients = inventoryRecipients(clinic, doctors);
        if (recipients.isEmpty()) {
            return 0;
        }

        List<ClinicInventoryBatch> expiring = batchRepository.findExpiringForDailyDigest(
                clinic.getId(), today, today.plusDays(EXPIRY_WINDOW_DAYS));
        if (!expiring.isEmpty()) {
            List<Map<String, Object>> findings = expiring.stream().limit(METADATA_ITEM_LIMIT)
                    .map(batch -> expiringFinding(batch, today)).toList();
            Map<String, Object> metadata = baseMetadata(clinic, today);
            metadata.put("windowDays", EXPIRY_WINDOW_DAYS);
            metadata.put("batchCount", expiring.size());
            metadata.put("quantity", expiring.stream().mapToInt(ClinicInventoryStockSupport::qty).sum());
            metadata.put("items", findings);
            metadata.put("omittedItemCount", Math.max(0, expiring.size() - findings.size()));
            for (Recipient recipient : recipients.values()) {
                delivered += deliverSafely(recipient.user(), clinic, today,
                        NotificationType.CLINIC_INVENTORY_EXPIRY_DIGEST,
                        expiring.size() + " inventory batch" + (expiring.size() == 1 ? "" : "es") + " expiring soon",
                        clinic.getName() + " has " + expiring.size()
                                + " reviewed batch" + (expiring.size() == 1 ? "" : "es")
                                + " expiring within 30 days.",
                        recipient.url(), metadata);
            }
        }

        List<LowStockMatch> lowStock = lowStockItems(clinic, today);
        if (!lowStock.isEmpty()) {
            List<Map<String, Object>> findings = lowStock.stream().limit(METADATA_ITEM_LIMIT)
                    .map(this::lowStockFinding).toList();
            Map<String, Object> metadata = baseMetadata(clinic, today);
            metadata.put("itemCount", lowStock.size());
            metadata.put("items", findings);
            metadata.put("omittedItemCount", Math.max(0, lowStock.size() - findings.size()));
            for (Recipient recipient : recipients.values()) {
                delivered += deliverSafely(recipient.user(), clinic, today,
                        NotificationType.CLINIC_INVENTORY_LOW_STOCK_DIGEST,
                        lowStock.size() + " inventory item" + (lowStock.size() == 1 ? "" : "s") + " running low",
                        clinic.getName() + " has " + lowStock.size()
                                + " active item" + (lowStock.size() == 1 ? "" : "s")
                                + " at or below reorder level after reservations.",
                        recipient.url(), metadata);
            }
        }
        return delivered;
    }

    private List<LowStockMatch> lowStockItems(Clinic clinic, LocalDate today) {
        List<LowStockMatch> matches = new ArrayList<>();
        for (ClinicInventoryItem item : itemRepository.findByClinic_IdAndIsActiveTrue(clinic.getId())) {
            List<ClinicInventoryBatch> batches = stockSupport.batches(item);
            ClinicInventoryStockSupport.ItemStock stock = stockSupport.summarize(item, batches, today);
            if (stock.available() <= nullSafe(item.getReorderLevel())) {
                matches.add(new LowStockMatch(item, stock));
            }
        }
        matches.sort(Comparator.comparing(match -> match.item().getName(),
                Comparator.nullsLast(String::compareToIgnoreCase)));
        return matches;
    }

    private Map<String, Object> lowStockFinding(LowStockMatch match) {
        ClinicInventoryItem item = match.item();
        ClinicInventoryStockSupport.ItemStock stock = match.stock();
        Map<String, Object> finding = new LinkedHashMap<>();
        finding.put("itemUuid", item.getUuid());
        finding.put("itemName", item.getName());
        finding.put("category", item.getCategory());
        finding.put("physicalQuantity", stock.physical());
        finding.put("availableQuantity", stock.available());
        finding.put("reorderLevel", nullSafe(item.getReorderLevel()));
        finding.put("unit", item.getUnit());
        return finding;
    }

    private Map<Long, Recipient> inventoryRecipients(Clinic clinic, List<ClinicDoctor> doctors) {
        Map<Long, Recipient> recipients = new LinkedHashMap<>();
        if (activeUser(clinic.getOwner())) {
            recipients.put(clinic.getOwner().getId(), new Recipient(clinic.getOwner(), "/clinic/inventory"));
        }
        for (ClinicDoctor doctor : doctors) {
            if (doctor.isCanEditInventory()) {
                recipients.putIfAbsent(doctor.getDoctor().getUser().getId(),
                        new Recipient(doctor.getDoctor().getUser(), "/doctor/inventory"));
            }
        }
        return recipients;
    }

    private List<User> uniqueUsers(List<ClinicDoctor> doctors, boolean requireInventoryAccess) {
        Map<Long, User> users = new LinkedHashMap<>();
        for (ClinicDoctor doctor : doctors) {
            if (!requireInventoryAccess || doctor.isCanEditInventory()) {
                users.putIfAbsent(doctor.getDoctor().getUser().getId(), doctor.getDoctor().getUser());
            }
        }
        return new ArrayList<>(users.values());
    }

    private int deliverSafely(User user, Clinic clinic, LocalDate today, NotificationType type,
            String title, String body, String url, Map<String, Object> metadata) {
        try {
            return deliveryService.deliver(user, clinic, today, type, title, body, url, metadata) ? 1 : 0;
        } catch (RuntimeException e) {
            // This includes a database uniqueness loss from another scheduler instance.
            log.warn("Clinic digest not delivered user={} clinic={} type={} date={}: {}",
                    user.getId(), clinic.getId(), type, today, e.getMessage());
            return 0;
        }
    }

    private Map<String, Object> vaccineFinding(PetVaccineSchedule schedule, LocalDate today) {
        String status = schedule.getDueDate().isBefore(today) ? "OVERDUE"
                : schedule.getDueDate().isEqual(today) ? "DUE_TODAY" : "DUE_SOON";
        Map<String, Object> finding = new LinkedHashMap<>();
        finding.put("petUuid", schedule.getPet() == null ? null : schedule.getPet().getUuid());
        finding.put("petName", schedule.getPet() == null ? null : schedule.getPet().getName());
        finding.put("vaccineName", schedule.getVaccine() == null ? null : schedule.getVaccine().getName());
        finding.put("dueDate", schedule.getDueDate().toString());
        finding.put("status", status);
        return finding;
    }

    private Map<String, Object> expiringFinding(ClinicInventoryBatch batch, LocalDate today) {
        Map<String, Object> finding = new LinkedHashMap<>();
        finding.put("itemUuid", batch.getItem().getUuid());
        finding.put("itemName", batch.getItem().getName());
        finding.put("batchUuid", batch.getUuid());
        finding.put("batchNumber", batch.getBatchNumber());
        finding.put("expiryDate", batch.getExpiryDate().toString());
        finding.put("daysToExpiry", ClinicInventoryStockSupport.daysToExpiry(batch, today));
        finding.put("quantityOnHand", ClinicInventoryStockSupport.qty(batch));
        return finding;
    }

    private Map<String, Object> baseMetadata(Clinic clinic, LocalDate today) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("clinicUuid", clinic.getUuid());
        metadata.put("clinicName", clinic.getName());
        metadata.put("digestDate", today.toString());
        metadata.put("timezone", clinicZone(clinic).getId());
        return metadata;
    }

    private boolean activeClinic(Clinic clinic) {
        return clinic != null && Boolean.TRUE.equals(clinic.getIsActive());
    }

    private boolean activeDoctor(ClinicDoctor membership) {
        return membership != null && Boolean.TRUE.equals(membership.getIsActive())
                && membership.getDoctor() != null
                && Boolean.TRUE.equals(membership.getDoctor().getIsActive())
                && activeUser(membership.getDoctor().getUser());
    }

    private boolean activeUser(User user) {
        return user != null && user.getId() != null && Boolean.TRUE.equals(user.getIsActive()) && user.isEnabled();
    }

    private ZoneId clinicZone(Clinic clinic) {
        if (clinic.getTimezone() == null || clinic.getTimezone().isBlank()) {
            return DEFAULT_ZONE;
        }
        try {
            return ZoneId.of(clinic.getTimezone().trim());
        } catch (DateTimeException e) {
            log.warn("Clinic {} has invalid timezone {}; using {}", clinic.getUuid(), clinic.getTimezone(), DEFAULT_ZONE);
            return DEFAULT_ZONE;
        }
    }

    private static int nullSafe(Integer value) {
        return value == null ? 0 : value;
    }

    private record Recipient(User user, String url) {
    }

    private record LowStockMatch(ClinicInventoryItem item, ClinicInventoryStockSupport.ItemStock stock) {
    }
}
