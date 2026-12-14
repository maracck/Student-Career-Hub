package com.example.studentcareerhub.data.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Date;

/**
 * Single source of truth for each application status transition under
 * {@code /applications/{id}/statusHistory}.
 */
public class StatusHistoryEntry {
    @DocumentId
    public String entryId;
    public String applicationId;
    public String actorId;
    public String actorRole;
    public String fromStatus;
    public String toStatus;
    public String reason;
    @ServerTimestamp
    public Date timestamp;

    public StatusHistoryEntry() {}

    public StatusHistoryEntry(
            String applicationId,
            String actorId,
            String actorRole,
            String fromStatus,
            String toStatus,
            String reason,
            Date timestamp) {
        this.applicationId = applicationId;
        this.actorId = actorId;
        this.actorRole = actorRole;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.reason = reason;
        this.timestamp = timestamp;
    }
}
