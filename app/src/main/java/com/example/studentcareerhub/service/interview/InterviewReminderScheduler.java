package com.example.studentcareerhub.service.interview;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Interview;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Schedules and cancels local WorkManager interview reminders (default 1 hour before the slot).
 */
public final class InterviewReminderScheduler {

    public static final long DEFAULT_LEAD_TIME_MS = 60L * 60L * 1000L;
    private static final long MIN_SHORT_NOTICE_DELAY_MS = 5_000L;

    private InterviewReminderScheduler() {}

    /**
     * Computes the delay in milliseconds from {@code nowMillis} until the reminder should fire,
     * targeting 1 hour before {@code interviewStartMillis} (or half the remaining time when under
     * 1 hour away). Returns {@code -1} when the interview time is already in the past.
     */
    public static long computeReminderDelayMillis(long interviewStartMillis, long nowMillis) {
        long millisUntilInterview = interviewStartMillis - nowMillis;
        if (millisUntilInterview <= 0L) {
            return -1L;
        }
        if (millisUntilInterview > DEFAULT_LEAD_TIME_MS) {
            return millisUntilInterview - DEFAULT_LEAD_TIME_MS;
        }
        return Math.max(MIN_SHORT_NOTICE_DELAY_MS, millisUntilInterview / 2L);
    }

    /**
     * Schedules a one-time WorkManager reminder for a confirmed interview slot.
     * Returns true if a future reminder was enqueued.
     */
    public static boolean scheduleReminder(
            @NonNull Context context,
            @NonNull Application application,
            @NonNull Interview interview) {
        if (TextUtils.isEmpty(application.applicationId)
                || TextUtils.isEmpty(interview.interviewId)
                || interview.selectedSlot == null) {
            return false;
        }

        long delayMillis = computeReminderDelayMillis(
                interview.selectedSlot.getTime(), System.currentTimeMillis());
        if (delayMillis < 0L) {
            return false;
        }

        SimpleDateFormat formatter = new SimpleDateFormat("MMM d, yyyy 'at' h:mm a", Locale.getDefault());
        Data inputData = new Data.Builder()
                .putString(InterviewReminderWorker.KEY_APPLICATION_ID, application.applicationId)
                .putString(InterviewReminderWorker.KEY_JOB_TITLE,
                        application.jobTitle != null ? application.jobTitle : "")
                .putString(InterviewReminderWorker.KEY_EMPLOYER_NAME,
                        application.employerName != null ? application.employerName : "")
                .putInt(InterviewReminderWorker.KEY_ROUND_NUMBER, interview.roundNumber)
                .putString(InterviewReminderWorker.KEY_MODE_LABEL,
                        Interview.getModeLabel(interview.mode))
                .putString(InterviewReminderWorker.KEY_LOCATION_OR_LINK,
                        interview.locationOrLink != null ? interview.locationOrLink : "")
                .putString(InterviewReminderWorker.KEY_SLOT_TIME_LABEL,
                        formatter.format(interview.selectedSlot))
                .build();

        OneTimeWorkRequest reminderRequest = new OneTimeWorkRequest.Builder(InterviewReminderWorker.class)
                .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
                .setInputData(inputData)
                .addTag(buildApplicationTag(application.applicationId))
                .build();

        WorkManager.getInstance(context.getApplicationContext()).enqueueUniqueWork(
                buildUniqueWorkName(application.applicationId, interview.interviewId),
                ExistingWorkPolicy.REPLACE,
                reminderRequest);
        return true;
    }

    public static void cancelReminder(
            @NonNull Context context,
            @NonNull String applicationId,
            @NonNull String interviewId) {
        if (TextUtils.isEmpty(applicationId) || TextUtils.isEmpty(interviewId)) {
            return;
        }
        WorkManager.getInstance(context.getApplicationContext())
                .cancelUniqueWork(buildUniqueWorkName(applicationId, interviewId));
    }

    public static void cancelAllRemindersForApplication(
            @NonNull Context context,
            @NonNull String applicationId) {
        if (TextUtils.isEmpty(applicationId)) {
            return;
        }
        WorkManager.getInstance(context.getApplicationContext())
                .cancelAllWorkByTag(buildApplicationTag(applicationId));
    }

    @NonNull
    public static String buildUniqueWorkName(
            @NonNull String applicationId,
            @NonNull String interviewId) {
        return "interview_reminder_" + applicationId + "_" + interviewId;
    }

    @NonNull
    public static String buildApplicationTag(@NonNull String applicationId) {
        return "interview_reminder_app_" + applicationId;
    }
}
