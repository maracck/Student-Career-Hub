package com.example.studentcareerhub.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.service.ApplicationService;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * Atomic Firestore transaction helper for {@code Job.slotsFilled} so concurrent taps cannot
 * over-hire past {@code slotsNeeded} or miscount slot reopenings.
 */
public final class SlotTransactionHelper {

    public interface SlotCallback {
        void onSuccess(int updatedSlotsFilled, @NonNull String updatedJobState);
        void onError(@NonNull Exception exception);
    }

    private SlotTransactionHelper() {}

    /**
     * Delegates atomic hire confirmation ({@code OFFER_ACCEPTED -> HIRED}) and slot increment to
     * {@link ApplicationService#confirmHireWithSlotIncrement}.
     */
    public static void confirmHireWithSlotIncrement(
            @NonNull String jobId,
            @NonNull String applicationId,
            @NonNull String employerId,
            @Nullable String reason,
            @Nullable SlotCallback callback) {
        ApplicationService.getInstance().confirmHireWithSlotIncrement(
                jobId, applicationId, employerId, reason, null, callback);
    }

    /**
     * Atomically decrements {@code slotsFilled} (clamped at 0) and returns a {@code FILLED} job to
     * {@code ACTIVE} when {@code reopenIfFilledAndBeforeDeadline} is true and the application
     * deadline has not passed.
     */
    public static void decrementSlotAndMaybeReopen(
            @NonNull String jobId,
            boolean reopenIfFilledAndBeforeDeadline,
            @Nullable SlotCallback callback) {
        FirestoreHelper helper = FirestoreHelper.getInstance();
        FirebaseFirestore db = helper.getDb();
        DocumentReference jobRef = helper.jobDoc(jobId);

        db.runTransaction(transaction -> {
            DocumentSnapshot jobSnap = transaction.get(jobRef);
            if (!jobSnap.exists()) {
                throw new IllegalStateException("Job not found.");
            }
            Job job = jobSnap.toObject(Job.class);
            if (job == null) {
                throw new IllegalStateException("Unable to read job.");
            }

            int updatedFilled = Math.max(0, job.slotsFilled - 1);
            String updatedJobState = job.jobState != null ? job.jobState : AppConstants.JOB_STATE_ACTIVE;
            Date now = new Date();
            boolean beforeDeadline = job.applicationDeadline == null || job.applicationDeadline.after(now);

            Map<String, Object> jobUpdates = new HashMap<>();
            jobUpdates.put("slotsFilled", updatedFilled);
            if (reopenIfFilledAndBeforeDeadline
                    && AppConstants.JOB_STATE_FILLED.equals(updatedJobState)
                    && beforeDeadline) {
                updatedJobState = AppConstants.JOB_STATE_ACTIVE;
                jobUpdates.put("jobState", updatedJobState);
                jobUpdates.put("status", AppConstants.JOB_ACTIVE);
            }
            transaction.update(jobRef, jobUpdates);
            return new Object[]{updatedFilled, updatedJobState};
        }).addOnSuccessListener(result -> {
            if (callback != null) {
                callback.onSuccess((Integer) result[0], (String) result[1]);
            }
        }).addOnFailureListener(exception -> {
            if (callback != null) {
                callback.onError(exception);
            }
        });
    }
}
