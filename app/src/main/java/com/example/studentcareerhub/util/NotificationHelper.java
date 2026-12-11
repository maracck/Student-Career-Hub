package com.example.studentcareerhub.util;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.ui.common.NotificationsActivity;
import com.google.firebase.messaging.FirebaseMessaging;

/**
 * Helper for creating notification channels, displaying local notifications,
 * and syncing the device FCM token to Firestore.
 */
public final class NotificationHelper {

    public static final String CHANNEL_APPLICATIONS = "channel_applications";
    public static final String CHANNEL_MESSAGES = "channel_messages";
    public static final String CHANNEL_JOBS = "channel_jobs";

    private NotificationHelper() {}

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
