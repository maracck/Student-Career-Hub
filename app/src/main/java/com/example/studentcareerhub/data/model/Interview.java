package com.example.studentcareerhub.data.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Date;
import java.util.List;

/**
 * Interview round stored under {@code /applications/{id}/interviews}.
 */
public class Interview {

    public static final String MODE_FACE_TO_FACE = "FACE_TO_FACE";
    public static final String MODE_ONLINE = "ONLINE";
    public static final String MODE_PHONE = "PHONE";

    public static final String STATUS_PROPOSED = "PROPOSED";
    public static final String STATUS_CONFIRMED = "CONFIRMED";
    public static final String STATUS_RESCHEDULE_REQUESTED = "RESCHEDULE_REQUESTED";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_CANCELLED = "CANCELLED";
    public static final String STATUS_NO_SHOW = "NO_SHOW";

    public static final int DEFAULT_DURATION_MINUTES = 60;

    @DocumentId
    public String interviewId;
    public int roundNumber = 1;
    public String mode;             // FACE_TO_FACE, ONLINE, PHONE
    public String locationOrLink;
    public String contactPerson;
    public String whatToBring;
    public List<Date> proposedSlots;
    public Date selectedSlot;
    public String status;           // PROPOSED, CONFIRMED, RESCHEDULE_REQUESTED, COMPLETED, CANCELLED, NO_SHOW
    public String privateEmployerFeedback;
    public int durationMinutes = DEFAULT_DURATION_MINUTES;
    public String rescheduleNote;
    public String cancelReason;
    @ServerTimestamp
    public Date createdAt;

    public Interview() {}

    @NonNull
    public static String getModeLabel(@Nullable String mode) {
        if (MODE_FACE_TO_FACE.equals(mode)) {
            return "Face-to-face";
        }
        if (MODE_ONLINE.equals(mode)) {
            return "Online";
        }
        if (MODE_PHONE.equals(mode)) {
            return "Phone";
        }
        return mode != null && !mode.trim().isEmpty() ? mode.trim() : "Interview";
    }

    @NonNull
    public static String getStatusLabel(@Nullable String status) {
        if (status == null) {
            return "Proposed";
        }
        switch (status) {
            case STATUS_PROPOSED:
                return "Awaiting slot selection";
            case STATUS_CONFIRMED:
                return "Confirmed";
            case STATUS_RESCHEDULE_REQUESTED:
                return "Reschedule requested";
            case STATUS_COMPLETED:
                return "Completed";
            case STATUS_CANCELLED:
                return "Cancelled";
            case STATUS_NO_SHOW:
                return "No-show";
            default:
                return status;
        }
    }

    public int getEffectiveDurationMinutes() {
        return durationMinutes > 0 ? durationMinutes : DEFAULT_DURATION_MINUTES;
    }
}
