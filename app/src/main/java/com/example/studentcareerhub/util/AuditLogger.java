package com.example.studentcareerhub.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.model.AuditLogEntry;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.WriteBatch;

import java.util.Date;

/**
 * Shared audit logger for all key user and admin actions EXCEPT application status changes
 * (status transitions are recorded once in {@code /applications/{id}/statusHistory}).
 */
public final class AuditLogger {

    private AuditLogger() {}

    /**
     * Records a standalone audit log entry under {@code /auditLogs}.
     */
    @NonNull
    public static Task<DocumentReference> log(
            @Nullable String actorId,
            @Nullable String actorRole,
            @NonNull String action,
            @NonNull String targetType,
            @Nullable String targetId,
            @Nullable String details) {
        AuditLogEntry entry = buildEntry(actorId, actorRole, action, targetType, targetId, details);
        return FirestoreHelper.getInstance().auditLogsCol().add(entry);
    }

    /**
     * Adds an audit log write into an existing Firestore {@link WriteBatch}.
     */
    @NonNull
    public static DocumentReference addToBatch(
            @NonNull WriteBatch batch,
            @Nullable String actorId,
            @Nullable String actorRole,
            @NonNull String action,
            @NonNull String targetType,
            @Nullable String targetId,
            @Nullable String details) {
        DocumentReference logRef = FirestoreHelper.getInstance().auditLogsCol().document();
        AuditLogEntry entry = buildEntry(actorId, actorRole, action, targetType, targetId, details);
        batch.set(logRef, entry);
        return logRef;
    }

    @NonNull
    private static AuditLogEntry buildEntry(
            @Nullable String actorId,
            @Nullable String actorRole,
            @NonNull String action,
            @NonNull String targetType,
            @Nullable String targetId,
            @Nullable String details) {
        String resolvedActorId = actorId != null ? actorId : AuthHelper.getCurrentUid();
        return new AuditLogEntry(
                resolvedActorId != null ? resolvedActorId : "",
                actorRole != null ? actorRole : "",
                action,
                targetType,
                targetId != null ? targetId : "",
                details != null ? details : "",
                new Date());
    }
}
