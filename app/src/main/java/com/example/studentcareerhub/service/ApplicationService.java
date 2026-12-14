package com.example.studentcareerhub.service;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.StatusHistoryEntry;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.NotificationHelper;
import com.example.studentcareerhub.util.SlotTransactionHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Single authoritative service for changing {@link Application#status}.
 * Validates every transition against {@link ApplicationStatusRules} and writes the application
 * update, one {@link StatusHistoryEntry}, and the corresponding in-app notification(s) in a
 * single Firestore batch. Never writes a duplicate {@code AuditLogger} entry for status changes.
 */
public final class ApplicationService {

    public static final long UPDATE_NUDGE_THRESHOLD_MS = 3L * 24L * 60L * 60L * 1000L;
    private static final String PREF_NUDGE_PREFIX = "nudge_sent_";

    public interface StatusChangeCallback {
        void onSuccess();
        void onError(@NonNull Exception exception);
    }

    public interface SubmitApplicationCallback {
        void onSuccess(@NonNull String applicationId);
        void onError(@NonNull Exception exception);
    }

    public static final class NotificationSpec {
        public final String recipientUserId;
        public final String type;
        public final String title;
        public final String body;
        public final Map<String, Object> data;

        public NotificationSpec(
                @NonNull String recipientUserId,
                @NonNull String type,
                @NonNull String title,
                @NonNull String body,
                @NonNull Map<String, Object> data) {
            this.recipientUserId = recipientUserId;
            this.type = type;
            this.title = title;
            this.body = body;
            this.data = data;
        }
    }

    public static final class ReapplyEligibility {
        public final boolean allowed;
        @Nullable public final String blockReason;

        private ReapplyEligibility(boolean allowed, @Nullable String blockReason) {
            this.allowed = allowed;
            this.blockReason = blockReason;
        }

        public static ReapplyEligibility allowed() {
            return new ReapplyEligibility(true, null);
        }

        public static ReapplyEligibility blocked(@NonNull String reason) {
            return new ReapplyEligibility(false, reason);
        }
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
            application.applicationId = snapshot.getId();

            Date now = new Date();
            ApplicationStatusRules.ValidationResult validation =
                    ApplicationStatusRules.validateTransition(application, toStatus, actorRole, reason, now);
            if (!validation.valid) {
                throw new IllegalStateException(validation.errorMessage);
            }

            WriteBatch batch = firestoreHelper.getDb().batch();
            appendTransitionToBatch(batch, application, toStatus,
                    resolvedActorId, actorRole, reason, extraUpdates, now);
            return batch.commit();
        }).addOnSuccessListener(unused -> {
            if (callback != null) callback.onSuccess();
        }).addOnFailureListener(exception -> {
            if (callback != null) callback.onError(exception);
        });
    }

    /**
     * Atomically confirms a hire ({@code OFFER_ACCEPTED -> HIRED}), increments {@code slotsFilled},
     * marks the job {@code FILLED} if full, writes the single {@code statusHistory} entry, and
     * dispatches the hire notification.
     */
    public void confirmHireWithSlotIncrement(
            @NonNull String jobId,
            @NonNull String applicationId,
            @NonNull String employerId,
            @Nullable String reason,
            @Nullable Map<String, Object> extraAppUpdates,
            @Nullable SlotTransactionHelper.SlotCallback callback) {
        if (TextUtils.isEmpty(jobId) || TextUtils.isEmpty(applicationId) || TextUtils.isEmpty(employerId)) {
            if (callback != null) {
                callback.onError(new IllegalArgumentException("jobId, applicationId, and employerId are required."));
            }
            return;
        }

        FirebaseFirestore db = firestoreHelper.getDb();
        DocumentReference jobRef = firestoreHelper.jobDoc(jobId);
        DocumentReference appRef = firestoreHelper.applicationDoc(applicationId);
        DocumentReference historyRef = firestoreHelper.statusHistoryCol(applicationId).document();

        db.runTransaction(transaction -> {
            DocumentSnapshot jobSnap = transaction.get(jobRef);
            DocumentSnapshot appSnap = transaction.get(appRef);

            if (!jobSnap.exists()) {
                throw new IllegalStateException("Job not found.");
            }
            if (!appSnap.exists()) {
                throw new IllegalStateException("Application not found.");
            }

            Job job = jobSnap.toObject(Job.class);
            Application application = appSnap.toObject(Application.class);
            if (job == null || application == null) {
                throw new IllegalStateException("Unable to read job or application.");
            }
            application.applicationId = appSnap.getId();

            Date now = new Date();
            ApplicationStatusRules.ValidationResult validation =
                    ApplicationStatusRules.validateTransition(
                            application, AppConstants.STATUS_HIRED, AppConstants.ROLE_EMPLOYER, reason, now);
            if (!validation.valid) {
                throw new IllegalStateException(validation.errorMessage);
            }

            int slotsNeeded = Math.max(1, job.slotsNeeded);
            int currentFilled = Math.max(0, job.slotsFilled);
            if (currentFilled >= slotsNeeded) {
                throw new IllegalStateException("All slots for this job are already filled.");
            }

            int updatedFilled = currentFilled + 1;
            String currentJobState = job.jobState != null ? job.jobState : AppConstants.JOB_STATE_ACTIVE;
            String updatedJobState = updatedFilled >= slotsNeeded
                    ? AppConstants.JOB_STATE_FILLED
                    : currentJobState;

            Map<String, Object> jobUpdates = new HashMap<>();
            jobUpdates.put("slotsFilled", updatedFilled);
            jobUpdates.put("jobState", updatedJobState);
            if (AppConstants.JOB_STATE_FILLED.equals(updatedJobState)) {
                jobUpdates.put("status", AppConstants.JOB_CLOSED);
            }
            transaction.update(jobRef, jobUpdates);

            Map<String, Object> appUpdates = new HashMap<>();
            if (extraAppUpdates != null && !extraAppUpdates.isEmpty()) {
                for (Map.Entry<String, Object> entry : extraAppUpdates.entrySet()) {
                    if (!"status".equals(entry.getKey())) {
                        appUpdates.put(entry.getKey(), entry.getValue());
                    }
                }
            }
            appUpdates.put("status", AppConstants.STATUS_HIRED);
            appUpdates.put("hiredAt", now);
            transaction.update(appRef, appUpdates);

            StatusHistoryEntry historyEntry = new StatusHistoryEntry(
                    applicationId,
                    employerId,
                    AppConstants.ROLE_EMPLOYER,
                    application.status,
                    AppConstants.STATUS_HIRED,
                    reason != null ? reason : "",
                    now);
            transaction.set(historyRef, historyEntry);

            return new Object[]{updatedFilled, updatedJobState, application};
        }).addOnSuccessListener(result -> {
            int updatedFilled = (Integer) result[0];
            String updatedJobState = (String) result[1];
            Application updatedApplication = (Application) result[2];
            List<NotificationSpec> specs = buildTransitionNotifications(
                    updatedApplication,
                    AppConstants.STATUS_OFFER_ACCEPTED,
                    AppConstants.STATUS_HIRED,
                    AppConstants.ROLE_EMPLOYER,
                    reason);
            for (NotificationSpec spec : specs) {
                NotificationHelper.send(
                        spec.recipientUserId,
                        spec.type,
                        spec.title,
                        spec.body,
                        spec.data);
            }
            if (callback != null) {
                callback.onSuccess(updatedFilled, updatedJobState);
            }
        }).addOnFailureListener(exception -> {
            if (callback != null) {
                callback.onError(exception);
            }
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
            DocumentSnapshot snapshot = task.getResult();
            Application application = snapshot.toObject(Application.class);
            if (application == null || !AppConstants.STATUS_PENDING.equals(application.status)) {
                return Tasks.forResult(null);
            }
            if (!TextUtils.isEmpty(application.employerId) && !employerUid.equals(application.employerId)) {
                return Tasks.forResult(null);
            }
            application.applicationId = snapshot.getId();

            Date now = new Date();
            Map<String, Object> extraUpdates = new HashMap<>();
            extraUpdates.put("viewedAt", now);

            WriteBatch batch = firestoreHelper.getDb().batch();
            appendTransitionToBatch(batch, application, AppConstants.STATUS_UNDER_REVIEW,
                    employerUid, AppConstants.ROLE_EMPLOYER, null, extraUpdates, now);
            return batch.commit();
        }).addOnSuccessListener(unused -> {
            if (callback != null) callback.onSuccess();
        }).addOnFailureListener(exception -> {
            if (callback != null) callback.onError(exception);
        });
    }

    // ── Reapply & New Application Submission (Track B caller) ──

    /**
     * Evaluates whether a student can submit a new application for {@code targetJob} given their
     * prior applications on the same job.
     * - Allowed on first apply, or after {@code REJECTED}, {@code WITHDRAWN},
     *   {@code OFFER_DECLINED}, {@code OFFER_EXPIRED}, {@code OFFER_RESCINDED}, and reopened
     *   {@code JOB_CLOSED}.
     * - Blocked permanently after {@code HIRE_CANCELLED} or {@code ENDED}.
     * - Blocked while any prior application is still active (with past-expiry {@code OFFERED}
     *   treated immediately as expired).
     */
    @NonNull
    public static ReapplyEligibility evaluateReapplyEligibility(
            @Nullable List<Application> existingApplicationsForJob,
            @Nullable Job targetJob,
            @Nullable Date referenceTime) {
        Date now = referenceTime != null ? referenceTime : new Date();

        if (existingApplicationsForJob != null) {
            for (Application existing : existingApplicationsForJob) {
                if (existing == null || existing.status == null) continue;
                String status = existing.status;

                if (AppConstants.STATUS_HIRE_CANCELLED.equals(status)
                        || AppConstants.STATUS_ENDED.equals(status)) {
                    return ReapplyEligibility.blocked(
                            "You cannot reapply to this job after a cancelled hire or completed employment.");
                }

                // Treat past-expiry OFFERED immediately as expired (never blocks reapply)
                if (AppConstants.STATUS_OFFERED.equals(status) && existing.isOfferExpired(now)) {
                    continue;
                }

                if (!ApplicationStatusRules.isFinalStatus(status)) {
                    return ReapplyEligibility.blocked(
                            "You already have an active application for this job ("
                                    + AppConstants.getStudentStatusLabel(status) + ").");
                }

                if (!ApplicationStatusRules.canReapplyAfter(status)) {
                    return ReapplyEligibility.blocked(
                            "You cannot reapply to this job from status "
                                    + AppConstants.getStudentStatusLabel(status) + ".");
                }
            }
        }

        if (targetJob != null) {
            boolean isActiveJob = targetJob.jobState != null
                    ? AppConstants.JOB_STATE_ACTIVE.equals(targetJob.jobState)
                    : !AppConstants.JOB_CLOSED.equals(targetJob.status);
            if (!isActiveJob) {
                return ReapplyEligibility.blocked("This job is no longer open for new applications.");
            }
            if (targetJob.applicationDeadline != null && !targetJob.applicationDeadline.after(now)) {
                return ReapplyEligibility.blocked("The application deadline for this job has passed.");
            }
        }

        return ReapplyEligibility.allowed();
    }

    /**
     * Submits a new student application atomically: checks duplicate/reapply rules, lazily closes
     * any past-expiry {@code OFFERED} application for the same job, creates the application with
     * {@code PENDING} status, records the initial {@code statusHistory} entry, logs
     * {@link AppConstants#AUDIT_APPLICATION_SUBMITTED}, and notifies the employer.
     */
    @NonNull
    public Task<String> submitNewApplication(
            @NonNull Application draftApplication,
            @Nullable Job targetJob,
            @Nullable SubmitApplicationCallback callback) {
        String studentUid = !TextUtils.isEmpty(draftApplication.studentId)
                ? draftApplication.studentId
                : AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(studentUid) || TextUtils.isEmpty(draftApplication.jobId)) {
            Exception error = new IllegalArgumentException("studentId and jobId are required.");
            if (callback != null) callback.onError(error);
            return Tasks.forException(error);
        }

        draftApplication.studentId = studentUid;

        return firestoreHelper.applicationsCol()
                .whereEqualTo("jobId", draftApplication.jobId)
                .whereEqualTo("studentId", studentUid)
                .get()
                .continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException() != null
                                ? task.getException()
                                : new IllegalStateException("Failed to verify existing applications.");
                    }

                    Date now = new Date();
                    List<Application> existingApplications = new ArrayList<>();
                    List<Application> expiredOffersToClose = new ArrayList<>();
                    if (task.getResult() != null) {
                        for (DocumentSnapshot doc : task.getResult().getDocuments()) {
                            Application existing = doc.toObject(Application.class);
                            if (existing != null) {
                                existing.applicationId = doc.getId();
                                existingApplications.add(existing);
                                if (AppConstants.STATUS_OFFERED.equals(existing.status)
                                        && existing.isOfferExpired(now)) {
                                    expiredOffersToClose.add(existing);
                                }
                            }
                        }
                    }

                    ReapplyEligibility eligibility =
                            evaluateReapplyEligibility(existingApplications, targetJob, now);
                    if (!eligibility.allowed) {
                        throw new IllegalStateException(eligibility.blockReason);
                    }

                    if (targetJob != null) {
                        if (TextUtils.isEmpty(draftApplication.jobTitle)) {
                            draftApplication.jobTitle = targetJob.title;
                        }
                        if (TextUtils.isEmpty(draftApplication.employerName)) {
                            draftApplication.employerName = targetJob.employerName;
                        }
                        if (TextUtils.isEmpty(draftApplication.employerId)) {
                            draftApplication.employerId = targetJob.employerId;
                        }
                        if (draftApplication.workDays == null && targetJob.workDays != null) {
                            draftApplication.copyScheduleSnapshotFrom(targetJob);
                        }
                    }

                    DocumentReference newAppRef = firestoreHelper.applicationsCol().document();
                    String newApplicationId = newAppRef.getId();
                    draftApplication.applicationId = newApplicationId;
                    draftApplication.status = AppConstants.STATUS_PENDING;
                    draftApplication.appliedAt = now;

                    WriteBatch batch = firestoreHelper.getDb().batch();

                    for (Application expiredOffer : expiredOffersToClose) {
                        appendTransitionToBatch(batch, expiredOffer, AppConstants.STATUS_OFFER_EXPIRED,
                                studentUid, AppConstants.ACTOR_SYSTEM, "Offer expired past deadline",
                                null, now);
                    }

                    batch.set(newAppRef, draftApplication);

                    StatusHistoryEntry initialHistory = new StatusHistoryEntry(
                            newApplicationId,
                            studentUid,
                            AppConstants.ROLE_STUDENT,
                            "",
                            AppConstants.STATUS_PENDING,
                            "Application submitted",
                            now);
                    batch.set(firestoreHelper.statusHistoryCol(newApplicationId).document(), initialHistory);

                    String jobTitle = !TextUtils.isEmpty(draftApplication.jobTitle)
                            ? draftApplication.jobTitle : "your job posting";
                    AuditLogger.addToBatch(
                            batch,
                            studentUid,
                            AppConstants.ROLE_STUDENT,
                            AppConstants.AUDIT_APPLICATION_SUBMITTED,
                            "APPLICATION",
                            newApplicationId,
                            "Applied to " + jobTitle);

                    Map<String, Object> notifData = buildNotificationData(
                            draftApplication, "", AppConstants.STATUS_PENDING, null);
                    NotificationHelper.addToBatch(
                            batch,
                            draftApplication.employerId,
                            NotificationHelper.TYPE_NEW_APPLICATION,
                            "New Application Received",
                            "A student applied for " + jobTitle + ".",
                            notifData);

                    return batch.commit().continueWith(commitTask -> {
                        if (!commitTask.isSuccessful()) {
                            throw commitTask.getException() != null
                                    ? commitTask.getException()
                                    : new IllegalStateException("Failed to submit application.");
                        }
                        return newApplicationId;
                    });
                })
                .addOnSuccessListener(applicationId -> {
                    if (callback != null) callback.onSuccess(applicationId);
                })
                .addOnFailureListener(exception -> {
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

    // ── Optional "Ask employer for an update" nudge ──

    /**
     * Returns true when an application has been waiting in an early/review stage for at least
     * {@link #UPDATE_NUDGE_THRESHOLD_MS} (3 days).
     */
    public static boolean canNudgeEmployerForUpdate(
            @Nullable Application application,
            @Nullable Date referenceTime) {
        if (application == null || application.status == null) return false;
        String status = application.status;
        if (!AppConstants.STATUS_PENDING.equals(status)
                && !AppConstants.STATUS_UNDER_REVIEW.equals(status)
                && !AppConstants.STATUS_SHORTLISTED.equals(status)
                && !AppConstants.STATUS_ON_HOLD.equals(status)
                && !AppConstants.STATUS_INTERVIEW_DONE.equals(status)) {
            return false;
        }
        Date lastActivity = application.viewedAt != null ? application.viewedAt : application.appliedAt;
        if (lastActivity == null) return false;
        Date now = referenceTime != null ? referenceTime : new Date();
        return (now.getTime() - lastActivity.getTime()) >= UPDATE_NUDGE_THRESHOLD_MS;
    }

    @NonNull
    public Task<Void> sendUpdateRequestNudge(
            @NonNull Context context,
            @NonNull Application application,
            @Nullable StatusChangeCallback callback) {
        if (TextUtils.isEmpty(application.applicationId) || TextUtils.isEmpty(application.employerId)) {
            Exception error = new IllegalArgumentException("Missing application or employer ID.");
            if (callback != null) callback.onError(error);
            return Tasks.forException(error);
        }
        if (!canNudgeEmployerForUpdate(application, new Date())) {
            Exception error = new IllegalStateException("Please wait at least 3 days before requesting an update.");
            if (callback != null) callback.onError(error);
            return Tasks.forException(error);
        }

        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(AppConstants.PREF_NAME, Context.MODE_PRIVATE);
        String key = PREF_NUDGE_PREFIX + application.applicationId;
        long lastSentMs = prefs.getLong(key, 0L);
        long nowMs = System.currentTimeMillis();
        if (lastSentMs > 0L && (nowMs - lastSentMs) < UPDATE_NUDGE_THRESHOLD_MS) {
            Exception error = new IllegalStateException("You already sent an update request recently.");
            if (callback != null) callback.onError(error);
            return Tasks.forException(error);
        }

        String jobTitle = !TextUtils.isEmpty(application.jobTitle) ? application.jobTitle : "your job posting";
        Map<String, Object> data = buildNotificationData(
                application, application.status, application.status, null);

        return NotificationHelper.send(
                        application.employerId,
                        NotificationHelper.TYPE_UPDATE_REQUEST,
                        "Application Update Requested",
                        "An applicant politely requested an update on " + jobTitle + ".",
                        data)
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException() != null
                                ? task.getException()
                                : new IllegalStateException("Failed to send update request.");
                    }
                    prefs.edit().putLong(key, nowMs).apply();
                    return null;
                })
                .continueWithTask(done -> done.isSuccessful()
                        ? Tasks.<Void>forResult(null)
                        : Tasks.forException(done.getException()))
                .addOnSuccessListener(unused -> {
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(exception -> {
                    if (callback != null) callback.onError(exception);
                });
    }

    // ── Bulk close / rescind helpers (Tracks D, E2, G) ──

    @NonNull
    private Task<QuerySnapshot> queryApplicationsForJob(@NonNull String jobId) {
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
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(exception -> {
                    if (callback != null) callback.onError(exception);
                });
    }

    /**
     * Track D: Employer "Close hiring" action. Marks job CLOSED, rescinds every open offer, and
     * moves every open pre-offer application to {@code JOB_CLOSED}. Does not touch {@code HIRED}
     * or {@code ACTIVE} hires.
     */
    @NonNull
    public Task<Void> closeHiring(@NonNull String jobId) {
        return closeHiring(jobId, null);
    }

    @NonNull
    public Task<Void> closeHiring(@NonNull String jobId, @Nullable StatusChangeCallback callback) {
        Map<String, Object> jobUpdates = new HashMap<>();
        jobUpdates.put("jobState", AppConstants.JOB_STATE_CLOSED);
        jobUpdates.put("status", AppConstants.JOB_CLOSED);

        String actorId = AuthHelper.getCurrentUid() != null
                ? AuthHelper.getCurrentUid()
                : AppConstants.ACTOR_SYSTEM;
        String closeReason = "Employer closed hiring";

        return firestoreHelper.jobDoc(jobId).update(jobUpdates)
                .continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException() != null
                                ? task.getException()
                                : new IllegalStateException("Failed to close job.");
                    }
                    AuditLogger.log(actorId, AppConstants.ROLE_EMPLOYER,
                            AppConstants.AUDIT_HIRING_CLOSED, "JOB", jobId, closeReason);
                    return closeJobOffersAndApplications(jobId, closeReason, null);
                })
                .addOnSuccessListener(unused -> {
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(exception -> {
                    if (callback != null) callback.onError(exception);
                });
    }

    /**
     * Track G: Called when all job slots are filled. Rescinds remaining open offers and closes
     * open pre-offer applications with reason "Position filled".
     */
    @NonNull
    public Task<Void> handleJobFilled(@NonNull String jobId) {
        return handleJobFilled(jobId, null);
    }

    @NonNull
    public Task<Void> handleJobFilled(
            @NonNull String jobId,
            @Nullable StatusChangeCallback callback) {
        return closeJobOffersAndApplications(
                jobId,
                "All positions for this job have been filled",
                null)
                .addOnSuccessListener(unused -> {
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(exception -> {
                    if (callback != null) callback.onError(exception);
                });
    }

    /**
     * Track E2: Called when an admin removes a misleading or fraudulent job. Rescinds open offers,
     * moves open pre-offer applications to {@code JOB_CLOSED}, and notifies {@code HIRED}/{@code ACTIVE}
     * students without modifying their hire status.
     */
    @NonNull
    public Task<Void> handleJobRemovedByAdmin(
            @NonNull String jobId,
            @NonNull String removalReason) {
        return handleJobRemovedByAdmin(jobId, removalReason, null);
    }

    @NonNull
    public Task<Void> handleJobRemovedByAdmin(
            @NonNull String jobId,
            @NonNull String removalReason,
            @Nullable StatusChangeCallback callback) {
        String resolvedReason = !TextUtils.isEmpty(removalReason)
                ? removalReason.trim()
                : "Job removed by admin";
        return closeJobOffersAndApplications(
                jobId,
                resolvedReason,
                "This job posting was removed by an admin (" + resolvedReason
                        + "). Your confirmed hire record remains active; you may report a problem if needed.")
                .addOnSuccessListener(unused -> {
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(exception -> {
                    if (callback != null) callback.onError(exception);
                });
    }

    /**
     * Track E2: Called when an admin suspends an employer. Rescinds open offers and moves open
     * pre-offer applications across all employer jobs to {@code JOB_CLOSED}, leaving {@code HIRED}
     * and {@code ACTIVE} hires untouched while notifying hired/active students.
     */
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
        String resolvedReason = !TextUtils.isEmpty(reason) ? reason.trim() : "Employer account suspended";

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
                            docs, AppConstants.STATUS_OFFER_RESCINDED, actorId, resolvedReason);
                    Task<Void> closeTask = commitBulkTargetTransition(
                            docs, AppConstants.STATUS_JOB_CLOSED, actorId, resolvedReason);
                    Task<Void> notifyHiredTask = notifyHiredStudents(
                            docs,
                            "Employer Account Notice",
                            "The employer account for this job was suspended (" + resolvedReason
                                    + "). Your confirmed hire remains untouched; you can report a problem if needed.");
                    return Tasks.whenAll(rescindTask, closeTask, notifyHiredTask);
                })
                .addOnSuccessListener(unused -> {
                    if (callback != null) callback.onSuccess();
                })
                .addOnFailureListener(exception -> {
                    if (callback != null) callback.onError(exception);
                });
    }

    @NonNull
    private Task<Void> closeJobOffersAndApplications(
            @NonNull String jobId,
            @NonNull String reason,
            @Nullable String hiredStudentNoticeBody) {
        String actorId = AuthHelper.getCurrentUid() != null
                ? AuthHelper.getCurrentUid()
                : AppConstants.ACTOR_SYSTEM;

        return queryApplicationsForJob(jobId).continueWithTask(task -> {
            if (!task.isSuccessful()) {
                throw task.getException() != null
                        ? task.getException()
                        : new IllegalStateException("Failed to load job applications.");
            }
            List<DocumentSnapshot> docs = task.getResult().getDocuments();
            Task<Void> rescindTask = commitBulkTargetTransition(
                    docs, AppConstants.STATUS_OFFER_RESCINDED, actorId, reason);
            Task<Void> closeTask = commitBulkTargetTransition(
                    docs, AppConstants.STATUS_JOB_CLOSED, actorId, reason);
            if (!TextUtils.isEmpty(hiredStudentNoticeBody)) {
                Task<Void> notifyHiredTask = notifyHiredStudents(
                        docs, "Job Posting Notice", hiredStudentNoticeBody);
                return Tasks.whenAll(rescindTask, closeTask, notifyHiredTask);
            }
            return Tasks.whenAll(rescindTask, closeTask);
        });
    }

    // ── Notification specification builder (pure static, unit-testable) ──

    @NonNull
    public static List<NotificationSpec> buildTransitionNotifications(
            @NonNull Application application,
            @Nullable String fromStatus,
            @NonNull String toStatus,
            @NonNull String actorRole,
            @Nullable String reason) {
        List<NotificationSpec> specs = new ArrayList<>();
        String jobTitle = !isBlank(application.jobTitle) ? application.jobTitle.trim() : "a job";
        String employerDisplay = !isBlank(application.employerName)
                ? application.employerName.trim() : "the employer";
        String trimmedReason = !isBlank(reason) ? reason.trim() : "";
        String reasonSuffix = !trimmedReason.isEmpty() ? " Reason: " + trimmedReason : "";
        Map<String, Object> data = buildNotificationData(application, fromStatus, toStatus, trimmedReason);

        if (AppConstants.ROLE_EMPLOYER.equals(actorRole)) {
            if (isBlank(application.studentId)) return specs;
            String title;
            String body;
            switch (toStatus) {
                case AppConstants.STATUS_UNDER_REVIEW:
                    title = "Application Under Review";
                    body = "Your application for " + jobTitle + " is now under review by " + employerDisplay + ".";
                    break;
                case AppConstants.STATUS_SHORTLISTED:
                    if (AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(fromStatus)) {
                        title = "Interview Cancelled";
                        body = "Your scheduled interview for " + jobTitle + " was cancelled. You remain shortlisted.";
                    } else {
                        title = "You Were Shortlisted!";
                        body = employerDisplay + " shortlisted your application for " + jobTitle + ".";
                    }
                    break;
                case AppConstants.STATUS_ON_HOLD:
                    title = "Application On Hold";
                    body = "Your application for " + jobTitle + " at " + employerDisplay + " was placed on hold." + reasonSuffix;
                    break;
                case AppConstants.STATUS_INTERVIEW_SCHEDULED:
                    title = "Interview Scheduled";
                    body = employerDisplay + " scheduled an interview for " + jobTitle + ".";
                    break;
                case AppConstants.STATUS_INTERVIEW_DONE:
                    title = "Interview Completed";
                    body = "Your interview for " + jobTitle + " at " + employerDisplay + " was marked completed.";
                    break;
                case AppConstants.STATUS_OFFERED:
                    title = "Job Offer Received";
                    body = "You received a job offer for " + jobTitle + " from " + employerDisplay + ".";
                    break;
                case AppConstants.STATUS_HIRED:
                    title = "You're Hired!";
                    body = "Congratulations! " + employerDisplay + " confirmed your hire for " + jobTitle + ".";
                    break;
                case AppConstants.STATUS_ACTIVE:
                    title = "Employment Started";
                    body = "Your employment for " + jobTitle + " at " + employerDisplay + " is now active.";
                    break;
                case AppConstants.STATUS_REJECTED:
                    title = "Application Update";
                    body = "Your application for " + jobTitle + " at " + employerDisplay + " was not selected." + reasonSuffix;
                    break;
                case AppConstants.STATUS_OFFER_RESCINDED:
                    title = "Job Offer Rescinded";
                    body = "The job offer for " + jobTitle + " at " + employerDisplay + " was rescinded." + reasonSuffix;
                    break;
                case AppConstants.STATUS_HIRE_CANCELLED:
                    title = "Hire Cancelled";
                    body = "Your hire for " + jobTitle + " at " + employerDisplay + " was cancelled." + reasonSuffix;
                    break;
                case AppConstants.STATUS_ENDED:
                    title = "Employment Ended";
                    body = "Your employment for " + jobTitle + " at " + employerDisplay + " has ended." + reasonSuffix;
                    break;
                default:
                    title = "Application Status Updated";
                    body = "Your application for " + jobTitle + " is now " + AppConstants.getStudentStatusLabel(toStatus) + ".";
                    break;
            }
            specs.add(new NotificationSpec(
                    application.studentId, NotificationHelper.TYPE_STATUS_CHANGE, title, body, data));
            return specs;
        }

        if (AppConstants.ROLE_STUDENT.equals(actorRole)) {
            if (isBlank(application.employerId)) return specs;
            String title;
            String body;
            switch (toStatus) {
                case AppConstants.STATUS_WITHDRAWN:
                    title = "Application Withdrawn";
                    body = "An applicant withdrew their application for " + jobTitle + "." + reasonSuffix;
                    break;
                case AppConstants.STATUS_OFFER_ACCEPTED:
                    title = "Job Offer Accepted";
                    body = "An applicant accepted your offer for " + jobTitle + ". Confirm the hire to reserve the slot.";
                    break;
                case AppConstants.STATUS_OFFER_DECLINED:
                    title = "Job Offer Declined";
                    body = "An applicant declined your offer for " + jobTitle + "." + reasonSuffix;
                    break;
                case AppConstants.STATUS_ENDED:
                    title = "Student Resignation";
                    body = "An active student submitted a resignation for " + jobTitle + "." + reasonSuffix;
                    break;
                default:
                    title = "Applicant Update";
                    body = "An applicant updated their application for " + jobTitle + " to "
                            + AppConstants.getStudentStatusLabel(toStatus) + ".";
                    break;
            }
            specs.add(new NotificationSpec(
                    application.employerId, NotificationHelper.TYPE_STATUS_CHANGE, title, body, data));
            return specs;
        }

        if (AppConstants.ACTOR_SYSTEM.equals(actorRole)) {
            if (!isBlank(application.studentId)) {
                String title;
                String body;
                switch (toStatus) {
                    case AppConstants.STATUS_UNDER_REVIEW:
                        title = "Application Under Review";
                        body = "Your application for " + jobTitle + " is now under review.";
                        break;
                    case AppConstants.STATUS_REJECTED:
                        title = "Application Not Selected";
                        body = "Your application for " + jobTitle + " was closed." + reasonSuffix;
                        break;
                    case AppConstants.STATUS_OFFER_EXPIRED:
                        title = "Job Offer Expired";
                        body = "Your job offer for " + jobTitle + " expired because the response deadline passed.";
                        break;
                    case AppConstants.STATUS_OFFER_RESCINDED:
                        title = "Open Offer Closed";
                        body = "Your offer for " + jobTitle + " was closed." + reasonSuffix;
                        break;
                    case AppConstants.STATUS_JOB_CLOSED:
                        title = "Application Closed";
                        body = "Your application for " + jobTitle + " was closed." + reasonSuffix;
                        break;
                    case AppConstants.STATUS_ACTIVE:
                        title = "Employment Started";
                        body = "Your employment for " + jobTitle + " is now active.";
                        break;
                    case AppConstants.STATUS_ENDED:
                        title = "Contract Completed";
                        body = "Your employment for " + jobTitle + " has ended." + reasonSuffix;
                        break;
                    default:
                        title = "Application Status Updated";
                        body = "Your application for " + jobTitle + " is now " + AppConstants.getStudentStatusLabel(toStatus) + ".";
                        break;
                }
                specs.add(new NotificationSpec(
                        application.studentId, NotificationHelper.TYPE_STATUS_CHANGE, title, body, data));
            }
            if (!isBlank(application.employerId)
                    && (AppConstants.STATUS_OFFER_EXPIRED.equals(toStatus)
                    || AppConstants.STATUS_ENDED.equals(toStatus))) {
                String empTitle = AppConstants.STATUS_OFFER_EXPIRED.equals(toStatus)
                        ? "Sent Offer Expired"
                        : "Employment Contract Completed";
                String empBody = AppConstants.STATUS_OFFER_EXPIRED.equals(toStatus)
                        ? "An offer sent for " + jobTitle + " expired without acceptance."
                        : "A hire for " + jobTitle + " reached completion." + reasonSuffix;
                specs.add(new NotificationSpec(
                        application.employerId, NotificationHelper.TYPE_STATUS_CHANGE, empTitle, empBody, data));
            }
        }

        return specs;
    }

    @NonNull
    private static Map<String, Object> buildNotificationData(
            @NonNull Application application,
            @Nullable String fromStatus,
            @NonNull String toStatus,
            @Nullable String reason) {
        Map<String, Object> data = new HashMap<>();
        if (application.applicationId != null) data.put("applicationId", application.applicationId);
        if (application.jobId != null) data.put("jobId", application.jobId);
        if (application.jobTitle != null) data.put("jobTitle", application.jobTitle);
        if (application.employerId != null) data.put("employerId", application.employerId);
        if (application.employerName != null) data.put("businessName", application.employerName);
        if (application.studentId != null) data.put("studentId", application.studentId);
        data.put("status", toStatus);
        data.put("stage", toStatus);
        if (fromStatus != null) data.put("fromStatus", fromStatus);
        if (!isBlank(reason)) data.put("reason", reason.trim());
        if (application.interviewDate != null) {
            data.put("interviewDate", DateUtil.formatDate(application.interviewDate)
                    + " " + DateUtil.getShortTime(application.interviewDate));
        }
        return data;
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
            application.applicationId = doc.getId();
            if (!ApplicationStatusRules.canTransition(application.status, targetStatus, AppConstants.ACTOR_SYSTEM)) {
                continue;
            }
            if (opsInBatch >= 350) {
                batches.add(currentBatch);
                currentBatch = db.batch();
                opsInBatch = 0;
            }
            int addedOps = appendTransitionToBatch(currentBatch, application, targetStatus,
                    actorId, AppConstants.ACTOR_SYSTEM, reason, null, now);
            opsInBatch += addedOps;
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

    @NonNull
    private Task<Void> notifyHiredStudents(
            @NonNull List<DocumentSnapshot> documents,
            @NonNull String title,
            @NonNull String body) {
        FirebaseFirestore db = firestoreHelper.getDb();
        List<WriteBatch> batches = new ArrayList<>();
        WriteBatch currentBatch = db.batch();
        int opsInBatch = 0;

        for (DocumentSnapshot doc : documents) {
            Application application = doc.toObject(Application.class);
            if (application == null || isBlank(application.studentId)) continue;
            if (!AppConstants.STATUS_HIRED.equals(application.status)
                    && !AppConstants.STATUS_ACTIVE.equals(application.status)) {
                continue;
            }
            application.applicationId = doc.getId();
            if (opsInBatch >= 400) {
                batches.add(currentBatch);
                currentBatch = db.batch();
                opsInBatch = 0;
            }
            Map<String, Object> data = buildNotificationData(
                    application, application.status, application.status, null);
            NotificationHelper.addToBatch(
                    currentBatch,
                    application.studentId,
                    NotificationHelper.TYPE_JOB_NOTICE,
                    title,
                    body,
                    data);
            opsInBatch++;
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

    private int appendTransitionToBatch(
            @NonNull WriteBatch batch,
            @NonNull Application application,
            @NonNull String toStatus,
            @NonNull String actorId,
            @NonNull String actorRole,
            @Nullable String reason,
            @Nullable Map<String, Object> extraUpdates,
            @NonNull Date timestamp) {
        String applicationId = application.applicationId;
        String fromStatus = application.status;
        Map<String, Object> updates = new HashMap<>();
        updates.put("status", toStatus);

        if (!isBlank(reason)) {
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
                !isBlank(reason) ? reason.trim() : "",
                timestamp);
        batch.set(historyRef, historyEntry);

        int writesCount = 2;
        List<NotificationSpec> notifications =
                buildTransitionNotifications(application, fromStatus, toStatus, actorRole, reason);
        for (NotificationSpec spec : notifications) {
            if (NotificationHelper.addToBatch(
                    batch, spec.recipientUserId, spec.type, spec.title, spec.body, spec.data) != null) {
                writesCount++;
            }
        }
        return writesCount;
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.trim().isEmpty();
    }
}
