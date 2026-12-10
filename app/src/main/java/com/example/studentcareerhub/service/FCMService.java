package com.example.studentcareerhub.service;

import androidx.annotation.NonNull;

import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.util.NotificationHelper;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.Map;

/**
 * Handles incoming FCM push notifications and token refreshes.
 */
public class FCMService extends FirebaseMessagingService {

    @Override
    public void onNewToken(@NonNull String token) {
        super.onNewToken(token);
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid != null) {
            NotificationHelper.saveTokenToFirestore(uid, token);
        }
    }

    @Override
    public void onMessageReceived(@NonNull RemoteMessage remoteMessage) {
        super.onMessageReceived(remoteMessage);

        String title = null;
        String body = null;
        String type = null;

        if (remoteMessage.getNotification() != null) {
            title = remoteMessage.getNotification().getTitle();
            body = remoteMessage.getNotification().getBody();
        }

        Map<String, String> data = remoteMessage.getData();
        if (data != null && !data.isEmpty()) {
            if (title == null) title = data.get("title");
            if (body == null) body = data.get("body");
            type = data.get("type");
        }

        String channelId = NotificationHelper.CHANNEL_APPLICATIONS;
        if ("NEW_MESSAGE".equals(type)) {
            channelId = NotificationHelper.CHANNEL_MESSAGES;
        } else if ("NEW_JOB".equals(type)) {
            channelId = NotificationHelper.CHANNEL_JOBS;
        }

        NotificationHelper.showNotification(getApplicationContext(), channelId, title, body);
    }
}
