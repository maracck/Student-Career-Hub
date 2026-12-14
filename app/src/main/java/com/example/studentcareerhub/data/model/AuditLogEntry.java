package com.example.studentcareerhub.data.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Date;

/**
 * Audit log entry for non-status user and admin actions under {@code /auditLogs}.
 * Status transitions are recorded exclusively in {@code statusHistory}.
 */
public class AuditLogEntry {
    @DocumentId
    public String logId;
    public String actorId;
    public String actorRole;
    public String action;
    public String targetType;
    public String targetId;
    public String details;
    @ServerTimestamp
    public Date timestamp;

    public AuditLogEntry() {}

    public AuditLogEntry(
            String actorId,
            String actorRole,
            String action,
            String targetType,
            String targetId,
            String details,
            Date timestamp) {
        this.actorId = actorId;
        this.actorRole = actorRole;
        this.action = action;
        this.targetType = targetType;
        this.targetId = targetId;
        this.details = details;
        this.timestamp = timestamp;
    }
}
