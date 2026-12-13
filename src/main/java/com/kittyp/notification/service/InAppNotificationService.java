package com.kittyp.notification.service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kittyp.common.exception.CustomException;
import com.kittyp.notification.FcmPushNotificationService;
import com.kittyp.notification.entity.NotificationLog;
import com.kittyp.notification.entity.NotificationPreference;
import com.kittyp.notification.enums.NotificationChannel;
import com.kittyp.notification.enums.NotificationType;
import com.kittyp.notification.model.NotificationDtos.InboxNotification;
import com.kittyp.notification.model.NotificationDtos.InboxPage;
import com.kittyp.notification.model.NotificationDtos.PreferenceModel;
import com.kittyp.notification.model.NotificationDtos.PreferenceRequest;
import com.kittyp.notification.model.NotificationDtos.UnreadCount;
import com.kittyp.notification.repository.NotificationLogRepository;
import com.kittyp.notification.repository.NotificationPreferenceRepository;
import com.kittyp.user.entity.Pet;
import com.kittyp.user.entity.User;
import com.kittyp.user.entity.UserFcmToken;
import com.kittyp.user.repository.PetsRepository;
import com.kittyp.user.repository.UserFcmTokenRepository;
import com.kittyp.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InAppNotificationService {
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };
    private static final int MAX_PAGE_SIZE = 100;

    private final NotificationLogRepository notificationLogRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final UserRepository userRepository;
    private final PetsRepository petsRepository;
    private final UserFcmTokenRepository fcmTokenRepository;
    private final FcmPushNotificationService pushNotificationService;
    private final ObjectMapper objectMapper;

    public InboxPage inbox(String email, int page, int size, boolean unreadOnly) {
        User user = requireUser(email);
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new CustomException("page must be >= 0 and size must be between 1 and " + MAX_PAGE_SIZE,
                    HttpStatus.BAD_REQUEST);
        }
        PageRequest pageable = PageRequest.of(page, size,
                Sort.by(Sort.Order.desc("sentAt"), Sort.Order.desc("id")));
        Page<NotificationLog> result = unreadOnly
                ? notificationLogRepository.findByUser_IdAndReadAtIsNullAndIsActiveTrue(user.getId(), pageable)
                : notificationLogRepository.findByUser_IdAndIsActiveTrue(user.getId(), pageable);
        List<InboxNotification> items = result.getContent().stream().map(this::toInboxItem).toList();
        return new InboxPage(items, result.getNumber(), result.getSize(), result.getTotalElements(),
                result.getTotalPages(), result.isFirst(), result.isLast());
    }

    public UnreadCount unreadCount(String email) {
        User user = requireUser(email);
        return new UnreadCount(notificationLogRepository.countByUser_IdAndReadAtIsNullAndIsActiveTrue(user.getId()));
    }

    @Transactional
    public InboxNotification markRead(String email, Long notificationId) {
        User user = requireUser(email);
        NotificationLog notification = notificationLogRepository
                .findByIdAndUser_IdAndIsActiveTrue(notificationId, user.getId())
                .orElseThrow(() -> new CustomException("Notification not found", HttpStatus.NOT_FOUND));
        if (notification.getReadAt() == null) {
            notification.setReadAt(LocalDateTime.now());
            notification = notificationLogRepository.save(notification);
        }
        return toInboxItem(notification);
    }

    @Transactional
    public UnreadCount markAllRead(String email) {
        User user = requireUser(email);
        notificationLogRepository.markAllRead(user.getId(), LocalDateTime.now());
        return new UnreadCount(0);
    }

    public List<PreferenceModel> preferences(String email) {
        User user = requireUser(email);
        return preferenceRepository.findByUser_IdAndIsActiveTrueOrderByChannelAscTypeAsc(user.getId()).stream()
                .map(this::toPreferenceModel).toList();
    }

    @Transactional
    public List<PreferenceModel> putPreferences(String email, List<PreferenceRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            throw new CustomException("At least one notification preference is required", HttpStatus.BAD_REQUEST);
        }
        User user = requireUser(email);
        Set<String> uniquePreferences = new HashSet<>();
        List<PreferenceUpdate> validated = requests.stream().map(request -> {
            if (request == null || request.channel() == null || request.type() == null || request.enabled() == null) {
                throw new CustomException("Each notification preference is required and must be valid",
                        HttpStatus.BAD_REQUEST);
            }
            String petUuid = StringUtils.hasText(request.petUuid()) ? request.petUuid().trim() : null;
            Pet pet = petUuid == null ? null : requireOwnedPet(user, petUuid);
            String key = request.channel() + "|" + request.type() + "|" + (pet == null ? "" : pet.getId());
            if (!uniquePreferences.add(key)) {
                throw new CustomException("Duplicate notification preference", HttpStatus.BAD_REQUEST);
            }
            return new PreferenceUpdate(request, pet);
        }).toList();

        return validated.stream().map(update -> {
            PreferenceRequest request = update.request();
            NotificationPreference preference = findPreference(
                    user, request.channel(), request.type(), update.pet())
                    .orElseGet(() -> NotificationPreference.builder()
                            .user(user).pet(update.pet()).channel(request.channel())
                            .type(request.type()).build());
            preference.setEnabled(request.enabled());
            preference.setIsActive(true);
            return toPreferenceModel(preferenceRepository.save(preference));
        }).toList();
    }

    @Transactional
    public PreferenceModel putPreference(String email, PreferenceRequest request) {
        return putPreferences(email, List.of(request)).get(0);
    }

    /**
     * Records a user-visible in-app notification and delivers a best-effort data-only push.
     * Logging remains successful even when Firebase or a device is unavailable.
     */
    @Transactional
    public NotificationLog publish(
            User user, Pet pet, NotificationType type, String title, String body, String url,
            Map<String, Object> metadata) {
        boolean inAppEnabled = channelEnabled(user, pet, type, NotificationChannel.IN_APP);
        NotificationLog logEntry = inAppEnabled
                ? audit(user, pet, type, notificationPayload(title, body, url, metadata))
                : null;
        // If an enabled inbox delivery could not be made durable, do not dispatch its push
        // half without an idempotent notification id.
        if (inAppEnabled && logEntry == null) {
            return null;
        }
        if (pushEnabled(user, pet, type)) {
            try {
                List<UserFcmToken> tokens = fcmTokenRepository.findByActiveTrueAndUser(user);
                List<String> values = tokens == null ? List.of() : tokens.stream()
                        .map(UserFcmToken::getToken).filter(StringUtils::hasText).toList();
                if (!values.isEmpty()) {
                    pushNotificationService.sendNotificationToUser(values, fallback(title, defaultTitle(type)),
                            fallback(body, ""), defaultUrl(url),
                            logEntry == null || logEntry.getId() == null ? null : String.valueOf(logEntry.getId()));
                }
            } catch (Exception e) {
                log.warn("Push dispatch failed for user notification {}: {}", type, e.getMessage());
            }
        }
        return logEntry;
    }

    /** Returns an effective global or pet-scoped preference; absent preferences are enabled by default. */
    public boolean channelEnabled(User user, Pet pet, NotificationType type, NotificationChannel channel) {
        if (user == null || user.getId() == null || channel == null) {
            return false;
        }
        if (pet != null && pet.getId() != null) {
            var petPreference = preferenceRepository.findByUser_IdAndChannelAndTypeAndPet_IdAndIsActiveTrue(
                    user.getId(), channel, type, pet.getId());
            if (petPreference.isPresent()) {
                return Boolean.TRUE.equals(petPreference.get().getEnabled());
            }
        }
        return preferenceRepository
                .findByUser_IdAndChannelAndTypeAndPetIsNullAndIsActiveTrue(user.getId(), channel, type)
                .map(value -> Boolean.TRUE.equals(value.getEnabled()))
                .orElse(true);
    }

    /** Records a channel audit without causing a second push. Intended for WhatsApp compatibility. */
    @Transactional
    public NotificationLog audit(User user, Pet pet, NotificationType type, Object payload) {
        if (user == null || user.getId() == null) {
            log.info("Notification audit skipped because no persisted user is linked type={}", type);
            return null;
        }
        try {
            String serialized = payload instanceof String string
                    ? string
                    : objectMapper.writeValueAsString(payload);
            return notificationLogRepository.save(NotificationLog.builder()
                    .user(user).pet(pet).type(type).payload(serialized)
                    .sentAt(LocalDateTime.now()).build());
        } catch (Exception e) {
            log.warn("Failed to persist notification audit type={}: {}", type, e.getMessage());
            return null;
        }
    }

    private boolean pushEnabled(User user, Pet pet, NotificationType type) {
        return channelEnabled(user, pet, type, NotificationChannel.PUSH);
    }

    private User requireUser(String email) {
        if (!StringUtils.hasText(email)) {
            throw new CustomException("Authentication is required", HttpStatus.UNAUTHORIZED);
        }
        return userRepository.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> new CustomException("Authenticated user not found", HttpStatus.UNAUTHORIZED));
    }

    private Pet requireOwnedPet(User user, String petUuid) {
        Pet pet = petsRepository.findOptionalByUuid(petUuid)
                .orElseThrow(() -> new CustomException("Pet not found", HttpStatus.NOT_FOUND));
        boolean owned = (user.getUuid() != null && user.getUuid().equalsIgnoreCase(pet.getParentUserUuid()))
                || user.getPets() != null && user.getPets().stream()
                        .anyMatch(candidate -> pet.getId() != null && pet.getId().equals(candidate.getId()));
        if (!owned) {
            throw new CustomException("Pet not found", HttpStatus.NOT_FOUND);
        }
        return pet;
    }

    private java.util.Optional<NotificationPreference> findPreference(
            User user, NotificationChannel channel, NotificationType type, Pet pet) {
        if (pet == null) {
            return preferenceRepository.findByUser_IdAndChannelAndTypeAndPetIsNullAndIsActiveTrue(
                    user.getId(), channel, type);
        }
        return preferenceRepository.findByUser_IdAndChannelAndTypeAndPet_IdAndIsActiveTrue(
                user.getId(), channel, type, pet.getId());
    }

    private PreferenceModel toPreferenceModel(NotificationPreference preference) {
        return new PreferenceModel(preference.getId(), preference.getChannel(), preference.getType(),
                preference.getPet() == null ? null : preference.getPet().getUuid(),
                Boolean.TRUE.equals(preference.getEnabled()));
    }

    private InboxNotification toInboxItem(NotificationLog notification) {
        Map<String, Object> payload = parsePayload(notification.getPayload());
        String title = text(payload, "title");
        String body = text(payload, "body");
        String url = text(payload, "url");
        Map<String, Object> data = objectMap(payload.get("data"));
        Map<String, Object> metadata = objectMap(payload.get("metadata"));
        if (!StringUtils.hasText(body) && !data.isEmpty()) {
            body = firstText(data, "body", "message", "description");
        }
        if (!StringUtils.hasText(body) && !(payload.isEmpty())) {
            body = null;
        }
        if (!StringUtils.hasText(title) && !data.isEmpty()) {
            title = firstText(data, "title");
        }
        if (!StringUtils.hasText(url) && !data.isEmpty()) {
            url = firstText(data, "url", "deepLink");
        }
        String rawBody = notification.getPayload();
        if (!StringUtils.hasText(body) && StringUtils.hasText(rawBody) && payload.isEmpty()) {
            body = rawBody;
        }
        if (!StringUtils.hasText(body) && !data.isEmpty()) {
            body = describeAudit(data);
        }
        return new InboxNotification(
                notification.getId(), notification.getType(), fallback(title, defaultTitle(notification.getType())),
                fallback(body, ""), defaultUrl(url),
                notification.getPet() == null ? null : notification.getPet().getUuid(),
                notification.getSentAt() == null ? notification.getCreatedAt() : notification.getSentAt(),
                notification.getReadAt(),
                payload.isEmpty() ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(payload)),
                metadata.isEmpty() ? Map.of()
                        : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(metadata)));
    }

    private Map<String, Object> parsePayload(String raw) {
        if (!StringUtils.hasText(raw)) {
            return Map.of();
        }
        try {
            JsonNode node = objectMapper.readTree(raw);
            if (node != null && node.isObject()) {
                return objectMapper.convertValue(node, MAP_TYPE);
            }
        } catch (Exception ignored) {
            // Legacy payloads are plain strings. They remain readable as the body.
        }
        return Map.of();
    }

    private static Map<String, Object> notificationPayload(
            String title, String body, String url, Map<String, Object> metadata) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (StringUtils.hasText(title)) payload.put("title", title.trim());
        if (StringUtils.hasText(body)) payload.put("body", body.trim());
        payload.put("url", defaultUrl(url));
        if (metadata != null && !metadata.isEmpty()) payload.put("metadata", metadata);
        return payload;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> objectMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of();
    }

    private static String text(Map<String, Object> source, String key) {
        Object value = source == null ? null : source.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private static String firstText(Map<String, Object> source, String... keys) {
        for (String key : keys) {
            String value = text(source, key);
            if (StringUtils.hasText(value)) return value;
        }
        return null;
    }

    private static String describeAudit(Map<String, Object> data) {
        String template = text(data, "template");
        String recipient = text(data, "to");
        if (StringUtils.hasText(template)) {
            return StringUtils.hasText(recipient) ? "Sent using template " + template : "Sent template " + template;
        }
        return "Notification sent";
    }

    private static String defaultTitle(NotificationType type) {
        if (type == null) return "KittyP notification";
        return switch (type) {
            case CLINIC_DOCTOR_INVITE_RESPONSE -> "Clinic invitation updated";
            case CLINIC_VISIT_ASSIGNED -> "New patient assigned";
            case BOOKING_CREATED -> "New appointment booked";
            case INVOICE_SENT -> "Invoice sent";
            case VACCINE_REMINDER, VACCINATION_DUE -> "Vaccination reminder";
            case DEWORMING_DUE -> "Deworming reminder";
            case FOOD_REMINDER -> "Feeding reminder";
            case CHECKUP_REMINDER -> "Checkup reminder";
            case APPOINTMENT_REMINDER -> "Appointment reminder";
            case ORDER_STATUS_CHANGE -> "Order updated";
            case NEW_MESSAGE -> "New message";
            case PROMO_OFFER -> "Special offer";
            case WEEKLY_DIGEST -> "Your weekly update";
            case MISSED_NUTRITION_LOG -> "Nutrition reminder";
            case CLINIC_VACCINATION_DUE_DIGEST -> "Clinic vaccination digest";
            case CLINIC_INVENTORY_EXPIRY_DIGEST -> "Inventory expiry digest";
            case CLINIC_INVENTORY_LOW_STOCK_DIGEST -> "Inventory low-stock digest";
        };
    }

    private static String defaultUrl(String url) {
        return StringUtils.hasText(url) ? url.trim() : "/notifications";
    }

    private static String fallback(String value, String defaultValue) {
        return StringUtils.hasText(value) ? value.trim() : defaultValue;
    }

    private record PreferenceUpdate(PreferenceRequest request, Pet pet) {
    }
}
