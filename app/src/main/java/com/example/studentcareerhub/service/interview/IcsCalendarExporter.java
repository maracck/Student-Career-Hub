package com.example.studentcareerhub.service.interview;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Interview;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Generates RFC 5545 {@code .ics} calendar events for confirmed interviews and shares them via
 * {@link FileProvider}. Never includes {@link Interview#privateEmployerFeedback}.
 */
public final class IcsCalendarExporter {

    private IcsCalendarExporter() {}

    /**
     * Builds RFC 5545 iCalendar text for a confirmed interview round.
     */
    @NonNull
    public static String buildIcsContent(
            @NonNull Application application,
            @NonNull Interview interview,
            @Nullable Date generatedAt) {
        Date slotStart = interview.selectedSlot;
        if (slotStart == null && interview.proposedSlots != null && !interview.proposedSlots.isEmpty()) {
            slotStart = interview.proposedSlots.get(0);
        }
        if (slotStart == null) {
            slotStart = generatedAt != null ? generatedAt : new Date();
        }
        Date now = generatedAt != null ? generatedAt : new Date();
        long durationMs = interview.getEffectiveDurationMinutes() * 60_000L;
        Date slotEnd = new Date(slotStart.getTime() + durationMs);

        SimpleDateFormat utcFormat = new SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US);
        utcFormat.setTimeZone(TimeZone.getTimeZone("UTC"));

        String jobTitle = !isBlank(application.jobTitle) ? application.jobTitle.trim() : "Job Interview";
        String employerName = !isBlank(application.employerName) ? application.employerName.trim() : "";
        String summary = "Interview (Round " + interview.roundNumber + "): " + jobTitle
                + (!employerName.isEmpty() ? " - " + employerName : "");
        String location = !isBlank(interview.locationOrLink)
                ? interview.locationOrLink.trim()
                : Interview.getModeLabel(interview.mode);

        StringBuilder description = new StringBuilder();
        description.append("Mode: ").append(Interview.getModeLabel(interview.mode));
        if (!isBlank(interview.locationOrLink)) {
            description.append("\nLocation / Link: ").append(interview.locationOrLink.trim());
        }
        if (!isBlank(interview.contactPerson)) {
            description.append("\nContact Person: ").append(interview.contactPerson.trim());
        }
        if (!isBlank(interview.whatToBring)) {
            description.append("\nWhat to Bring: ").append(interview.whatToBring.trim());
        }

        String uid = (!isBlank(application.applicationId) ? application.applicationId : "app")
                + "-round-" + interview.roundNumber + "@studentcareerhub.local";

        StringBuilder ics = new StringBuilder();
        ics.append("BEGIN:VCALENDAR\r\n");
        ics.append("VERSION:2.0\r\n");
        ics.append("PRODID:-//Student Career Hub//Interview Scheduler//EN\r\n");
        ics.append("CALSCALE:GREGORIAN\r\n");
        ics.append("METHOD:PUBLISH\r\n");
        ics.append("BEGIN:VEVENT\r\n");
        ics.append("UID:").append(escapeIcsText(uid)).append("\r\n");
        ics.append("DTSTAMP:").append(utcFormat.format(now)).append("\r\n");
        ics.append("DTSTART:").append(utcFormat.format(slotStart)).append("\r\n");
        ics.append("DTEND:").append(utcFormat.format(slotEnd)).append("\r\n");
        ics.append("SUMMARY:").append(escapeIcsText(summary)).append("\r\n");
        ics.append("LOCATION:").append(escapeIcsText(location)).append("\r\n");
        ics.append("DESCRIPTION:").append(escapeIcsText(description.toString())).append("\r\n");
        ics.append("BEGIN:VALARM\r\n");
        ics.append("ACTION:DISPLAY\r\n");
        ics.append("DESCRIPTION:").append(escapeIcsText(summary)).append("\r\n");
        ics.append("TRIGGER:-PT1H\r\n");
        ics.append("END:VALARM\r\n");
        ics.append("END:VEVENT\r\n");
        ics.append("END:VCALENDAR\r\n");
        return ics.toString();
    }

    /**
     * Writes the {@code .ics} file into cache and opens an Android share/calendar chooser.
     */
    public static boolean exportAndShare(
            @NonNull Context context,
            @NonNull Application application,
            @NonNull Interview interview) {
        if (interview.selectedSlot == null) {
            Toast.makeText(context, "Confirm an interview slot before exporting.", Toast.LENGTH_SHORT).show();
            return false;
        }
        try {
            File calendarDir = new File(context.getCacheDir(), "calendar");
            if (!calendarDir.exists() && !calendarDir.mkdirs()) {
                Toast.makeText(context, "Unable to prepare calendar file.", Toast.LENGTH_SHORT).show();
                return false;
            }
            String safeAppId = !TextUtils.isEmpty(application.applicationId)
                    ? application.applicationId.replaceAll("[^a-zA-Z0-9_-]", "")
                    : "interview";
            File icsFile = new File(calendarDir,
                    "interview_" + safeAppId + "_round_" + interview.roundNumber + ".ics");
            String icsContent = buildIcsContent(application, interview, new Date());
            try (FileOutputStream outputStream = new FileOutputStream(icsFile)) {
                outputStream.write(icsContent.getBytes(StandardCharsets.UTF_8));
            }

            Uri contentUri = FileProvider.getUriForFile(
                    context,
                    context.getPackageName() + ".fileprovider",
                    icsFile);

            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("text/calendar");
            shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
            shareIntent.putExtra(Intent.EXTRA_SUBJECT,
                    "Interview Round " + interview.roundNumber + " - "
                            + (!TextUtils.isEmpty(application.jobTitle) ? application.jobTitle : "Student Career Hub"));
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            Intent chooserIntent = Intent.createChooser(shareIntent, "Export Interview (.ics)");
            if (!(context instanceof android.app.Activity)) {
                chooserIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(chooserIntent);
            return true;
        } catch (Exception exception) {
            Toast.makeText(context,
                    "Could not export calendar file: " + exception.getMessage(),
                    Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    @NonNull
    public static String escapeIcsText(@Nullable String rawText) {
        if (rawText == null) {
            return "";
        }
        return rawText
                .replace("\\", "\\\\")
                .replace("\r\n", "\\n")
                .replace("\n", "\\n")
                .replace(",", "\\,")
                .replace(";", "\\;");
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.trim().isEmpty();
    }
}
