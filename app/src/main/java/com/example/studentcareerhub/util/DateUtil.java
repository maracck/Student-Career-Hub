package com.example.studentcareerhub.util;

import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Utility for formatting timestamps for display.
 */
public final class DateUtil {
    private DateUtil() {}

    /**
     * Returns a human-readable relative time string (e.g., "2 hours ago", "Nov 25, 2026").
     */
    public static String getRelativeTime(Date date) {
        if (date == null) return "";
        long now = System.currentTimeMillis();
        long diff = now - date.getTime();

        if (diff < 0) return formatDate(date);
        if (diff < TimeUnit.MINUTES.toMillis(1)) return "Just now";
        if (diff < TimeUnit.HOURS.toMillis(1)) {
            long mins = TimeUnit.MILLISECONDS.toMinutes(diff);
            return mins + (mins == 1 ? " minute ago" : " minutes ago");
        }
        if (diff < TimeUnit.DAYS.toMillis(1)) {
            long hours = TimeUnit.MILLISECONDS.toHours(diff);
            return hours + (hours == 1 ? " hour ago" : " hours ago");
        }
        if (diff < TimeUnit.DAYS.toMillis(7)) {
            long days = TimeUnit.MILLISECONDS.toDays(diff);
            return days + (days == 1 ? " day ago" : " days ago");
        }
        return formatDate(date);
    }

    /**
     * Returns a short time string (e.g., "3:45 PM").
     */
    public static String getShortTime(Date date) {
        if (date == null) return "";
        SimpleDateFormat sdf = new SimpleDateFormat("h:mm a", Locale.getDefault());
        return sdf.format(date);
    }

    /**
     * Formats date as "Nov 25, 2026".
     */
    public static String formatDate(Date date) {
        if (date == null) return "";
        SimpleDateFormat sdf = new SimpleDateFormat("MMM d, yyyy", Locale.getDefault());
        return sdf.format(date);
    }
}
