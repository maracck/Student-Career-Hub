package com.example.studentcareerhub.service.interview;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Interview;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Formats neutral, student-safe interview updates for auto-posting into the matching chat thread.
 * Never includes {@link Interview#privateEmployerFeedback}.
 */
public final class InterviewMessageFormatter {

    private static final String DATE_TIME_PATTERN = "MMM d, yyyy 'at' h:mm a";

    private InterviewMessageFormatter() {}

    @NonNull
    public static String formatProposalMessage(
            @NonNull Application application,
            @NonNull Interview interview) {
        String jobTitle = resolveJobTitle(application);
        StringBuilder message = new StringBuilder();
        message.append("Interview Update — Round ").append(interview.roundNumber)
                .append(" proposed for ").append(jobTitle).append("\n");
        message.append("Mode: ").append(Interview.getModeLabel(interview.mode));
        appendIfNotBlank(message, "\nLocation / Link: ", interview.locationOrLink);
        appendIfNotBlank(message, "\nContact Person: ", interview.contactPerson);
        appendIfNotBlank(message, "\nWhat to Bring: ", interview.whatToBring);
        message.append("\nDuration: ").append(interview.getEffectiveDurationMinutes()).append(" minutes");

        List<Date> proposedSlots = interview.proposedSlots;
        if (proposedSlots != null && !proposedSlots.isEmpty()) {
            SimpleDateFormat formatter = new SimpleDateFormat(DATE_TIME_PATTERN, Locale.getDefault());
            message.append("\nProposed Time Slots:");
            for (int index = 0; index < proposedSlots.size(); index++) {
                Date proposedSlot = proposedSlots.get(index);
                if (proposedSlot != null) {
                    message.append("\n").append(index + 1).append(". ").append(formatter.format(proposedSlot));
                }
            }
            message.append("\nPlease open your application to pick a slot or request a reschedule.");
        }
        return message.toString();
    }

    @NonNull
    public static String formatSlotConfirmedMessage(
            @NonNull Application application,
            @NonNull Interview interview) {
        String jobTitle = resolveJobTitle(application);
        StringBuilder message = new StringBuilder();
        message.append("Interview Confirmed — Round ").append(interview.roundNumber)
                .append(" for ").append(jobTitle);
        if (interview.selectedSlot != null) {
            SimpleDateFormat formatter = new SimpleDateFormat(DATE_TIME_PATTERN, Locale.getDefault());
            message.append("\nScheduled Time: ").append(formatter.format(interview.selectedSlot));
        }
        message.append("\nMode: ").append(Interview.getModeLabel(interview.mode));
        appendIfNotBlank(message, "\nLocation / Link: ", interview.locationOrLink);
        appendIfNotBlank(message, "\nContact Person: ", interview.contactPerson);
        return message.toString();
    }

    @NonNull
    public static String formatRescheduleRequestMessage(
            @NonNull Application application,
            @NonNull Interview interview,
            @Nullable String rescheduleNote) {
        String jobTitle = resolveJobTitle(application);
        StringBuilder message = new StringBuilder();
        message.append("Reschedule Requested — Round ").append(interview.roundNumber)
                .append(" for ").append(jobTitle);
        appendIfNotBlank(message, "\nStudent Note: ", rescheduleNote);
        return message.toString();
    }

    @NonNull
    public static String formatCancelledMessage(
            @NonNull Application application,
            @Nullable Interview interview,
            @Nullable String cancelReason) {
        String jobTitle = resolveJobTitle(application);
        StringBuilder message = new StringBuilder();
        if (interview != null) {
            message.append("Interview Cancelled — Round ").append(interview.roundNumber)
                    .append(" for ").append(jobTitle);
        } else {
            message.append("Interview Cancelled for ").append(jobTitle);
        }
        appendIfNotBlank(message, "\nReason: ", cancelReason);
        return message.toString();
    }

    @NonNull
    public static String formatCompletedMessage(
            @NonNull Application application,
            @Nullable Interview interview) {
        String jobTitle = resolveJobTitle(application);
        if (interview != null) {
            return "Interview Round " + interview.roundNumber + " for " + jobTitle
                    + " was marked completed.";
        }
        return "Your interview for " + jobTitle + " was marked completed.";
    }

    @NonNull
    public static String formatNoShowMessage(
            @NonNull Application application,
            @Nullable Interview interview) {
        String jobTitle = resolveJobTitle(application);
        if (interview != null) {
            return "Interview Round " + interview.roundNumber + " for " + jobTitle
                    + " was marked as a no-show (Did not attend the interview).";
        }
        return "Your interview for " + jobTitle
                + " was marked as a no-show (Did not attend the interview).";
    }

    @NonNull
    public static String formatStudentDeclinedMessage(
            @NonNull Application application,
            @Nullable String declineReason) {
        String jobTitle = resolveJobTitle(application);
        StringBuilder message = new StringBuilder();
        message.append("Interview Declined — Application for ").append(jobTitle).append(" was withdrawn.");
        appendIfNotBlank(message, "\nReason: ", declineReason);
        return message.toString();
    }

    @NonNull
    private static String resolveJobTitle(@NonNull Application application) {
        return application.jobTitle != null && !application.jobTitle.trim().isEmpty()
                ? application.jobTitle.trim()
                : "this job";
    }

    private static void appendIfNotBlank(
            @NonNull StringBuilder builder,
            @NonNull String prefix,
            @Nullable String value) {
        if (value != null && !value.trim().isEmpty()) {
            builder.append(prefix).append(value.trim());
        }
    }
}
