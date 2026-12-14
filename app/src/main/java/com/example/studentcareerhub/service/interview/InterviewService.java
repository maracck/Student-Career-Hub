package com.example.studentcareerhub.service.interview;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Interview;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.service.schedule.ScheduleConflictChecker;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.ConversationHelper;
import com.example.studentcareerhub.util.NotificationHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Coordinates multi-round interview operations under {@code /applications/{id}/interviews}.
 * Status transitions always go through {@link ApplicationService} without duplicate status audit logs;
 * non-status interview actions are logged via {@link AuditLogger}.
 */
public final class InterviewService {

    public static final String AUDIT_INTERVIEW_ROUND_PROPOSED = "INTERVIEW_ROUND_PROPOSED";
    public static final String AUDIT_INTERVIEW_RESCHEDULE_UPDATED = "INTERVIEW_RESCHEDULE_UPDATED";
    public static final String AUDIT_INTERVIEW_SLOT_CONFIRMED = "INTERVIEW_SLOT_CONFIRMED";
    public static final String AUDIT_INTERVIEW_RESCHEDULE_REQUESTED = "INTERVIEW_RESCHEDULE_REQUESTED";
    public static final String AUDIT_INTERVIEW_ROUND_COMPLETED = "INTERVIEW_ROUND_COMPLETED";
    public static final String AUDIT_INTERVIEW_FEEDBACK_SAVED = "INTERVIEW_FEEDBACK_SAVED";

    public interface RoundsCallback {
        void onLoaded(@NonNull List<Interview> interviews);
        void onError(@NonNull Exception exception);
    }

    public interface ActionCallback {
        void onSuccess();
        void onError(@NonNull Exception exception);
    }

    public interface OtherSlotsCallback {
        void onLoaded(@NonNull List<ScheduleConflictChecker.InterviewSlot> otherSlots);
    }

    private InterviewService() {}

    /**
     * Loads all interview rounds for an application ordered by roundNumber ascending.
     */
    public static void loadRounds(
            @NonNull String applicationId,
            @NonNull RoundsCallback callback) {
        if (TextUtils.isEmpty(applicationId)) {
            callback.onError(new IllegalArgumentException("applicationId is required."));
            return;
        }
        FirestoreHelper.getInstance().interviewsCol(applicationId)
                .orderBy("roundNumber", Query.Direction.ASCENDING)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    List<Interview> interviews = parseInterviewList(querySnapshot);
                    callback.onLoaded(interviews);
                })
                .addOnFailureListener(callback::onError);
    }

    /**
     * Proposes a new interview round (Round 1 or Round 2+), moving the application to
     * {@code INTERVIEW_SCHEDULED} via {@link ApplicationService} when transitioning from an earlier stage,
     * or updating {@code interviewDate} directly when adding Round 2+ while already scheduled.
     */
    public static void proposeNewRound(
            @NonNull Application application,
            @NonNull Interview interviewDraft,
            @NonNull ActionCallback callback) {
        if (TextUtils.isEmpty(application.applicationId)) {
            callback.onError(new IllegalArgumentException("Application ID is missing."));
            return;
        }
        if (interviewDraft.proposedSlots == null || interviewDraft.proposedSlots.isEmpty()) {
            callback.onError(new IllegalArgumentException("Add at least one proposed time slot."));
            return;
        }

        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        DocumentReference roundRef = firestoreHelper.interviewsCol(application.applicationId).document();
        interviewDraft.interviewId = roundRef.getId();
        interviewDraft.status = Interview.STATUS_PROPOSED;
        interviewDraft.selectedSlot = null;
        interviewDraft.rescheduleNote = null;
        interviewDraft.createdAt = new Date();
        if (interviewDraft.durationMinutes <= 0) {
            interviewDraft.durationMinutes = Interview.DEFAULT_DURATION_MINUTES;
        }

        Date firstProposedSlot = interviewDraft.proposedSlots.get(0);
        String employerUid = resolveCurrentUid();

        roundRef.set(interviewDraft)
                .addOnSuccessListener(unused -> {
                    if (ApplicationStatusRules.canTransition(
                            application.status,
                            AppConstants.STATUS_INTERVIEW_SCHEDULED,
                            AppConstants.ROLE_EMPLOYER)) {
                        Map<String, Object> extraUpdates = new HashMap<>();
                        extraUpdates.put("interviewDate", firstProposedSlot);
                        ApplicationService.getInstance().changeStatus(
                                application.applicationId,
                                AppConstants.STATUS_INTERVIEW_SCHEDULED,
                                employerUid,
                                AppConstants.ROLE_EMPLOYER,
                                null,
                                extraUpdates,
                                new ApplicationService.StatusChangeCallback() {
                                    @Override
                                    public void onSuccess() {
                                        ConversationHelper.autoPostInterviewMessage(
                                                application,
                                                InterviewMessageFormatter.formatProposalMessage(
                                                        application, interviewDraft));
                                        callback.onSuccess();
                                    }

                                    @Override
                                    public void onError(@NonNull Exception exception) {
                                        callback.onError(exception);
                                    }
                                });
                    } else if (AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(application.status)) {
                        Map<String, Object> updates = new HashMap<>();
                        updates.put("interviewDate", firstProposedSlot);
                        firestoreHelper.applicationDoc(application.applicationId)
                                .update(updates)
                                .addOnSuccessListener(appUpdated -> {
                                    AuditLogger.log(
                                            employerUid,
                                            AppConstants.ROLE_EMPLOYER,
                                            AUDIT_INTERVIEW_ROUND_PROPOSED,
                                            "APPLICATION",
                                            application.applicationId,
                                            "Proposed interview round " + interviewDraft.roundNumber);
                                    sendStudentNotification(
                                            application,
                                            "Interview Round " + interviewDraft.roundNumber + " Proposed",
                                            "New interview time slots were proposed for "
                                                    + resolveJobTitle(application) + ".");
                                    ConversationHelper.autoPostInterviewMessage(
                                            application,
                                            InterviewMessageFormatter.formatProposalMessage(
                                                    application, interviewDraft));
                                    callback.onSuccess();
                                })
                                .addOnFailureListener(callback::onError);
                    } else {
                        callback.onError(new IllegalStateException(
                                "Cannot propose an interview from status " + application.status + "."));
                    }
                })
                .addOnFailureListener(callback::onError);
    }

    /**
     * Updates an existing round (for example after a student reschedule request) with new proposed slots.
     */
    public static void updateRescheduledRound(
            @NonNull Application application,
            @NonNull Interview existingInterview,
            @NonNull Interview updatedFields,
            @NonNull ActionCallback callback) {
        if (TextUtils.isEmpty(application.applicationId)
                || TextUtils.isEmpty(existingInterview.interviewId)) {
            callback.onError(new IllegalArgumentException("Missing application or interview round ID."));
            return;
        }
        if (updatedFields.proposedSlots == null || updatedFields.proposedSlots.isEmpty()) {
            callback.onError(new IllegalArgumentException("Add at least one proposed time slot."));
            return;
        }

        Date firstProposedSlot = updatedFields.proposedSlots.get(0);
        int durationMinutes = updatedFields.getEffectiveDurationMinutes();
        Map<String, Object> roundUpdates = new HashMap<>();
        roundUpdates.put("mode", updatedFields.mode);
        roundUpdates.put("locationOrLink", updatedFields.locationOrLink);
        roundUpdates.put("contactPerson", updatedFields.contactPerson);
        roundUpdates.put("whatToBring", updatedFields.whatToBring);
        roundUpdates.put("durationMinutes", durationMinutes);
        roundUpdates.put("proposedSlots", updatedFields.proposedSlots);
        roundUpdates.put("selectedSlot", null);
        roundUpdates.put("status", Interview.STATUS_PROPOSED);
        roundUpdates.put("rescheduleNote", null);
        if (updatedFields.privateEmployerFeedback != null) {
            roundUpdates.put("privateEmployerFeedback", updatedFields.privateEmployerFeedback);
        }

        updatedFields.roundNumber = existingInterview.roundNumber;
        updatedFields.interviewId = existingInterview.interviewId;
        updatedFields.status = Interview.STATUS_PROPOSED;

        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        String employerUid = resolveCurrentUid();

        firestoreHelper.interviewsCol(application.applicationId)
                .document(existingInterview.interviewId)
                .update(roundUpdates)
                .addOnSuccessListener(unused -> {
                    Map<String, Object> appUpdates = new HashMap<>();
                    appUpdates.put("interviewDate", firstProposedSlot);
                    firestoreHelper.applicationDoc(application.applicationId)
                            .update(appUpdates)
                            .addOnSuccessListener(appUpdated -> {
                                AuditLogger.log(
                                        employerUid,
                                        AppConstants.ROLE_EMPLOYER,
                                        AUDIT_INTERVIEW_RESCHEDULE_UPDATED,
                                        "APPLICATION",
                                        application.applicationId,
                                        "Proposed new slots for round " + existingInterview.roundNumber);
                                sendStudentNotification(
                                        application,
                                        "New Interview Slots Proposed",
                                        "Updated slots for Round " + existingInterview.roundNumber
                                                + " of " + resolveJobTitle(application) + " are ready.");
                                ConversationHelper.autoPostInterviewMessage(
                                        application,
                                        InterviewMessageFormatter.formatProposalMessage(
                                                application, updatedFields));
                                callback.onSuccess();
                            })
                            .addOnFailureListener(callback::onError);
                })
                .addOnFailureListener(callback::onError);
    }

    /**
     * Saves optional private employer feedback on a specific interview round.
     */
    public static void savePrivateFeedback(
            @NonNull String applicationId,
            @NonNull String interviewId,
            @Nullable String feedback,
            @NonNull ActionCallback callback) {
        if (TextUtils.isEmpty(applicationId) || TextUtils.isEmpty(interviewId)) {
            callback.onError(new IllegalArgumentException("Missing application or interview round ID."));
            return;
        }
        String trimmedFeedback = feedback != null ? feedback.trim() : "";
        FirestoreHelper.getInstance().interviewsCol(applicationId)
                .document(interviewId)
                .update("privateEmployerFeedback", trimmedFeedback)
                .addOnSuccessListener(unused -> {
                    AuditLogger.log(
                            resolveCurrentUid(),
                            AppConstants.ROLE_EMPLOYER,
                            AUDIT_INTERVIEW_FEEDBACK_SAVED,
                            "APPLICATION",
                            applicationId,
                            "Updated private interview feedback for round " + interviewId);
                    callback.onSuccess();
                })
                .addOnFailureListener(callback::onError);
    }

    /**
     * Marks a single interview round completed while keeping {@code application.status} at
     * {@code INTERVIEW_SCHEDULED} so the employer can propose a subsequent round.
     */
    public static void markSingleRoundCompleted(
            @NonNull Application application,
            @NonNull Interview interview,
            @Nullable String privateFeedback,
            @NonNull ActionCallback callback) {
        if (TextUtils.isEmpty(application.applicationId)
                || TextUtils.isEmpty(interview.interviewId)) {
            callback.onError(new IllegalArgumentException("Missing application or interview round ID."));
            return;
        }
        Map<String, Object> updates = new HashMap<>();
        updates.put("status", Interview.STATUS_COMPLETED);
        if (privateFeedback != null) {
            updates.put("privateEmployerFeedback", privateFeedback.trim());
        }

        FirestoreHelper.getInstance().interviewsCol(application.applicationId)
                .document(interview.interviewId)
                .update(updates)
                .addOnSuccessListener(unused -> {
                    AuditLogger.log(
                            resolveCurrentUid(),
                            AppConstants.ROLE_EMPLOYER,
                            AUDIT_INTERVIEW_ROUND_COMPLETED,
                            "APPLICATION",
                            application.applicationId,
                            "Completed interview round " + interview.roundNumber);
                    sendStudentNotification(
                            application,
                            "Interview Round " + interview.roundNumber + " Completed",
                            "Round " + interview.roundNumber + " for "
                                    + resolveJobTitle(application) + " was marked completed.");
                    ConversationHelper.autoPostInterviewMessage(
                            application,
                            InterviewMessageFormatter.formatCompletedMessage(application, interview));
                    callback.onSuccess();
                })
                .addOnFailureListener(callback::onError);
    }

    /**
     * Confirms a student's chosen slot on an interview round, schedules a local WorkManager reminder,
     * notifies the employer, and auto-posts the confirmed slot into chat.
     */
    public static void confirmSlot(
            @NonNull Context context,
            @NonNull Application application,
            @NonNull Interview interview,
            @NonNull Date chosenSlot,
            @NonNull ActionCallback callback) {
        if (TextUtils.isEmpty(application.applicationId)
                || TextUtils.isEmpty(interview.interviewId)) {
            callback.onError(new IllegalArgumentException("Missing application or interview round ID."));
            return;
        }

        Map<String, Object> roundUpdates = new HashMap<>();
        roundUpdates.put("selectedSlot", chosenSlot);
        roundUpdates.put("status", Interview.STATUS_CONFIRMED);
        roundUpdates.put("rescheduleNote", null);

        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        String studentUid = resolveCurrentUid();

        firestoreHelper.interviewsCol(application.applicationId)
                .document(interview.interviewId)
                .update(roundUpdates)
                .addOnSuccessListener(unused -> {
                    firestoreHelper.applicationDoc(application.applicationId)
                            .update("interviewDate", chosenSlot)
                            .addOnSuccessListener(appUpdated -> {
                                interview.selectedSlot = chosenSlot;
                                interview.status = Interview.STATUS_CONFIRMED;
                                InterviewReminderScheduler.scheduleReminder(context, application, interview);

                                AuditLogger.log(
                                        studentUid,
                                        AppConstants.ROLE_STUDENT,
                                        AUDIT_INTERVIEW_SLOT_CONFIRMED,
                                        "APPLICATION",
                                        application.applicationId,
                                        "Confirmed interview round " + interview.roundNumber);

                                SimpleDateFormat formatter = new SimpleDateFormat(
                                        "MMM d, yyyy 'at' h:mm a", Locale.getDefault());
                                sendEmployerNotification(
                                        application,
                                        "Interview Slot Confirmed",
                                        "Applicant confirmed Round " + interview.roundNumber
                                                + " for " + resolveJobTitle(application)
                                                + " on " + formatter.format(chosenSlot) + ".");

                                ConversationHelper.autoPostInterviewMessage(
                                        application,
                                        InterviewMessageFormatter.formatSlotConfirmedMessage(
                                                application, interview));
                                callback.onSuccess();
                            })
                            .addOnFailureListener(callback::onError);
                })
                .addOnFailureListener(callback::onError);
    }

    /**
     * Marks a round as {@code RESCHEDULE_REQUESTED}, cancels any pending local reminder for that round,
     * notifies the employer, and auto-posts the request into chat.
     */
    public static void requestReschedule(
            @NonNull Context context,
            @NonNull Application application,
            @NonNull Interview interview,
            @NonNull String rescheduleNote,
            @NonNull ActionCallback callback) {
        if (TextUtils.isEmpty(application.applicationId)
                || TextUtils.isEmpty(interview.interviewId)) {
            callback.onError(new IllegalArgumentException("Missing application or interview round ID."));
            return;
        }
        String trimmedNote = rescheduleNote.trim();
        Map<String, Object> roundUpdates = new HashMap<>();
        roundUpdates.put("status", Interview.STATUS_RESCHEDULE_REQUESTED);
        roundUpdates.put("rescheduleNote", trimmedNote);

        FirestoreHelper.getInstance().interviewsCol(application.applicationId)
                .document(interview.interviewId)
                .update(roundUpdates)
                .addOnSuccessListener(unused -> {
                    InterviewReminderScheduler.cancelReminder(
                            context, application.applicationId, interview.interviewId);

                    AuditLogger.log(
                            resolveCurrentUid(),
                            AppConstants.ROLE_STUDENT,
                            AUDIT_INTERVIEW_RESCHEDULE_REQUESTED,
                            "APPLICATION",
                            application.applicationId,
                            "Requested reschedule for round " + interview.roundNumber);

                    sendEmployerNotification(
                            application,
                            "Interview Reschedule Requested",
                            "An applicant requested to reschedule Round " + interview.roundNumber
                                    + " for " + resolveJobTitle(application) + ".");

                    ConversationHelper.autoPostInterviewMessage(
                            application,
                            InterviewMessageFormatter.formatRescheduleRequestMessage(
                                    application, interview, trimmedNote));
                    callback.onSuccess();
                })
                .addOnFailureListener(callback::onError);
    }

    /**
     * Updates any active rounds ({@code PROPOSED}, {@code CONFIRMED}, {@code RESCHEDULE_REQUESTED})
     * to {@code targetInterviewStatus} prior to an application-level transition via {@link ApplicationService}.
     */
    @NonNull
    public static Task<Void> markActiveRoundsStatus(
            @NonNull String applicationId,
            @NonNull String targetInterviewStatus,
            @Nullable String privateFeedback,
            @Nullable String cancelReason) {
        if (TextUtils.isEmpty(applicationId)) {
            return Tasks.forResult(null);
        }
        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        return firestoreHelper.interviewsCol(applicationId)
                .orderBy("roundNumber", Query.Direction.ASCENDING)
                .get()
                .continueWithTask(task -> {
                    if (!task.isSuccessful() || task.getResult() == null) {
                        return Tasks.forResult(null);
                    }
                    List<Interview> rounds = parseInterviewList(task.getResult());
                    WriteBatch batch = firestoreHelper.getDb().batch();
                    boolean hasUpdates = false;
                    Interview lastActiveRound = null;
                    for (Interview round : rounds) {
                        if (round == null || TextUtils.isEmpty(round.interviewId)) continue;
                        if (isActiveRoundStatus(round.status)) {
                            lastActiveRound = round;
                            Map<String, Object> roundUpdates = new HashMap<>();
                            roundUpdates.put("status", targetInterviewStatus);
                            if (!TextUtils.isEmpty(cancelReason)
                                    && Interview.STATUS_CANCELLED.equals(targetInterviewStatus)) {
                                roundUpdates.put("cancelReason", cancelReason.trim());
                            }
                            batch.update(
                                    firestoreHelper.interviewsCol(applicationId).document(round.interviewId),
                                    roundUpdates);
                            hasUpdates = true;
                        }
                    }
                    if (!TextUtils.isEmpty(privateFeedback)) {
                        Interview feedbackTarget = lastActiveRound != null
                                ? lastActiveRound
                                : (!rounds.isEmpty() ? rounds.get(rounds.size() - 1) : null);
                        if (feedbackTarget != null && !TextUtils.isEmpty(feedbackTarget.interviewId)) {
                            batch.update(
                                    firestoreHelper.interviewsCol(applicationId)
                                            .document(feedbackTarget.interviewId),
                                    "privateEmployerFeedback",
                                    privateFeedback.trim());
                            hasUpdates = true;
                        }
                    }
                    return hasUpdates ? batch.commit() : Tasks.forResult(null);
                });
    }

    /**
     * Loads confirmed interview slots across the student's OTHER interview-stage applications
     * so {@link ScheduleConflictChecker#checkInterviewSlot} can warn about overlapping interviews.
     */
    public static void loadOtherBookedInterviewSlots(
            @Nullable String currentApplicationId,
            @Nullable List<Application> studentApplications,
            @NonNull OtherSlotsCallback callback) {
        if (studentApplications == null || studentApplications.isEmpty()) {
            callback.onLoaded(new ArrayList<>());
            return;
        }

        List<Application> otherInterviewApplications = new ArrayList<>();
        List<Task<QuerySnapshot>> roundQueries = new ArrayList<>();
        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();

        for (Application otherApplication : studentApplications) {
            if (otherApplication == null || TextUtils.isEmpty(otherApplication.applicationId)) {
                continue;
            }
            if (currentApplicationId != null
                    && currentApplicationId.equals(otherApplication.applicationId)) {
                continue;
            }
            if (!AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(otherApplication.status)) {
                continue;
            }
            otherInterviewApplications.add(otherApplication);
            roundQueries.add(firestoreHelper.interviewsCol(otherApplication.applicationId).get());
        }

        if (otherInterviewApplications.isEmpty()) {
            callback.onLoaded(new ArrayList<>());
            return;
        }

        Tasks.whenAllComplete(roundQueries)
                .addOnSuccessListener(completed -> {
                    List<ScheduleConflictChecker.InterviewSlot> otherSlots = new ArrayList<>();
                    for (int index = 0; index < otherInterviewApplications.size(); index++) {
                        Application otherApplication = otherInterviewApplications.get(index);
                        Task<QuerySnapshot> queryTask = roundQueries.get(index);
                        boolean foundConfirmedRound = false;
                        if (queryTask.isSuccessful() && queryTask.getResult() != null) {
                            for (DocumentSnapshot doc : queryTask.getResult().getDocuments()) {
                                Interview interview = doc.toObject(Interview.class);
                                if (interview != null
                                        && Interview.STATUS_CONFIRMED.equals(interview.status)
                                        && interview.selectedSlot != null) {
                                    otherSlots.add(new ScheduleConflictChecker.InterviewSlot(
                                            otherApplication.applicationId,
                                            otherApplication.jobTitle,
                                            interview.selectedSlot,
                                            interview.getEffectiveDurationMinutes()));
                                    foundConfirmedRound = true;
                                }
                            }
                        }
                        if (!foundConfirmedRound && otherApplication.interviewDate != null) {
                            otherSlots.add(new ScheduleConflictChecker.InterviewSlot(
                                    otherApplication.applicationId,
                                    otherApplication.jobTitle,
                                    otherApplication.interviewDate,
                                    ScheduleConflictChecker.DEFAULT_INTERVIEW_MINUTES));
                        }
                    }
                    callback.onLoaded(otherSlots);
                })
                .addOnFailureListener(e -> callback.onLoaded(new ArrayList<>()));
    }

    public static boolean isActiveRoundStatus(@Nullable String status) {
        return Interview.STATUS_PROPOSED.equals(status)
                || Interview.STATUS_CONFIRMED.equals(status)
                || Interview.STATUS_RESCHEDULE_REQUESTED.equals(status);
    }

    @Nullable
    public static Interview findLatestActiveRound(@NonNull List<Interview> interviews) {
        for (int index = interviews.size() - 1; index >= 0; index--) {
            Interview interview = interviews.get(index);
            if (interview != null && isActiveRoundStatus(interview.status)) {
                return interview;
            }
        }
        return null;
    }

    @NonNull
    public static List<Interview> parseInterviewList(@Nullable QuerySnapshot snapshot) {
        List<Interview> interviews = new ArrayList<>();
        if (snapshot == null) {
            return interviews;
        }
        for (DocumentSnapshot doc : snapshot.getDocuments()) {
            Interview interview = doc.toObject(Interview.class);
            if (interview != null) {
                interview.interviewId = doc.getId();
                interviews.add(interview);
            }
        }
        return interviews;
    }

    private static void sendStudentNotification(
            @NonNull Application application,
            @NonNull String title,
            @NonNull String body) {
        if (TextUtils.isEmpty(application.studentId)) return;
        NotificationHelper.send(
                application.studentId,
                NotificationHelper.TYPE_STATUS_CHANGE,
                title,
                body,
                buildNotificationData(application));
    }

    private static void sendEmployerNotification(
            @NonNull Application application,
            @NonNull String title,
            @NonNull String body) {
        if (TextUtils.isEmpty(application.employerId)) return;
        NotificationHelper.send(
                application.employerId,
                NotificationHelper.TYPE_STATUS_CHANGE,
                title,
                body,
                buildNotificationData(application));
    }

    @NonNull
    private static Map<String, Object> buildNotificationData(@NonNull Application application) {
        Map<String, Object> data = new HashMap<>();
        if (application.applicationId != null) data.put("applicationId", application.applicationId);
        if (application.jobId != null) data.put("jobId", application.jobId);
        if (application.jobTitle != null) data.put("jobTitle", application.jobTitle);
        if (application.status != null) data.put("status", application.status);
        return data;
    }

    @NonNull
    private static String resolveJobTitle(@NonNull Application application) {
        return !TextUtils.isEmpty(application.jobTitle) ? application.jobTitle.trim() : "this job";
    }

    @NonNull
    private static String resolveCurrentUid() {
        String currentUid = AuthHelper.getCurrentUid();
        return currentUid != null ? currentUid : "";
    }
}
