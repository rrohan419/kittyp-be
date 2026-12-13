package com.kittyp.notification.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kittyp.common.exception.CustomException;
import com.kittyp.notification.FcmPushNotificationService;
import com.kittyp.notification.entity.NotificationLog;
import com.kittyp.notification.entity.NotificationPreference;
import com.kittyp.notification.enums.NotificationChannel;
import com.kittyp.notification.enums.NotificationType;
import com.kittyp.notification.model.NotificationDtos.InboxNotification;
import com.kittyp.notification.model.NotificationDtos.PreferenceRequest;
import com.kittyp.notification.repository.NotificationLogRepository;
import com.kittyp.notification.repository.NotificationPreferenceRepository;
import com.kittyp.user.entity.Pet;
import com.kittyp.user.entity.User;
import com.kittyp.user.entity.UserFcmToken;
import com.kittyp.user.repository.PetsRepository;
import com.kittyp.user.repository.UserFcmTokenRepository;
import com.kittyp.user.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class InAppNotificationServiceTest {
    @Mock private NotificationLogRepository logRepository;
    @Mock private NotificationPreferenceRepository preferenceRepository;
    @Mock private UserRepository userRepository;
    @Mock private PetsRepository petsRepository;
    @Mock private UserFcmTokenRepository tokenRepository;
    @Mock private FcmPushNotificationService pushService;

    @InjectMocks
    private InAppNotificationService service;

    private User user;

    @BeforeEach
    void setUp() {
        org.springframework.test.util.ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());
        user = User.builder().uuid("user-1").email("owner@example.com").password("secret").build();
        user.setId(7L);
        lenient().when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
    }

    @Test
    void inboxDerivesFieldsFromStructuredAndLegacyPayloads() {
        NotificationLog structured = NotificationLog.builder()
                .user(user).type(NotificationType.BOOKING_CREATED)
                .payload("""
                        {"title":"Appointment booked","body":"Your visit is confirmed","url":"/visits/12","metadata":{"source":"booking"}}
                        """)
                .sentAt(LocalDateTime.of(2026, 2, 3, 10, 0)).build();
        structured.setId(11L);
        NotificationLog legacy = NotificationLog.builder()
                .user(user).type(NotificationType.NEW_MESSAGE).payload("A new message arrived").build();
        legacy.setId(12L);
        when(logRepository.findByUser_IdAndIsActiveTrue(eq(7L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(structured, legacy)));

        List<InboxNotification> items = service.inbox("owner@example.com", 0, 20, false).content();

        assertEquals("Appointment booked", items.get(0).title());
        assertEquals("/visits/12", items.get(0).url());
        assertEquals("booking", items.get(0).metadata().get("source"));
        assertEquals("A new message arrived", items.get(1).body());
        assertEquals("New message", items.get(1).title());
    }

    @Test
    void markReadUsesAuthenticatedOwnerScope() {
        when(logRepository.findByIdAndUser_IdAndIsActiveTrue(99L, 7L)).thenReturn(Optional.empty());

        CustomException error = assertThrows(CustomException.class,
                () -> service.markRead("owner@example.com", 99L));

        assertEquals(HttpStatus.NOT_FOUND, error.getHttpStatus());
        verify(logRepository, never()).save(any());
    }

    @Test
    void petPreferenceRejectsPetOutsideAuthenticatedUser() {
        Pet pet = Pet.builder().uuid("pet-1").build();
        pet.setId(22L);
        pet.setParentUserUuid("another-user");
        when(petsRepository.findOptionalByUuid("pet-1")).thenReturn(Optional.of(pet));

        CustomException error = assertThrows(CustomException.class,
                () -> service.putPreference("owner@example.com",
                        new PreferenceRequest(NotificationChannel.PUSH,
                                NotificationType.VACCINE_REMINDER, "pet-1", false)));

        assertEquals(HttpStatus.NOT_FOUND, error.getHttpStatus());
        verify(preferenceRepository, never()).save(any());
    }

    @Test
    void petPreferenceIsScopedAndUpdated() {
        Pet pet = Pet.builder().uuid("pet-1").build();
        pet.setId(22L);
        pet.setParentUserUuid("user-1");
        NotificationPreference saved = NotificationPreference.builder()
                .user(user).pet(pet).channel(NotificationChannel.PUSH)
                .type(NotificationType.VACCINE_REMINDER).enabled(false).build();
        saved.setId(30L);
        when(petsRepository.findOptionalByUuid("pet-1")).thenReturn(Optional.of(pet));
        when(preferenceRepository.findByUser_IdAndChannelAndTypeAndPet_IdAndIsActiveTrue(
                7L, NotificationChannel.PUSH, NotificationType.VACCINE_REMINDER, 22L))
                .thenReturn(Optional.empty());
        when(preferenceRepository.save(any(NotificationPreference.class))).thenReturn(saved);

        var model = service.putPreference("owner@example.com",
                new PreferenceRequest(NotificationChannel.PUSH,
                        NotificationType.VACCINE_REMINDER, "pet-1", false));

        assertEquals(30L, model.id());
        assertEquals("pet-1", model.petUuid());
        assertEquals(false, model.enabled());
    }

    @Test
    void auditDoesNotPersistWithoutUser() {
        assertNull(service.audit(null, null, NotificationType.NEW_MESSAGE, Map.of("body", "hello")));
        verify(logRepository, never()).save(any());
    }

    @Test
    void publishSendsDeepLinkOnlyToActiveTokensAndHonorsPreference() {
        NotificationLog stored = NotificationLog.builder()
                .user(user).type(NotificationType.NEW_MESSAGE)
                .payload("{\"body\":\"hello\"}").sentAt(LocalDateTime.now()).build();
        stored.setId(40L);
        when(logRepository.save(any(NotificationLog.class))).thenReturn(stored);
        when(preferenceRepository.findByUser_IdAndChannelAndTypeAndPetIsNullAndIsActiveTrue(
                7L, NotificationChannel.IN_APP, NotificationType.NEW_MESSAGE))
                .thenReturn(Optional.empty());
        when(preferenceRepository.findByUser_IdAndChannelAndTypeAndPetIsNullAndIsActiveTrue(
                7L, NotificationChannel.PUSH, NotificationType.NEW_MESSAGE))
                .thenReturn(Optional.empty());
        UserFcmToken active = UserFcmToken.builder().user(user).token("active-token").active(true).build();
        when(tokenRepository.findByActiveTrueAndUser(user)).thenReturn(List.of(active));

        service.publish(user, null, NotificationType.NEW_MESSAGE,
                "New message", "hello", "/messages/thread-1", Map.of("thread", "thread-1"));

        verify(tokenRepository).findByActiveTrueAndUser(user);
        verify(pushService).sendNotificationToUser(
                List.of("active-token"), "New message", "hello", "/messages/thread-1", "40");
    }

    @Test
    void publishCanPushWithoutWritingWhenInAppIsDisabled() {
        NotificationPreference inAppPreference = NotificationPreference.builder()
                .user(user).channel(NotificationChannel.IN_APP).type(NotificationType.NEW_MESSAGE)
                .enabled(false).build();
        when(preferenceRepository.findByUser_IdAndChannelAndTypeAndPetIsNullAndIsActiveTrue(
                7L, NotificationChannel.IN_APP, NotificationType.NEW_MESSAGE))
                .thenReturn(Optional.of(inAppPreference));
        when(preferenceRepository.findByUser_IdAndChannelAndTypeAndPetIsNullAndIsActiveTrue(
                7L, NotificationChannel.PUSH, NotificationType.NEW_MESSAGE))
                .thenReturn(Optional.empty());
        UserFcmToken active = UserFcmToken.builder().user(user).token("active-token").active(true).build();
        when(tokenRepository.findByActiveTrueAndUser(user)).thenReturn(List.of(active));

        assertNull(service.publish(user, null, NotificationType.NEW_MESSAGE,
                "New message", "hello", "/messages/thread-1", Map.of()));

        verify(logRepository, never()).save(any());
        verify(pushService).sendNotificationToUser(
                List.of("active-token"), "New message", "hello", "/messages/thread-1", null);
    }
}
