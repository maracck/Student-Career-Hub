package com.example.studentcareerhub.service.offer;

import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.service.schedule.MinorSafeguardChecker;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.NotificationHelper;
import com.example.studentcareerhub.util.SlotTransactionHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Coordinates Track G Firestore operations for sending/revising offers, student accept/decline/change-request,
 * hire confirmation with slot transactions & confirmation records, post-hire exits, slot reopening,
 * and lazy automatic transitions ({@code OFFER_EXPIRED}, {@code ACTIVE} on startDate, {@code ENDED} on endDate).
 */
public final class OfferHiringService {

    public interface OfferActionCallback {
        void onSuccess();
        void onError(@NonNull Exception exception);
    }

    public interface ConfirmHireCallback {
        void onSuccess(int updatedSlotsFilled, @NonNull String updatedJobState);
        void onError(@NonNull Exception exception);
    }

    public interface SlotActionCallback {
        void onSuccess(int updatedSlotsFilled, @NonNull String updatedJobState);
        void onError(@NonNull Exception exception);
    }

    public interface AutoTransitionCallback {
        void onChanged(@NonNull String newStatus);
        void onNoChange();
    }

    private OfferHiringService() {}

    public static void sendOrReviseOffer(
            @NonNull Application application,
            @NonNull Application.Offer candidateOffer,
            @NonNull String employerUid,
            @NonNull OfferActionCallback callback) {
        if (TextUtils.isEmpty(application.applicationId)
                || TextUtils.isEmpty(application.jobId)
                || TextUtils.isEmpty(application.studentId)) {
            callback.onError(new IllegalArgumentException("Missing application, job, or student ID."));
            return;
        }

        Date now = new Date();
        if (AppConstants.STATUS_OFFERED.equals(application.status) && application.isOfferExpired(now)) {
            ApplicationService.getInstance().expireOfferIfPast(application);
            callback.onError(new IllegalStateException("This offer has already expired."));
            return;
        }

        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        Task<DocumentSnapshot> jobTask = firestoreHelper.jobDoc(application.jobId).get();
        Task<DocumentSnapshot> studentTask = firestoreHelper.studentDoc(application.studentId).get();
        Task<QuerySnapshot> applicationsTask = firestoreHelper.applicationsCol()
                .whereEqualTo("jobId", application.jobId)
                .whereEqualTo("employerId", employerUid)
                .get();

        Tasks.whenAllComplete(jobTask, studentTask, applicationsTask)
                .addOnSuccessListener(completed -> {
                    if (!jobTask.isSuccessful() || jobTask.getResult() == null || !jobTask.getResult().exists()) {
                        callback.onError(new IllegalStateException("Could not load job details."));
                        return;
                    }
                    Job job = jobTask.getResult().toObject(Job.class);
                    if (job != null) job.jobId = jobTask.getResult().getId();

                    Student student = null;
                    if (studentTask.isSuccessful() && studentTask.getResult() != null && studentTask.getResult().exists()) {
                        student = studentTask.getResult().toObject(Student.class);
                        if (student != null) student.uid = studentTask.getResult().getId();
                    }

                    List<Application> jobApplications = new ArrayList<>();
                    if (applicationsTask.isSuccessful() && applicationsTask.getResult() != null) {
                        for (DocumentSnapshot doc : applicationsTask.getResult().getDocuments()) {
                            Application existing = doc.toObject(Application.class);
                            if (existing != null) {
                                existing.applicationId = doc.getId();
                                jobApplications.add(existing);
                            }
                        }
                    }

                    Date checkNow = new Date();
                    boolean isRevision = AppConstants.STATUS_OFFERED.equals(application.status)
                            && !application.isOfferExpired(checkNow);

                    OfferHiringPolicy.SlotCapResult slotCap = OfferHiringPolicy.evaluateOfferSlotCap(
                            job,
                            jobApplications,
                            isRevision ? application.applicationId : null,
                            checkNow);

                    for (Application expiredOffer : slotCap.expiredOffersToClose) {
                        ApplicationService.getInstance().expireOfferIfPast(expiredOffer);
                    }

                    if (!slotCap.allowed) {
                        callback.onError(new IllegalStateException(
                                slotCap.blockMessage != null ? slotCap.blockMessage : "Offer limit reached."));
                        return;
                    }

                    MinorSafeguardChecker.SafeguardResult safeguardResult =
                            MinorSafeguardChecker.checkOfferTerms(student, job, candidateOffer, checkNow);
                    if (!safeguardResult.allowed) {
                        callback.onError(new IllegalStateException(safeguardResult.employerSafeSummary()));
                        return;
                    }

                    candidateOffer.offeredAt = checkNow;
                    candidateOffer.changeRequestNote = null;
                    candidateOffer.studentAcceptedAt = null;
                    candidateOffer.employerConfirmedAt = null;

                    Map<String, Object> offerFieldUpdates = new HashMap<>();
                    offerFieldUpdates.put("offer", candidateOffer);
                    offerFieldUpdates.put("workDays", candidateOffer.workDays != null
                            ? new ArrayList<>(candidateOffer.workDays) : new ArrayList<>());
                    offerFieldUpdates.put("startTime", candidateOffer.startTime);
                    offerFieldUpdates.put("endTime", candidateOffer.endTime);
                    offerFieldUpdates.put("startDate", candidateOffer.startDate);
                    offerFieldUpdates.put("hoursPerWeek", candidateOffer.hoursPerWeek);

                    String jobTitle = !TextUtils.isEmpty(application.jobTitle)
                            ? application.jobTitle
                            : (job != null && !TextUtils.isEmpty(job.title) ? job.title : "the job");

                    if (isRevision) {
                        firestoreHelper.applicationDoc(application.applicationId)
                                .update(offerFieldUpdates)
                                .addOnSuccessListener(unused -> {
                                    Map<String, Object> notifData = buildApplicationNotificationData(application);
                                    NotificationHelper.send(
                                            application.studentId,
                                            NotificationHelper.TYPE_STATUS_CHANGE,
                                            "Revised Job Offer",
                                            "The employer revised your job offer for " + jobTitle + ". Review the updated terms.",
                                            notifData);
                                    AuditLogger.log(
                                            employerUid,
                                            AppConstants.ROLE_EMPLOYER,
                                            AppConstants.AUDIT_OFFER_SENT,
                                            "APPLICATION",
                                            application.applicationId,
                                            "Revised offer for " + jobTitle);
                                    callback.onSuccess();
                                })
                                .addOnFailureListener(callback::onError);
                    } else {
                        // Persist offer terms first because ApplicationService.changeStatus reads the
                        // document and validates application.offer.expiresAt before applying extraUpdates.
                        firestoreHelper.applicationDoc(application.applicationId)
                                .update(offerFieldUpdates)
                                .addOnSuccessListener(unused -> ApplicationService.getInstance().changeStatus(
                                        application.applicationId,
                                        AppConstants.STATUS_OFFERED,
                                        employerUid,
                                        AppConstants.ROLE_EMPLOYER,
                                        null,
                                        null,
                                        new ApplicationService.StatusChangeCallback() {
                                            @Override
                                            public void onSuccess() {
                                                AuditLogger.log(
                                                        employerUid,
                                                        AppConstants.ROLE_EMPLOYER,
                                                        AppConstants.AUDIT_OFFER_SENT,
                                                        "APPLICATION",
                                                        application.applicationId,
                                                        "Sent offer for " + jobTitle);
                                                callback.onSuccess();
                                            }

                                            @Override
                                            public void onError(@NonNull Exception exception) {
                                                callback.onError(exception);
                                            }
                                        }))
                                .addOnFailureListener(callback::onError);
                    }
                })
                .addOnFailureListener(callback::onError);
    }

    public static void acceptOffer(
            @NonNull Application application,
            @NonNull String studentUid,
            @NonNull OfferActionCallback callback) {
        if (TextUtils.isEmpty(application.applicationId)) {
            callback.onError(new IllegalArgumentException("applicationId is required."));
            return;
        }
        Date now = new Date();
        Map<String, Object> extraUpdates = new HashMap<>();
        extraUpdates.put("offer.studentAcceptedAt", now);
        extraUpdates.put("offer.changeRequestNote", null);

        ApplicationService.getInstance().changeStatus(
                application.applicationId,
                AppConstants.STATUS_OFFER_ACCEPTED,
                studentUid,
                AppConstants.ROLE_STUDENT,
                null,
                extraUpdates,
                new ApplicationService.StatusChangeCallback() {
                    @Override
                    public void onSuccess() {
                        String jobTitle = !TextUtils.isEmpty(application.jobTitle) ? application.jobTitle : "job";
                        AuditLogger.log(
                                studentUid,
                                AppConstants.ROLE_STUDENT,
                                AppConstants.AUDIT_OFFER_ACCEPTED,
                                "APPLICATION",
                                application.applicationId,
                                "Accepted offer for " + jobTitle);
                        callback.onSuccess();
                    }

                    @Override
                    public void onError(@NonNull Exception exception) {
                        callback.onError(exception);
                    }
                });
    }

    public static void declineOffer(
            @NonNull Application application,
            @NonNull String studentUid,
            @Nullable String reason,
            @NonNull OfferActionCallback callback) {
        if (TextUtils.isEmpty(application.applicationId)) {
            callback.onError(new IllegalArgumentException("applicationId is required."));
            return;
        }
        String trimmedReason = reason != null ? reason.trim() : "";
        ApplicationService.getInstance().changeStatus(
                application.applicationId,
                AppConstants.STATUS_OFFER_DECLINED,
                studentUid,
                AppConstants.ROLE_STUDENT,
                trimmedReason,
                null,
                new ApplicationService.StatusChangeCallback() {
                    @Override
                    public void onSuccess() {
                        String jobTitle = !TextUtils.isEmpty(application.jobTitle) ? application.jobTitle : "job";
                        String details = trimmedReason.isEmpty()
                                ? "Declined offer for " + jobTitle
                                : "Declined offer for " + jobTitle + ": " + trimmedReason;
                        AuditLogger.log(
                                studentUid,
                                AppConstants.ROLE_STUDENT,
                                AppConstants.AUDIT_OFFER_DECLINED,
                                "APPLICATION",
                                application.applicationId,
                                details);
                        callback.onSuccess();
                    }

                    @Override
                    public void onError(@NonNull Exception exception) {
                        callback.onError(exception);
                    }
                });
    }

    public static void requestOfferChanges(
            @NonNull Application application,
            @NonNull String studentUid,
            @NonNull String note,
            @NonNull OfferActionCallback callback) {
        if (TextUtils.isEmpty(application.applicationId)) {
            callback.onError(new IllegalArgumentException("applicationId is required."));
            return;
        }
        String trimmedNote = note.trim();
        if (trimmedNote.isEmpty()) {
            callback.onError(new IllegalArgumentException("Please enter what changes you are requesting."));
            return;
        }
        FirestoreHelper.getInstance().applicationDoc(application.applicationId)
                .update("offer.changeRequestNote", trimmedNote)
                .addOnSuccessListener(unused -> {
                    String jobTitle = !TextUtils.isEmpty(application.jobTitle) ? application.jobTitle : "your job posting";
                    if (!TextUtils.isEmpty(application.employerId)) {
                        Map<String, Object> notifData = buildApplicationNotificationData(application);
                        NotificationHelper.send(
                                application.employerId,
                                NotificationHelper.TYPE_UPDATE_REQUEST,
                                "Offer Changes Requested",
                                "An applicant requested changes to the offer for " + jobTitle + ": " + trimmedNote,
                                notifData);
                    }
                    callback.onSuccess();
                })
                .addOnFailureListener(callback::onError);
    }

    public static void confirmHire(
            @NonNull Application application,
            @NonNull String employerUid,
            @NonNull ConfirmHireCallback callback) {
        if (TextUtils.isEmpty(application.applicationId) || TextUtils.isEmpty(application.jobId)) {
            callback.onError(new IllegalArgumentException("Missing application or job ID."));
            return;
        }

        Date confirmedAt = new Date();
        Application.Offer confirmedRecord =
                OfferHiringPolicy.buildConfirmedOfferRecord(application, confirmedAt);
        Map<String, Object> extraAppUpdates = new HashMap<>();
        extraAppUpdates.put("confirmedOfferRecord", confirmedRecord);
        extraAppUpdates.put("offer.employerConfirmedAt", confirmedAt);

        ApplicationService.getInstance().confirmHireWithSlotIncrement(
                application.jobId,
                application.applicationId,
                employerUid,
                "Hire confirmed by employer",
                extraAppUpdates,
                new SlotTransactionHelper.SlotCallback() {
                    @Override
                    public void onSuccess(int updatedSlotsFilled, @NonNull String updatedJobState) {
                        if (AppConstants.JOB_STATE_FILLED.equals(updatedJobState)) {
                            ApplicationService.getInstance().handleJobFilled(application.jobId);
                        }
                        callback.onSuccess(updatedSlotsFilled, updatedJobState);
                    }

                    @Override
                    public void onError(@NonNull Exception exception) {
                        callback.onError(exception);
                    }
                });
    }

    public static void cancelHire(
            @NonNull Application application,
            @NonNull String employerUid,
            @NonNull String reason,
            @NonNull SlotActionCallback callback) {
        if (TextUtils.isEmpty(application.applicationId) || TextUtils.isEmpty(application.jobId)) {
            callback.onError(new IllegalArgumentException("Missing application or job ID."));
            return;
        }
        ApplicationService.getInstance().changeStatus(
                application.applicationId,
                AppConstants.STATUS_HIRE_CANCELLED,
                employerUid,
                AppConstants.ROLE_EMPLOYER,
                reason,
                null,
                new ApplicationService.StatusChangeCallback() {
                    @Override
                    public void onSuccess() {
                        SlotTransactionHelper.decrementSlotAndMaybeReopen(
                                application.jobId,
                                true,
                                new SlotTransactionHelper.SlotCallback() {
                                    @Override
                                    public void onSuccess(int updatedSlotsFilled, @NonNull String updatedJobState) {
                                        callback.onSuccess(updatedSlotsFilled, updatedJobState);
                                    }

                                    @Override
                                    public void onError(@NonNull Exception exception) {
                                        callback.onError(exception);
                                    }
                                });
                    }

                    @Override
                    public void onError(@NonNull Exception exception) {
                        callback.onError(exception);
                    }
                });
    }

    public static void backOutBeforeStart(
            @NonNull Application application,
            @NonNull String studentUid,
            @NonNull String reason,
            @NonNull SlotActionCallback callback) {
        if (TextUtils.isEmpty(application.applicationId) || TextUtils.isEmpty(application.jobId)) {
            callback.onError(new IllegalArgumentException("Missing application or job ID."));
            return;
        }
        ApplicationService.getInstance().changeStatus(
                application.applicationId,
                AppConstants.STATUS_WITHDRAWN,
                studentUid,
                AppConstants.ROLE_STUDENT,
                reason,
                null,
                new ApplicationService.StatusChangeCallback() {
                    @Override
                    public void onSuccess() {
                        FirestoreHelper.getInstance().jobDoc(application.jobId).get()
                                .addOnSuccessListener(jobSnap -> {
                                    Job job = jobSnap != null ? jobSnap.toObject(Job.class) : null;
                                    if (job == null || job.slotsFilled <= 0) {
                                        String currentState = job != null && job.jobState != null
                                                ? job.jobState : AppConstants.JOB_STATE_ACTIVE;
                                        callback.onSuccess(0, currentState);
                                        return;
                                    }
                                    SlotTransactionHelper.decrementSlotAndMaybeReopen(
                                            application.jobId,
                                            true,
                                            new SlotTransactionHelper.SlotCallback() {
                                                @Override
                                                public void onSuccess(int updatedSlotsFilled, @NonNull String updatedJobState) {
                                                    callback.onSuccess(updatedSlotsFilled, updatedJobState);
                                                }

                                                @Override
                                                public void onError(@NonNull Exception exception) {
                                                    callback.onError(exception);
                                                }
                                            });
                                })
                                .addOnFailureListener(callback::onError);
                    }

                    @Override
                    public void onError(@NonNull Exception exception) {
                        callback.onError(exception);
                    }
                });
    }

    public static void reopenSlot(
            @NonNull Application application,
            @NonNull String employerUid,
            @NonNull SlotActionCallback callback) {
        if (TextUtils.isEmpty(application.applicationId) || TextUtils.isEmpty(application.jobId)) {
            callback.onError(new IllegalArgumentException("Missing application or job ID."));
            return;
        }
        if (!OfferHiringPolicy.canReopenSlotForEndedApplication(application)) {
            callback.onError(new IllegalStateException("This ended hire is not eligible for slot reopening."));
            return;
        }

        Date now = new Date();
        if (AppConstants.STATUS_OFFERED.equals(application.status) && application.isOfferExpired(now)) {
            ApplicationService.getInstance().expireOfferIfPast(application);
            callback.onError(new IllegalStateException("This offer has already expired."));
            return;
        }

        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        Task<DocumentSnapshot> appTask = firestoreHelper.applicationDoc(application.applicationId).get();
        Task<DocumentSnapshot> jobTask = firestoreHelper.jobDoc(application.jobId).get();

        Tasks.whenAllComplete(appTask, jobTask)
                .addOnSuccessListener(completed -> {
                    DocumentSnapshot appSnap = appTask.isSuccessful() ? appTask.getResult() : null;
                    DocumentSnapshot jobSnap = jobTask.isSuccessful() ? jobTask.getResult() : null;
                    if (appSnap == null || !appSnap.exists() || jobSnap == null || !jobSnap.exists()) {
                        callback.onError(new IllegalStateException("Unable to load application or job."));
                        return;
                    }
                    if (appSnap.get("slotReopenedAt") != null) {
                        callback.onError(new IllegalStateException("The slot for this ended hire was already reopened."));
                        return;
                    }
                    Job job = jobSnap.toObject(Job.class);
                    if (job == null || job.slotsFilled <= 0) {
                        callback.onError(new IllegalStateException("No filled slot is available to reopen on this job."));
                        return;
                    }

                    SlotTransactionHelper.decrementSlotAndMaybeReopen(
                            application.jobId,
                            true,
                            new SlotTransactionHelper.SlotCallback() {
                                @Override
                                public void onSuccess(int updatedSlotsFilled, @NonNull String updatedJobState) {
                                    firestoreHelper.applicationDoc(application.applicationId)
                                            .update("slotReopenedAt", new Date());
                                    AuditLogger.log(
                                            employerUid,
                                            AppConstants.ROLE_EMPLOYER,
                                            AppConstants.AUDIT_SLOT_REOPENED,
                                            "JOB",
                                            application.jobId,
                                            "Reopened slot after ended application " + application.applicationId);
                                    callback.onSuccess(updatedSlotsFilled, updatedJobState);
                                }

                                @Override
                                public void onError(@NonNull Exception exception) {
                                    callback.onError(exception);
                                }
                            });
                })
                .addOnFailureListener(callback::onError);
    }

    public static void syncAutomaticEmploymentTransitions(
            @Nullable Application application,
            @Nullable Job job,
            @NonNull AutoTransitionCallback callback) {
        if (application == null || TextUtils.isEmpty(application.applicationId)) {
            callback.onNoChange();
            return;
        }
        Date now = new Date();
        String actorId = AuthHelper.getCurrentUid() != null
                ? AuthHelper.getCurrentUid()
                : AppConstants.ACTOR_SYSTEM;

        if (AppConstants.STATUS_OFFERED.equals(application.status) && application.isOfferExpired(now)) {
            ApplicationService.getInstance().expireOfferIfPast(
                    application,
                    new ApplicationService.StatusChangeCallback() {
                        @Override
                        public void onSuccess() {
                            callback.onChanged(AppConstants.STATUS_OFFER_EXPIRED);
                        }

                        @Override
                        public void onError(@NonNull Exception exception) {
                            callback.onNoChange();
                        }
                    });
            return;
        }

        if (OfferHiringPolicy.shouldAutoStartHire(application, now)) {
            ApplicationService.getInstance().changeStatus(
                    application.applicationId,
                    AppConstants.STATUS_ACTIVE,
                    actorId,
                    AppConstants.ACTOR_SYSTEM,
                    "Employment start date reached",
                    null,
                    new ApplicationService.StatusChangeCallback() {
                        @Override
                        public void onSuccess() {
                            callback.onChanged(AppConstants.STATUS_ACTIVE);
                        }

                        @Override
                        public void onError(@NonNull Exception exception) {
                            callback.onNoChange();
                        }
                    });
            return;
        }

        if (OfferHiringPolicy.shouldAutoCompleteContract(application, job, now)) {
            ApplicationService.getInstance().changeStatus(
                    application.applicationId,
                    AppConstants.STATUS_ENDED,
                    actorId,
                    AppConstants.ACTOR_SYSTEM,
                    AppConstants.END_REASON_CONTRACT_COMPLETED,
                    null,
                    new ApplicationService.StatusChangeCallback() {
                        @Override
                        public void onSuccess() {
                            callback.onChanged(AppConstants.STATUS_ENDED);
                        }

                        @Override
                        public void onError(@NonNull Exception exception) {
                            callback.onNoChange();
                        }
                    });
            return;
        }

        callback.onNoChange();
    }

    @NonNull
    private static Map<String, Object> buildApplicationNotificationData(@NonNull Application application) {
        Map<String, Object> data = new HashMap<>();
        if (application.applicationId != null) data.put("applicationId", application.applicationId);
        if (application.jobId != null) data.put("jobId", application.jobId);
        if (application.jobTitle != null) data.put("jobTitle", application.jobTitle);
        if (application.employerId != null) data.put("employerId", application.employerId);
        if (application.employerName != null) data.put("businessName", application.employerName);
        if (application.studentId != null) data.put("studentId", application.studentId);
        if (application.status != null) {
            data.put("status", application.status);
            data.put("stage", application.status);
        }
        return data;
    }
}
