package com.example.studentcareerhub.service;

import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.StatusHistoryEntry;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Single authoritative service for changing {@link Application#status}.
 * Validates every transition against {@link ApplicationStatusRules} and writes the application
 * update together with one {@link StatusHistoryEntry} in a single Firestore batch.
 * Never writes a duplicate {@code AuditLogger} entry for status changes.
 */
public final class ApplicationService {

    public interface StatusChangeCallback {
        void onSuccess();
        void onError(@NonNull Exception exception);
    }

    private static ApplicationService instance;
    private final FirestoreHelper firestoreHelper;

    private ApplicationService() {
        this.firestoreHelper = FirestoreHelper.getInstance();
    }

    public static synchronized ApplicationService getInstance() {
        if (instance == null) {
            instance = new ApplicationService();
        }
        return instance;
    }

    // ── Core status change ──

    @NonNull
    public Task<Void> changeStatus(
            @NonNull String applicationId,
            @NonNull String toStatus,
            @Nullable String actorId,
            @NonNull String actorRole,
            @Nullable String reason) {
        return changeStatus(applicationId, toStatus, actorId, actorRole, reason, null, null);
    }

    @NonNull
    public Task<Void> changeStatus(
            @NonNull String applicationId,
            @NonNull String toStatus,
            @Nullable String actorId,
            @NonNull String actorRole,
            @Nullable String reason,
            @Nullable Map<String, Object> extraUpdates,
            @Nullable StatusChangeCallback callback) {
        if (TextUtils.isEmpty(applicationId)) {
            Exception error = new IllegalArgumentException("applicationId is required.");
            if (callback != null) callback.onError(error);
            return Tasks.forException(error);
        }

        String resolvedActorId = !TextUtils.isEmpty(actorId)
                ? actorId
                : (AuthHelper.getCurrentUid() != null ? AuthHelper.getCurrentUid() : AppConstants.ACTOR_SYSTEM);

        DocumentReference applicationRef = firestoreHelper.applicationDoc(applicationId);
        return applicationRef.get().continueWithTask(task -> {
            if (!task.isSuccessful()) {
                throw task.getException() != null
                        ? task.getException()
                        : new IllegalStateException("Failed to fetch application.");
            }
            DocumentSnapshot snapshot = task.getResult();
            if (snapshot == null || !snapshot.exists()) {
                throw new IllegalStateException("Application not found.");
            }
            Application application = snapshot.toObject(Application.class);
            if (application == null) {
                throw new IllegalStateException("Unable to read application.");
            }

            Date now = new Date();
            ApplicationStatusRules.ValidationResult validation =
                    ApplicationStatusRules.validateTransition(application, toStatus, actorRole, reason, now);
            if (!validation.valid) {
                throw new IllegalStateException(validation.errorMessage);
            }

            WriteBatch batch = firestoreHelper.getDb().batch();
            appendTransitionToBatch(batch, applicationId, application.status, toStatus,
                    resolvedActorId, actorRole, reason, extraUpdates, now);
            return batch.commit();
        }).addOnSuccessListener(unused -> {
            // TODO(Track A): dispatch in-app notification to the other party
            if (callback != null) callback.onSuccess();
        }).addOnFailureListener(exception -> {
            if (callback != null) callback.onError(exception);
        });
    }

    // ── Mark UNDER_REVIEW on first employer profile open ──

    @NonNull
    public Task<Void> markUnderReviewIfPending(@Nullable String applicationId) {
        return markUnderReviewIfPending(applicationId, null);
    }

    @NonNull
    public Task<Void> markUnderReviewIfPending(
            @Nullable String applicationId,
            @Nullable StatusChangeCallback callback) {
        if (TextUtils.isEmpty(applicationId)) {
            if (callback != null) callback.onSuccess();
            return Tasks.forResult(null);
        }

        String employerUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(employerUid)) {
            if (callback != null) callback.onSuccess();
            return Tasks.forResult(null);
        }

        return firestoreHelper.applicationDoc(applicationId).get().continueWithTask(task -> {
            if (!task.isSuccessful() || task.getResult() == null || !task.getResult().exists()) {
                return Tasks.forResult(null);
            }
            Application application = task.getResult().toObject(Application.class);
            if (application == null || !AppConstants.STATUS_PENDING.equals(application.status)) {
                return Tasks.forResult(null);
            }

            Date now = new Date();
            Map<String, Object> extraUpdates = new HashMap<>();
            extraUpdates.put("viewedAt", now);

            WriteBatch batch = firestoreHelper.getDb().batch();
            appendTransitionToBatch(batch, applicationId, AppConstants.STATUS_PENDING,
                    AppConstants.STATUS_UNDER_REVIEW, employerUid, AppConstants.ROLE_EMPLOYER,
                    null, extraUpdates, now);
            return batch.commit();
        }).addOnSuccessListener(unused -> {
            // TODO(Track A): notify student that their application is under review
            if (callback != null) callback.onSuccess();
        }).addOnFailureListener(exception -> {
            if (callback != null) callback.onError(exception);
        });
    }

    // ── Offer expiry lazy check ──

    @NonNull
    public Task<Void> expireOfferIfPast(@Nullable Application application) {
        return expireOfferIfPast(application, null);
    }

    @NonNull
    public Task<Void> expireOfferIfPast(
            @Nullable Application application,
            @Nullable StatusChangeCallback callback) {
        Date now = new Date();
        if (application == null
                || TextUtils.isEmpty(application.applicationId)
                || !AppConstants.STATUS_OFFERED.equals(application.status)
                || !application.isOfferExpired(now)) {
            if (callback != null) callback.onSuccess();
            return Tasks.forResult(null);
        }

        String actorId = AuthHelper.getCurrentUid() != null
                ? AuthHelper.getCurrentUid()
                : AppConstants.ACTOR_SYSTEM;
        return changeStatus(
                application.applicationId,
                AppConstants.STATUS_OFFER_EXPIRED,
                actorId,
                AppConstants.ACTOR_SYSTEM,
                "Offer expired past deadline",
                null,
                callback);
    }

    // ── Bulk close / rescind skeletons (Track A expands notifications) ──

    @NonNull
    private Task<com.google.firebase.firestore.QuerySnapshot> queryApplicationsForJob(@NonNull String jobId) {
        return firestoreHelper.jobDoc(jobId).get().continueWithTask(jobTask -> {
            String employerId = (jobTask.isSuccessful() && jobTask.getResult() != null)
                    ? jobTask.getResult().getString("employerId")
                    : null;
            if (!TextUtils.isEmpty(employerId)) {
                return firestoreHelper.applicationsCol()
                        .whereEqualTo("jobId", jobId)
                        .whereEqualTo("employerId", employerId)
                        .get();
            }
            return firestoreHelper.applicationsCol()
                    .whereEqualTo("jobId", jobId)
                    .get();
        });
    }

    @NonNull
    public Task<Void> closeOpenApplicationsForJob(@NonNull String jobId, @NonNull String reason) {
        return closeOpenApplicationsForJob(jobId, reason, null);
    }

    @NonNull
    public Task<Void> closeOpenApplicationsForJob(
            @NonNull String jobId,
            @NonNull String reason,
            @Nullable StatusChangeCallback callback) {
        String actorId = AuthHelper.getCurrentUid() != null
                ? AuthHelper.getCurrentUid()
                : AppConstants.ACTOR_SYSTEM;

        return queryApplicationsForJob(jobId)
                .continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException() != null
                                ? task.getException()
                                : new IllegalStateException("Failed to load applications for job.");
                    }
                    return commitBulkTargetTransition(
                            task.getResult().getDocuments(),
                            AppConstants.STATUS_JOB_CLOSED,
                            actorId,
                            reason);
                })
                .addOnSuccessListener(unused -> {
                    // TODO(Track A): notify affected applicants
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(exception -> {
                    if (callback != null) callback.onError(exception);
                });
    }

    @NonNull
    public Task<Void> rescindOpenOffersForJob(@NonNull String jobId, @NonNull String reason) {
        return rescindOpenOffersForJob(jobId, reason, null);
    }

    @NonNull
    public Task<Void> rescindOpenOffersForJob(
            @NonNull String jobId,
            @NonNull String reason,
            @Nullable StatusChangeCallback callback) {
        String actorId = AuthHelper.getCurrentUid() != null
                ? AuthHelper.getCurrentUid()
                : AppConstants.ACTOR_SYSTEM;

        return queryApplicationsForJob(jobId)
                .continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException() != null
                                ? task.getException()
                                : new IllegalStateException("Failed to load open offers for job.");
                    }
                    return commitBulkTargetTransition(
                            task.getResult().getDocuments(),
                            AppConstants.STATUS_OFFER_RESCINDED,
                            actorId,
                            reason);
                })
                .addOnSuccessListener(unused -> {
                    // TODO(Track A): notify offer recipients
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(exception -> {
                    if (callback != null) callback.onError(exception);
                });
    }

    @NonNull
    public Task<Void> closeHiring(@NonNull String jobId) {
        return closeHiring(jobId, null);
    }

    @NonNull
    public Task<Void> closeHiring(@NonNull String jobId, @Nullable StatusChangeCallback callback) {
        Map<String, Object> jobUpdates = new HashMap<>();
        jobUpdates.put("jobState", AppConstants.JOB_STATE_CLOSED);
        jobUpdates.put("status", AppConstants.JOB_CLOSED);

        String closeReason = "Employer closed hiring";
        return firestoreHelper.jobDoc(jobId).update(jobUpdates)
                .continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException() != null
                                ? task.getException()
                                : new IllegalStateException("Failed to close job.");
                    }
                    return Tasks.whenAll(
                            rescindOpenOffersForJob(jobId, closeReason),
                            closeOpenApplicationsForJob(jobId, closeReason));
                })
                .addOnSuccessListener(unused -> {
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(exception -> {
                    if (callback != null) callback.onError(exception);
                });
    }

    @NonNull
    public Task<Void> closeAllForEmployer(@NonNull String employerId, @NonNull String reason) {
        return closeAllForEmployer(employerId, reason, null);
    }

    @NonNull
    public Task<Void> closeAllForEmployer(
            @NonNull String employerId,
            @NonNull String reason,
            @Nullable StatusChangeCallback callback) {
        String actorId = AuthHelper.getCurrentUid() != null
                ? AuthHelper.getCurrentUid()
                : AppConstants.ACTOR_SYSTEM;

        return firestoreHelper.applicationsCol()
                .whereEqualTo("employerId", employerId)
                .get()
                .continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException() != null
                                ? task.getException()
                                : new IllegalStateException("Failed to query employer applications.");
                    }
                    List<DocumentSnapshot> docs = task.getResult().getDocuments();
                    Task<Void> rescindTask = commitBulkTargetTransition(
                            docs, AppConstants.STATUS_OFFER_RESCINDED, actorId, reason);
                    Task<Void> closeTask = commitBulkTargetTransition(
                            docs, AppConstants.STATUS_JOB_CLOSED, actorId, reason);
                    return Tasks.whenAll(rescindTask, closeTask);
                })
                .addOnSuccessListener(unused -> {
                    // TODO(Track A): notify affected students (HIRED/ACTIVE remain untouched)
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(exception -> {
                    if (callback != null) callback.onError(exception);
                });
    }

    // ── Internal batch helpers ──

    @NonNull
    private Task<Void> commitBulkTargetTransition(
            @NonNull List<DocumentSnapshot> documents,
            @NonNull String targetStatus,
            @NonNull String actorId,
            @NonNull String reason) {
        FirebaseFirestore db = firestoreHelper.getDb();
        List<WriteBatch> batches = new ArrayList<>();
        WriteBatch currentBatch = db.batch();
        int opsInBatch = 0;
        Date now = new Date();

        for (DocumentSnapshot doc : documents) {
            Application application = doc.toObject(Application.class);
            if (application == null) continue;
            if (!ApplicationStatusRules.canTransition(application.status, targetStatus, AppConstants.ACTOR_SYSTEM)) {
                continue;
            }
            if (opsInBatch >= 400) {
                batches.add(currentBatch);
                currentBatch = db.batch();
                opsInBatch = 0;
            }
            appendTransitionToBatch(currentBatch, doc.getId(), application.status, targetStatus,
                    actorId, AppConstants.ACTOR_SYSTEM, reason, null, now);
            opsInBatch += 2; // application update + statusHistory write
        }

        if (opsInBatch > 0) {
            batches.add(currentBatch);
        }
        if (batches.isEmpty()) {
            return Tasks.forResult(null);
        }
        List<Task<Void>> commits = new ArrayList<>();
        for (WriteBatch batch : batches) {
            commits.add(batch.commit());
        }
        return Tasks.whenAll(commits);
    }

    private void appendTransitionToBatch(
            @NonNull WriteBatch batch,
            @NonNull String applicationId,
            @Nullable String fromStatus,
            @NonNull String toStatus,
            @NonNull String actorId,
            @NonNull String actorRole,
            @Nullable String reason,
            @Nullable Map<String, Object> extraUpdates,
            @NonNull Date timestamp) {
        Map<String, Object> updates = new HashMap<>();
        updates.put("status", toStatus);

        if (reason != null && !reason.trim().isEmpty()) {
            String trimmedReason = reason.trim();
            if (AppConstants.STATUS_REJECTED.equals(toStatus)) {
                updates.put("rejectionReason", trimmedReason);
            } else if (AppConstants.STATUS_WITHDRAWN.equals(toStatus)) {
                updates.put("withdrawReason", trimmedReason);
            } else if (AppConstants.STATUS_OFFER_RESCINDED.equals(toStatus)
                    || AppConstants.STATUS_HIRE_CANCELLED.equals(toStatus)
                    || AppConstants.STATUS_JOB_CLOSED.equals(toStatus)) {
                updates.put("closeReason", trimmedReason);
            } else if (AppConstants.STATUS_ENDED.equals(toStatus)) {
                updates.put("endReason", trimmedReason);
            }
        }

        if (AppConstants.STATUS_UNDER_REVIEW.equals(toStatus)) {
            updates.put("viewedAt", timestamp);
        } else if (AppConstants.STATUS_HIRED.equals(toStatus)) {
            updates.put("hiredAt", timestamp);
        } else if (AppConstants.STATUS_ACTIVE.equals(toStatus)) {
            updates.put("startedAt", timestamp);
        } else if (AppConstants.STATUS_ENDED.equals(toStatus)) {
            updates.put("endedAt", timestamp);
        }

        if (extraUpdates != null && !extraUpdates.isEmpty()) {
            updates.putAll(extraUpdates);
        }

        batch.update(firestoreHelper.applicationDoc(applicationId), updates);

        DocumentReference historyRef = firestoreHelper.statusHistoryCol(applicationId).document();
        StatusHistoryEntry historyEntry = new StatusHistoryEntry(
                applicationId,
                actorId,
                actorRole,
                fromStatus,
                toStatus,
                reason != null ? reason.trim() : "",
                timestamp);
        batch.set(historyRef, historyEntry);
    }
}
