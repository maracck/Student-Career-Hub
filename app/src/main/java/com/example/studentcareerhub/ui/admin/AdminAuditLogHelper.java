package com.example.studentcareerhub.ui.admin;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.AuditLogEntry;
import com.example.studentcareerhub.data.model.StatusHistoryEntry;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure merging and filtering helper combining {@code /auditLogs} and
 * {@code collectionGroup("statusHistory")} for {@link AdminAuditLogFragment}.
 */
public final class AdminAuditLogHelper {

    public static final String SOURCE_AUDIT_LOG = "AUDIT_LOG";
    public static final String SOURCE_STATUS_HISTORY = "STATUS_HISTORY";

    public static final String CAT_ALL = "ALL";
    public static final String CAT_STATUS_CHANGES = "STATUS_CHANGES";
    public static final String CAT_VERIFICATIONS = "VERIFICATIONS";
    public static final String CAT_JOBS = "JOBS";
    public static final String CAT_REPORTS = "REPORTS";
    public static final String CAT_ACCOUNTS_APPEALS = "ACCOUNTS_APPEALS";
    public static final String CAT_AUTH_DATA = "AUTH_DATA";

    private AdminAuditLogHelper() {}

    public static final class AdminAuditItem {
        public final String sourceType;
        public final String actorId;
        public final String actorDisplay;
        public final String actorRole;
        public final String action;
        public final String targetType;
        public final String targetId;
        public final String details;
        @Nullable public final Date timestamp;

        public AdminAuditItem(
                @NonNull String sourceType,
                @NonNull String actorId,
                @NonNull String actorDisplay,
                @NonNull String actorRole,
                @NonNull String action,
                @NonNull String targetType,
                @NonNull String targetId,
                @NonNull String details,
                @Nullable Date timestamp) {
            this.sourceType = sourceType;
            this.actorId = actorId;
            this.actorDisplay = actorDisplay;
            this.actorRole = actorRole;
            this.action = action;
            this.targetType = targetType;
            this.targetId = targetId;
            this.details = details;
            this.timestamp = timestamp;
        }
    }

    @NonNull
    public static List<AdminAuditItem> mergeAndFilter(
            @Nullable List<AuditLogEntry> auditEntries,
            @Nullable List<StatusHistoryEntry> statusHistoryEntries,
            @Nullable String actorRoleFilter,
            @Nullable String actorQuery,
            @Nullable String actionCategoryFilter,
            @Nullable String actionQuery,
            @Nullable Date startDateInclusive,
            @Nullable Date endDateInclusive,
            @Nullable Map<String, String> userNamesByUid) {
        List<AdminAuditItem> merged = new ArrayList<>();

        if (auditEntries != null) {
            for (AuditLogEntry entry : auditEntries) {
                if (entry == null) continue;
                String actorId = safe(entry.actorId);
                String actorDisplay = resolveActorDisplay(actorId, userNamesByUid);
                merged.add(new AdminAuditItem(
                        SOURCE_AUDIT_LOG,
                        actorId,
                        actorDisplay,
                        safe(entry.actorRole),
                        safe(entry.action),
                        safe(entry.targetType),
                        safe(entry.targetId),
                        safe(entry.details),
                        entry.timestamp));
            }
        }

        if (statusHistoryEntries != null) {
            for (StatusHistoryEntry history : statusHistoryEntries) {
                if (history == null) continue;
                String actorId = safe(history.actorId);
                String actorDisplay = resolveActorDisplay(actorId, userNamesByUid);
                String from = safe(history.fromStatus);
                String to = safe(history.toStatus);
                String transition = (from.isEmpty() ? "NEW" : from) + " -> " + to;
                String details = transition
                        + (history.reason != null && !history.reason.trim().isEmpty()
                        ? " (" + history.reason.trim() + ")"
                        : "");
                merged.add(new AdminAuditItem(
                        SOURCE_STATUS_HISTORY,
                        actorId,
                        actorDisplay,
                        safe(history.actorRole),
                        "STATUS_" + to,
                        "APPLICATION",
                        safe(history.applicationId),
                        details,
                        history.timestamp));
            }
        }

        String normalizedRoleFilter = actorRoleFilter != null ? actorRoleFilter.trim() : "";
        String normalizedActorQuery = actorQuery != null ? actorQuery.trim().toLowerCase(Locale.US) : "";
        String normalizedCategory = actionCategoryFilter != null ? actionCategoryFilter : CAT_ALL;
        String normalizedActionQuery = actionQuery != null ? actionQuery.trim().toLowerCase(Locale.US) : "";

        Date startBound = startDateInclusive != null ? startOfDay(startDateInclusive) : null;
        Date endBound = endDateInclusive != null ? endOfDay(endDateInclusive) : null;

        List<AdminAuditItem> filtered = new ArrayList<>();
        for (AdminAuditItem item : merged) {
            if (!normalizedRoleFilter.isEmpty()
                    && !"ALL".equalsIgnoreCase(normalizedRoleFilter)
                    && !normalizedRoleFilter.equalsIgnoreCase(item.actorRole)) {
                continue;
            }
            if (!normalizedActorQuery.isEmpty()) {
                String haystack = (item.actorDisplay + " " + item.actorId + " " + item.actorRole)
                        .toLowerCase(Locale.US);
                if (!haystack.contains(normalizedActorQuery)) {
                    continue;
                }
            }
            if (!matchesCategory(item, normalizedCategory)) {
                continue;
            }
            if (!normalizedActionQuery.isEmpty()) {
                String haystack = (item.action + " " + item.targetType + " " + item.targetId + " " + item.details)
                        .toLowerCase(Locale.US);
                if (!haystack.contains(normalizedActionQuery)) {
                    continue;
                }
            }
            if (startBound != null) {
                if (item.timestamp == null || item.timestamp.before(startBound)) {
                    continue;
                }
            }
            if (endBound != null) {
                if (item.timestamp == null || item.timestamp.after(endBound)) {
                    continue;
                }
            }
            filtered.add(item);
        }

        Collections.sort(filtered, (a, b) -> {
            if (a.timestamp == null && b.timestamp == null) return 0;
            if (a.timestamp == null) return 1;
            if (b.timestamp == null) return -1;
            return b.timestamp.compareTo(a.timestamp);
        });

        return filtered;
    }

    private static boolean matchesCategory(@NonNull AdminAuditItem item, @NonNull String category) {
        if (CAT_ALL.equals(category)) return true;
        if (CAT_STATUS_CHANGES.equals(category)) {
            return SOURCE_STATUS_HISTORY.equals(item.sourceType);
        }
        String action = item.action.toUpperCase(Locale.US);
        switch (category) {
            case CAT_VERIFICATIONS:
                return action.contains("VERIFICATION");
            case CAT_JOBS:
                return action.contains("JOB_")
                        || action.equals(AppConstants.AUDIT_HIRING_CLOSED)
                        || action.equals(AppConstants.AUDIT_SLOT_REOPENED)
                        || action.contains("APPLICATION_SUBMITTED")
                        || action.contains("OFFER_");
            case CAT_REPORTS:
                return action.contains("REPORT_") || action.contains("PROBLEM") || action.contains("FEEDBACK");
            case CAT_ACCOUNTS_APPEALS:
                return action.contains("SUSPEND") || action.contains("RESTORE") || action.contains("APPEAL");
            case CAT_AUTH_DATA:
                return action.equals(AppConstants.AUDIT_SIGN_UP)
                        || action.equals(AppConstants.AUDIT_EMAIL_VERIFIED)
                        || action.equals(AppConstants.AUDIT_MFA_ENROLLED)
                        || action.equals(AppConstants.AUDIT_DATA_DELETION_REQUESTED);
            default:
                return true;
        }
    }

    @NonNull
    private static String resolveActorDisplay(
            @NonNull String actorId,
            @Nullable Map<String, String> userNamesByUid) {
        if (AppConstants.ACTOR_SYSTEM.equals(actorId)) return "System";
        if (userNamesByUid != null && userNamesByUid.containsKey(actorId)) {
            String name = userNamesByUid.get(actorId);
            if (name != null && !name.trim().isEmpty()) {
                return name.trim();
            }
        }
        return actorId.isEmpty() ? "Unknown" : actorId;
    }

    @NonNull
    private static Date startOfDay(@NonNull Date date) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTime();
    }

    @NonNull
    private static Date endOfDay(@NonNull Date date) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        cal.set(Calendar.HOUR_OF_DAY, 23);
        cal.set(Calendar.MINUTE, 59);
        cal.set(Calendar.SECOND, 59);
        cal.set(Calendar.MILLISECOND, 999);
        return cal.getTime();
    }

    @NonNull
    private static String safe(@Nullable String value) {
        return value != null ? value.trim() : "";
    }
}
