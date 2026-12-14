package com.example.studentcareerhub.util;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.ui.common.NotificationsActivity;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.WriteBatch;
import com.google.firebase.messaging.FirebaseMessaging;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * Helper for creating notification channels, displaying local notifications,
 * syncing the device FCM token, and dispatching in-app {@code /notifications} records.
 */
public final class NotificationHelper {

    public static final String CHANNEL_APPLICATIONS = "channel_applications";
    public static final String CHANNEL_MESSAGES = "channel_messages";
    public static final String CHANNEL_JOBS = "channel_jobs";

    public static final String TYPE_STATUS_CHANGE = "STATUS_CHANGE";
    public static final String TYPE_NEW_APPLICATION = "NEW_APPLICATION";
    public static final String TYPE_UPDATE_REQUEST = "UPDATE_REQUEST";
    public static final String TYPE_NEW_MESSAGE = "NEW_MESSAGE";
    public static final String TYPE_NEW_JOB = "NEW_JOB";
    public static final String TYPE_JOB_NOTICE = "JOB_NOTICE";

    private NotificationHelper() {}

    /**
     * Dispatches an in-app notification document to {@code /notifications}.
     */
    @NonNull
    public static Task<DocumentReference> send(
            @Nullable String recipientUserId,
            @NonNull String type,
            @NonNull String title,
            @NonNull String body) {
        return send(recipientUserId, type, title, body, null);
    }

    /**
     * Dispatches an in-app notification document with structured metadata to {@code /notifications}.
     */
    @NonNull
    public static Task<DocumentReference> send(
            @Nullable String recipientUserId,
            @NonNull String type,
            @NonNull String title,
            @NonNull String body,
            @Nullable Map<String, Object> data) {
        if (TextUtils.isEmpty(recipientUserId)) {
            return Tasks.forException(new IllegalArgumentException("recipientUserId is required."));
        }
        Map<String, Object> payload = buildNotificationPayload(recipientUserId, type, title, body, data);
        return FirestoreHelper.getInstance().notificationsCol().add(payload);
    }

    /**
     * Appends an in-app notification creation to an existing Firestore {@link WriteBatch}.
     */
    @Nullable
    public static DocumentReference addToBatch(
            @NonNull WriteBatch batch,
            @Nullable String recipientUserId,
            @NonNull String type,
            @NonNull String title,
            @NonNull String body,
            @Nullable Map<String, Object> data) {
        if (TextUtils.isEmpty(recipientUserId)) {
            return null;
        }
        DocumentReference notificationRef = FirestoreHelper.getInstance().notificationsCol().document();
        batch.set(notificationRef, buildNotificationPayload(recipientUserId, type, title, body, data));
        return notificationRef;
    }

    @NonNull
    private static Map<String, Object> buildNotificationPayload(
            @NonNull String recipientUserId,
            @NonNull String type,
            @NonNull String title,
            @NonNull String body,
            @Nullable Map<String, Object> data) {
        Map<String, Object> notification = new HashMap<>();
        notification.put("userId", recipientUserId);
        notification.put("type", type);
        notification.put("title", title);
        notification.put("body", body);
        notification.put("read", false);
        notification.put("createdAt", new Date());
        if (data != null && !data.isEmpty()) {
            notification.put("data", new HashMap<>(data));
        }
        return notification;
    }

    public static void createChannels(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = context.getSystemService(NotificationManager.class);
            if (nm == null) return;

            NotificationChannel apps = new NotificationChannel(
                    CHANNEL_APPLICATIONS, "Application Updates", NotificationManager.IMPORTANCE_HIGH);
            apps.setDescription("Status updates on your job applications");

            NotificationChannel msgs = new NotificationChannel(
                    CHANNEL_MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH);
            msgs.setDescription("New chat messages from employers and students");

            NotificationChannel jobs = new NotificationChannel(
                    CHANNEL_JOBS, "Matching Jobs", NotificationManager.IMPORTANCE_DEFAULT);
            jobs.setDescription("New job postings matching your schedule");

            nm.createNotificationChannel(apps);
            nm.createNotificationChannel(msgs);
            nm.createNotificationChannel(jobs);
        }
    }

    public static void showNotification(Context context, String channelId, String title, String body) {
        createChannels(context);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        Intent intent = new Intent(context, NotificationsActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                (int) System.currentTimeMillis(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_notifications)
                .setContentTitle(title != null ? title : context.getString(R.string.app_name))
                .setContentText(body != null ? body : "")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent);

        NotificationManagerCompat.from(context)
                .notify((int) (System.currentTimeMillis() & 0x7fffffff), builder.build());
    }

    /**
     * Fetches the current FCM registration token and persists it to /users/{uid}/fcmToken.
     */
    public static void syncFcmToken() {
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid == null) return;

        FirebaseMessaging.getInstance().getToken()
                .addOnSuccessListener(token -> saveTokenToFirestore(uid, token));
    }

    public static void saveTokenToFirestore(String uid, String token) {
        if (uid == null || token == null || token.isEmpty()) return;
        FirestoreHelper.getInstance().userDoc(uid).update("fcmToken", token);
    }
}
