package com.kittyp.notification;

import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.kittyp.user.dao.UserFcmTokenDao;

@ExtendWith(MockitoExtension.class)
class FcmPushNotificationServiceImplTest {
    @Mock
    private UserFcmTokenDao tokenDao;

    @Test
    void missingFirebaseConfigurationIsBestEffort() {
        new FcmPushNotificationServiceImpl(tokenDao)
                .sendPushNotification("token", "Title", "Body", "/pets/abc");

        verifyNoInteractions(tokenDao);
    }
}
