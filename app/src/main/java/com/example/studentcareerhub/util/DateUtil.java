package com.example.studentcareerhub.util;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class DateUtil {
    private DateUtil() {}

    /**
     * Returns a human-readable relative time string like "2 hours ago", "Yesterday", "Nov 25, 2026".
     */
    public static String getRelativeTime(Date date) {
        if (date == null) return "";
        long diffMs = System.currentTimeMillis() - date.getTime();
        long diffMin = TimeUnit.MILLISECONDS.toMinutes(diffMs);
        long diffHrs = TimeUnit.MILLISECONDS.toHours(diffMs);
        long diffDays = TimeUnit.MILLISECONDS.toDays(diffMs);

        if (diffMin < 1) return "Just now";
        if (diffMin < 60) return diffMin + " min ago";
        if (diffHrs < 24) return diffHrs + (diffHrs == 1 ? " hour ago" : " hours ago");
        if (diffDays == 1) return "Yesterday";
        if (diffDays < 7) return diffDays + " days ago";

        return new SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(date);
    }

    /**
     * Formats a date for display in a chat message timestamp.
     */
    public static String formatChatTime(Date date) {
        if (date == null) return "";
        long diffMs = System.currentTimeMillis() - date.getTime();
        long diffDays = TimeUnit.MILLISECONDS.toDays(diffMs);

        if (diffDays == 0) {
            return new SimpleDateFormat("h:mm a", Locale.getDefault()).format(date);
        } else if (diffDays == 1) {
            return "Yesterday " + new SimpleDateFormat("h:mm a", Locale.getDefault()).format(date);
        } else {
            return new SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(date);
        }
    }

    /**
     * Formats a date for display (e.g., interview date).
     */
    public static String formatDate(Date date) {
        if (date == null) return "";
        return new SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(date);
    }

    /**
     * Formats a date with time.
     */
    public static String formatDateTime(Date date) {
        if (date == null) return "";
        return new SimpleDateFormat("MMM d, yyyy 'at' h:mm a", Locale.getDefault()).format(date);
    }
}
