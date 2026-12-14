package com.example.studentcareerhub.service.schedule;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java time, day and date helpers shared by Track C's schedule features
 * ({@link ScheduleConflictChecker}, {@link MinorSafeguardChecker}, {@code MatchingUtil}).
 * Free of Android framework dependencies so every rule can be unit tested on the JVM.
 */
public final class ScheduleTimeUtil {

    public static final int MINUTES_PER_DAY = 24 * 60;

    /** Ordered day codes used everywhere in Firestore (`workDays`, `ScheduleBlock.dayOfWeek`). */
    public static final List<String> DAY_CODES = Collections.unmodifiableList(Arrays.asList(
            "MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"));

    private static final Pattern TIME_PATTERN = Pattern.compile(
            "^\\s*(\\d{1,2}):(\\d{2})(?:\\s*([AaPp][Mm]))?\\s*$");

    private ScheduleTimeUtil() {}

    /** A single same-day minute range [startMinute, endMinute). */
    public static final class MinuteRange {
        public final int startMinute;
        public final int endMinute;

        public MinuteRange(int startMinute, int endMinute) {
            this.startMinute = startMinute;
            this.endMinute = endMinute;
        }

        public int lengthMinutes() {
            return Math.max(0, endMinute - startMinute);
        }
    }

    /** Parses "HH:mm" (24h) or "h:mm AM/PM" into minutes after midnight, or null when invalid. */
    @Nullable
    public static Integer parseMinutesOfDay(@Nullable String rawTime) {
        if (isBlank(rawTime)) return null;
        Matcher timeMatcher = TIME_PATTERN.matcher(rawTime);
        if (!timeMatcher.matches()) return null;
        int hours = Integer.parseInt(timeMatcher.group(1));
        int minutes = Integer.parseInt(timeMatcher.group(2));
        String amPmMarker = timeMatcher.group(3);
        if (minutes >= 60) return null;
        if (amPmMarker != null) {
            if (hours < 1 || hours > 12) return null;
            boolean isAfternoon = "PM".equalsIgnoreCase(amPmMarker);
            if (hours == 12) {
                hours = isAfternoon ? 12 : 0;
            } else if (isAfternoon) {
                hours += 12;
            }
        } else if (hours > 24 || (hours == 24 && minutes > 0)) {
            return null;
        }
        return hours * 60 + minutes;
    }

    /** Formats minutes after midnight as "HH:mm" (24h) for storage. */
    @NonNull
    public static String formatStorageTime(int minutesOfDay) {
        int normalizedMinutes = ((minutesOfDay % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY;
        return String.format(Locale.US, "%02d:%02d", normalizedMinutes / 60, normalizedMinutes % 60);
    }

    /** Formats minutes after midnight as "h:mm AM/PM" for display. */
    @NonNull
    public static String formatDisplayTime(int minutesOfDay) {
        int normalizedMinutes = ((minutesOfDay % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY;
        int hourOfDay = normalizedMinutes / 60;
        int minute = normalizedMinutes % 60;
        String amPmMarker = hourOfDay < 12 ? "AM" : "PM";
        int displayHour = hourOfDay % 12 == 0 ? 12 : hourOfDay % 12;
        return String.format(Locale.US, "%d:%02d %s", displayHour, minute, amPmMarker);
    }

    /** Formats a raw stored time range for display, falling back to the raw text. */
    @NonNull
    public static String formatDisplayRange(@Nullable String rawStartTime, @Nullable String rawEndTime) {
        Integer startMinute = parseMinutesOfDay(rawStartTime);
        Integer endMinute = parseMinutesOfDay(rawEndTime);
        if (startMinute != null && endMinute != null) {
            return formatDisplayTime(startMinute) + "–" + formatDisplayTime(endMinute);
        }
        String startText = rawStartTime != null ? rawStartTime.trim() : "";
        String endText = rawEndTime != null ? rawEndTime.trim() : "";
        if (!startText.isEmpty() && !endText.isEmpty()) return startText + "–" + endText;
        return !startText.isEmpty() ? startText : endText;
    }

    @NonNull
    public static String formatDisplayRange(@NonNull MinuteRange minuteRange) {
        return formatDisplayTime(minuteRange.startMinute) + "–" + formatDisplayTime(minuteRange.endMinute);
    }

    @NonNull
    public static String formatDisplayRange(int startMinute, int endMinute) {
        return formatDisplayTime(startMinute) + "–" + formatDisplayTime(endMinute);
    }

    /**
     * Splits a shift into same-day segments. A shift whose end is at or before its start runs
     * overnight and is split at midnight.
     */
    @NonNull
    public static List<MinuteRange> splitOvernight(int startMinute, int endMinute) {
        List<MinuteRange> segments = new ArrayList<>(2);
        if (endMinute > startMinute) {
            segments.add(new MinuteRange(startMinute, endMinute));
        } else {
            segments.add(new MinuteRange(startMinute, MINUTES_PER_DAY));
            if (endMinute > 0) segments.add(new MinuteRange(0, endMinute));
        }
        return segments;
    }

    /** Shift length in minutes, treating end <= start as an overnight shift. */
    public static int shiftLengthMinutes(int startMinute, int endMinute) {
        return endMinute > startMinute
                ? endMinute - startMinute
                : (MINUTES_PER_DAY - startMinute) + endMinute;
    }

    /** Returns the overlapping minute range of two shifts, or null when they do not overlap. */
    @Nullable
    public static MinuteRange overlapOf(int firstStart, int firstEnd, int secondStart, int secondEnd) {
        for (MinuteRange firstSegment : splitOvernight(firstStart, firstEnd)) {
            for (MinuteRange secondSegment : splitOvernight(secondStart, secondEnd)) {
                int overlapStart = Math.max(firstSegment.startMinute, secondSegment.startMinute);
                int overlapEnd = Math.min(firstSegment.endMinute, secondSegment.endMinute);
                if (overlapStart < overlapEnd) {
                    return new MinuteRange(overlapStart, overlapEnd);
                }
            }
        }
        return null;
    }

    /**
     * Minutes of free time between two non-overlapping same-day ranges, or -1 when they overlap
     * or either range is overnight (rest buffers are only evaluated for same-day blocks).
     */
    public static int gapMinutes(int firstStart, int firstEnd, int secondStart, int secondEnd) {
        if (firstEnd <= firstStart || secondEnd <= secondStart) return -1;
        if (firstStart < secondEnd && secondStart < firstEnd) return -1;
        return firstEnd <= secondStart ? secondStart - firstEnd : firstStart - secondEnd;
    }

    /** Normalizes "Monday", "mon", "MON" etc. to the three-letter day code. */
    @Nullable
    public static String normalizeDay(@Nullable String rawDay) {
        if (isBlank(rawDay)) return null;
        String dayToken = rawDay.trim().toUpperCase(Locale.US);
        for (String dayCode : DAY_CODES) {
            if (dayToken.startsWith(dayCode)) return dayCode;
        }
        if (dayToken.startsWith("TH")) return "THU";
        if (dayToken.startsWith("TU")) return "TUE";
        return null;
    }

    @NonNull
    public static Set<String> normalizeDays(@Nullable List<String> rawDays) {
        Set<String> normalizedDays = new LinkedHashSet<>();
        if (rawDays == null) return normalizedDays;
        for (String rawDay : rawDays) {
            String dayCode = normalizeDay(rawDay);
            if (dayCode != null) normalizedDays.add(dayCode);
        }
        return sortDays(normalizedDays);
    }

    @NonNull
    public static Set<String> sortDays(@NonNull Set<String> dayCodes) {
        Set<String> sortedDays = new LinkedHashSet<>();
        for (String dayCode : DAY_CODES) {
            if (dayCodes.contains(dayCode)) sortedDays.add(dayCode);
        }
        return sortedDays;
    }

    @NonNull
    public static Set<String> sharedDays(@NonNull Set<String> firstDays, @NonNull Set<String> secondDays) {
        Set<String> commonDays = new LinkedHashSet<>();
        for (String dayCode : DAY_CODES) {
            if (firstDays.contains(dayCode) && secondDays.contains(dayCode)) commonDays.add(dayCode);
        }
        return commonDays;
    }

    @NonNull
    public static String joinDays(@NonNull Set<String> dayCodes) {
        StringBuilder joinedDays = new StringBuilder();
        for (String dayCode : dayCodes) {
            if (joinedDays.length() > 0) joinedDays.append("/");
            joinedDays.append(dayCode);
        }
        return joinedDays.toString();
    }

    /** Day code ("MON".."SUN") for a calendar date in the device time zone. */
    @NonNull
    public static String dayCodeOf(@NonNull Date date) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        switch (calendar.get(Calendar.DAY_OF_WEEK)) {
            case Calendar.MONDAY: return "MON";
            case Calendar.TUESDAY: return "TUE";
            case Calendar.WEDNESDAY: return "WED";
            case Calendar.THURSDAY: return "THU";
            case Calendar.FRIDAY: return "FRI";
            case Calendar.SATURDAY: return "SAT";
            default: return "SUN";
        }
    }

    /** Minutes after midnight of a timestamp in the device time zone. */
    public static int minuteOfDay(@NonNull Date date) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        return calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE);
    }

    /**
     * True when two optional date ranges share at least one calendar day. A missing start means
     * "open in the past", a missing end means "open-ended".
     */
    public static boolean dateRangesOverlap(
            @Nullable Date firstStartDate,
            @Nullable Date firstEndDate,
            @Nullable Date secondStartDate,
            @Nullable Date secondEndDate) {
        long firstStart = firstStartDate != null ? startOfDayMillis(firstStartDate) : Long.MIN_VALUE;
        long firstEnd = firstEndDate != null ? endOfDayMillis(firstEndDate) : Long.MAX_VALUE;
        long secondStart = secondStartDate != null ? startOfDayMillis(secondStartDate) : Long.MIN_VALUE;
        long secondEnd = secondEndDate != null ? endOfDayMillis(secondEndDate) : Long.MAX_VALUE;
        return firstStart <= secondEnd && secondStart <= firstEnd;
    }

    /** True when {@code date} falls on a calendar day inside the optional range. */
    public static boolean isDateWithinRange(@NonNull Date date, @Nullable Date rangeStart, @Nullable Date rangeEnd) {
        return dateRangesOverlap(date, date, rangeStart, rangeEnd);
    }

    /** True when the deadline is set and the whole deadline day has already passed. */
    public static boolean isDeadlinePassed(@Nullable Date applicationDeadline, @NonNull Date now) {
        return applicationDeadline != null && endOfDayMillis(applicationDeadline) < now.getTime();
    }

    /**
     * Counts calendar days between {@code startDate} and {@code endDate} (inclusive) that fall on
     * one of {@code workDays}. Returns -1 when the inputs are incomplete.
     */
    public static int countWorkingDays(@Nullable Date startDate, @Nullable Date endDate, @Nullable List<String> workDays) {
        Set<String> workDayCodes = normalizeDays(workDays);
        if (startDate == null || endDate == null || workDayCodes.isEmpty()) return -1;
        if (startOfDayMillis(endDate) < startOfDayMillis(startDate)) return 0;
        Calendar cursor = Calendar.getInstance();
        cursor.setTimeInMillis(startOfDayMillis(startDate));
        long lastDayMillis = startOfDayMillis(endDate);
        int workingDayCount = 0;
        int safetyLimitDays = 3660; // ten years: protects against corrupt dates
        while (cursor.getTimeInMillis() <= lastDayMillis && safetyLimitDays-- > 0) {
            if (workDayCodes.contains(dayCodeOf(cursor.getTime()))) workingDayCount++;
            cursor.add(Calendar.DAY_OF_MONTH, 1);
        }
        return workingDayCount;
    }

    public static long startOfDayMillis(@NonNull Date date) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    public static long endOfDayMillis(@NonNull Date date) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        calendar.set(Calendar.HOUR_OF_DAY, 23);
        calendar.set(Calendar.MINUTE, 59);
        calendar.set(Calendar.SECOND, 59);
        calendar.set(Calendar.MILLISECOND, 999);
        return calendar.getTimeInMillis();
    }

    public static boolean isBlank(@Nullable String value) {
        return value == null || value.trim().isEmpty();
    }
}
