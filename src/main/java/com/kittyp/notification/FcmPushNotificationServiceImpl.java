package com.kittyp.notification;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Message;
import com.google.firebase.FirebaseApp;
import com.kittyp.common.constants.AppConstant;
import com.kittyp.user.dao.UserFcmTokenDao;

import lombok.RequiredArgsConstructor;  

@Service
@RequiredArgsConstructor
public class FcmPushNotificationServiceImpl implements FcmPushNotificationService {

    private static final Logger log = LoggerFactory.getLogger(FcmPushNotificationServiceImpl.class);
    private final UserFcmTokenDao fcmTokenDao;

    /**
     * Sends a push notification to a single device using FCM token
     *
     * @param fcmToken The device FCM token
     * @param title    Notification title
     * @param body     Notification body
     */
    @Override
    public void sendPushNotification(String fcmToken, String title, String body, String url) {
        if (fcmToken == null || fcmToken.isBlank()) {
            return;
        }
        if (FirebaseApp.getApps().isEmpty()) {
            log.debug("Firebase is unavailable; skipping push delivery");
            return;
        }
        try {
            Map<String, String> data = new HashMap<>();
            data.put("title", title == null ? "KittyP notification" : title);
            data.put("body", body == null ? "" : body);
            data.put("url", url == null || url.isBlank() ? "/notifications" : url);
            data.put("click_action", "FLUTTER_NOTIFICATION_CLICK");
            data.put("icon", AppConstant.KITTYP_PUSH_NOTIFICATION_LOGO);

            // Data-only delivery avoids browser/OS auto-display plus a service-worker display duplicate.
            Message message = Message.builder()
                    .setToken(fcmToken)
                    .putAllData(data)
                    .build();

            String response = FirebaseMessaging.getInstance().send(message);
            log.info("Push notification sent successfully: {}", response);

        } catch (FirebaseMessagingException e) {
            handleMessagingFailure(e, fcmToken);
            // Prevent 500 by not rethrowing
        } catch (Exception e) {
            log.error("Unexpected error while sending FCM push notification: {}", e.getMessage(), e);
        }
    }

    @Override
    public void sendNotificationToUser(List<String> fcmTokens, String title, String body, String url) {
        sendNotificationToUser(fcmTokens, title, body, url, null);
    }

    @Override
    public void sendNotificationToUser(
            List<String> fcmTokens, String title, String body, String url, String notificationId) {
        if (fcmTokens == null) {
            return;
        }
        for (String token : fcmTokens) {
            sendPushNotification(token, title, body, url, notificationId);
        }
    }

    private void sendPushNotification(
            String fcmToken, String title, String body, String url, String notificationId) {
        if (notificationId == null || notificationId.isBlank()) {
            sendPushNotification(fcmToken, title, body, url);
            return;
        }
        sendPushNotificationWithData(fcmToken, title, body, url, notificationId);
    }

    private void sendPushNotificationWithData(
            String fcmToken, String title, String body, String url, String notificationId) {
        if (fcmToken == null || fcmToken.isBlank() || FirebaseApp.getApps().isEmpty()) {
            return;
        }
        try {
            Message message = Message.builder()
                    .setToken(fcmToken)
                    .putAllData(pushData(title, body, url, notificationId))
                    .build();
            FirebaseMessaging.getInstance().send(message);
        } catch (FirebaseMessagingException e) {
            handleMessagingFailure(e, fcmToken);
        } catch (Exception e) {
            log.error("Unexpected error while sending FCM push notification: {}", e.getMessage(), e);
        }
    }

    private static Map<String, String> pushData(
            String title, String body, String url, String notificationId) {
        Map<String, String> data = new HashMap<>();
        data.put("title", title == null ? "KittyP notification" : title);
        data.put("body", body == null ? "" : body);
        data.put("url", url == null || url.isBlank() ? "/notifications" : url);
        data.put("click_action", "FLUTTER_NOTIFICATION_CLICK");
        data.put("icon", AppConstant.KITTYP_PUSH_NOTIFICATION_LOGO);
        if (notificationId != null && !notificationId.isBlank()) {
            data.put("notificationId", notificationId);
        }
        return data;
    }

    private void handleMessagingFailure(FirebaseMessagingException e, String fcmToken) {
        MessagingErrorCode code = e.getMessagingErrorCode();
        if (code == MessagingErrorCode.UNREGISTERED || code == MessagingErrorCode.INVALID_ARGUMENT) {
            log.warn("Invalid FCM token detected (code={}), removing", code);
            try {
                fcmTokenDao.deleteByToken(fcmToken);
            } catch (Exception cleanupError) {
                log.warn("Could not remove invalid FCM token: {}", cleanupError.getMessage());
            }
        } else {
            log.warn("Error sending FCM push notification code={}: {}", code, e.getMessage());
        }
    }
}
