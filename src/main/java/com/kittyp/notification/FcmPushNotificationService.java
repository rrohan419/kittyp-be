package com.kittyp.notification;

import java.util.List;

public interface FcmPushNotificationService {
    default void sendPushNotification(String fcmToken, String title, String body) {
        sendPushNotification(fcmToken, title, body, "/notifications");
    }

    void sendPushNotification(String fcmToken, String title, String body, String url);

    default void sendNotificationToUser(List<String> fcmTokens, String title, String body) {
        sendNotificationToUser(fcmTokens, title, body, "/notifications");
    }

    void sendNotificationToUser(List<String> fcmTokens, String title, String body, String url);

    default void sendNotificationToUser(
            List<String> fcmTokens, String title, String body, String url, String notificationId) {
        sendNotificationToUser(fcmTokens, title, body, url);
    }
}
