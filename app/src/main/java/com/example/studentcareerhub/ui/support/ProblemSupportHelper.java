package com.example.studentcareerhub.ui.support;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.util.NotificationHelper;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure business logic and Firestore notification helpers for Track P problem reports,
 * suspension appeals, feedback submissions, and the Admin Problem Inbox.
 */
public final class ProblemSupportHelper {

    public static final String CATEGORY_FEEDBACK_SUGGESTIONS = "Feedback & Suggestions";

    public static final String AUDIT_PROBLEM_CREATED = "PROBLEM_CREATED";
    public static final String AUDIT_FEEDBACK_SUBMITTED = "FEEDBACK_SUBMITTED";
    public static final String AUDIT_PROBLEM_IN_REVIEW = "PROBLEM_IN_REVIEW";
    public static final String AUDIT_PROBLEM_RESOLVED = "PROBLEM_RESOLVED";
    public static final String AUDIT_PROBLEM_REOPENED = "PROBLEM_REOPENED";
    public static final String AUDIT_PROBLEM_REPLIED = "PROBLEM_REPLIED";

    private static final int MAX_PREVIEW_LENGTH = 140;

    private ProblemSupportHelper() {}

    /**
     * Returns the ordered list of selectable categories for the given user role, appending
     * {@code prefilledCategory} if it is custom (such as {@link #CATEGORY_FEEDBACK_SUGGESTIONS}).
     */
    @NonNull
    public static List<String> getCategoriesForRole(
            @Nullable String role,
            @Nullable String prefilledCategory) {
        Set<String> categories = new LinkedHashSet<>();
        if (AppConstants.ROLE_STUDENT.equals(role)) {
            categories.addAll(AppConstants.STUDENT_PROBLEM_CATEGORIES);
        } else if (AppConstants.ROLE_EMPLOYER.equals(role)) {
            categories.addAll(AppConstants.EMPLOYER_PROBLEM_CATEGORIES);
        } else {
            categories.addAll(AppConstants.STUDENT_PROBLEM_CATEGORIES);
            categories.addAll(AppConstants.EMPLOYER_PROBLEM_CATEGORIES);
        }
        if (hasText(prefilledCategory)) {
            String trimmedPrefill = prefilledCategory.trim();
            boolean alreadyIncluded = false;
            for (String existing : categories) {
                if (existing.equalsIgnoreCase(trimmedPrefill)) {
                    alreadyIncluded = true;
                    break;
                }
            }
            if (!alreadyIncluded) {
                categories.add(trimmedPrefill);
            }
        }
        return new ArrayList<>(categories);
    }

    /**
     * Returns the ordered, deduplicated list of categories shown in Admin Problem Inbox filters.
     */
    @NonNull
    public static List<String> getAllInboxCategories() {
        Set<String> categories = new LinkedHashSet<>();
        categories.add(AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION);
        categories.add(AppConstants.PROBLEM_CAT_SCHEDULE_CONFLICT);
        categories.addAll(AppConstants.STUDENT_PROBLEM_CATEGORIES);
        categories.addAll(AppConstants.EMPLOYER_PROBLEM_CATEGORIES);
        categories.add(CATEGORY_FEEDBACK_SUGGESTIONS);
        return new ArrayList<>(categories);
    }

    public static boolean isSuspensionAppeal(@Nullable String category) {
        return category != null
                && AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION.equalsIgnoreCase(category.trim());
    }

    public static boolean isScheduleConflict(@Nullable String category) {
        return category != null
                && AppConstants.PROBLEM_CAT_SCHEDULE_CONFLICT.equalsIgnoreCase(category.trim());
    }

    @NonNull
    public static String getStatusDisplayLabel(@Nullable String status) {
        if (AppConstants.TICKET_STATUS_IN_REVIEW.equals(status)) {
            return "In review";
        }
        if (AppConstants.TICKET_STATUS_RESOLVED.equals(status)) {
            return "Resolved";
        }
        return "Open";
    }

    public static boolean isValidStatusTransition(
            @Nullable String currentStatus,
            @Nullable String targetStatus) {
        if (!hasText(targetStatus)) {
            return false;
        }
        String normalizedCurrent = hasText(currentStatus)
                ? currentStatus.trim()
                : AppConstants.TICKET_STATUS_OPEN;
        String normalizedTarget = targetStatus.trim();
        if (AppConstants.TICKET_STATUS_OPEN.equals(normalizedCurrent)) {
            return AppConstants.TICKET_STATUS_IN_REVIEW.equals(normalizedTarget)
                    || AppConstants.TICKET_STATUS_RESOLVED.equals(normalizedTarget);
        }
        if (AppConstants.TICKET_STATUS_IN_REVIEW.equals(normalizedCurrent)) {
            return AppConstants.TICKET_STATUS_RESOLVED.equals(normalizedTarget)
                    || AppConstants.TICKET_STATUS_IN_REVIEW.equals(normalizedTarget);
        }
        if (AppConstants.TICKET_STATUS_RESOLVED.equals(normalizedCurrent)) {
            return AppConstants.TICKET_STATUS_OPEN.equals(normalizedTarget);
        }
        return false;
    }

    public static boolean validateResolutionNote(@Nullable String resolutionNote) {
        return resolutionNote != null && resolutionNote.trim().length() >= 3;
    }

    @NonNull
    public static String buildPreview(
            @Nullable String messageText,
            @Nullable String attachmentName) {
        if (hasText(messageText)) {
            String singleLine = messageText.trim().replaceAll("\\s+", " ");
            if (singleLine.length() <= MAX_PREVIEW_LENGTH) {
                return singleLine;
            }
            return singleLine.substring(0, MAX_PREVIEW_LENGTH - 3) + "...";
        }
        if (hasText(attachmentName)) {
            return "Attached evidence: " + attachmentName.trim();
        }
        return "";
    }

    @NonNull
    public static String resolveCreationAuditAction(@Nullable String category) {
        if (isSuspensionAppeal(category)) {
            return AppConstants.AUDIT_SUSPENSION_APPEALED;
        }
        if (category != null && CATEGORY_FEEDBACK_SUGGESTIONS.equalsIgnoreCase(category.trim())) {
            return AUDIT_FEEDBACK_SUBMITTED;
        }
        return AUDIT_PROBLEM_CREATED;
    }

    @NonNull
    public static List<ProblemThreadItem> filterProblems(
            @NonNull List<ProblemThreadItem> problems,
            @Nullable String statusFilter,
            @Nullable String roleFilter,
            @Nullable String categoryFilter,
            @Nullable String searchQuery) {
        List<ProblemThreadItem> filtered = new ArrayList<>();
        String normalizedQuery = hasText(searchQuery)
                ? searchQuery.trim().toLowerCase(Locale.ROOT)
                : "";

        for (ProblemThreadItem problem : problems) {
            String status = hasText(problem.status) ? problem.status : AppConstants.TICKET_STATUS_OPEN;
            if (hasText(statusFilter) && !statusFilter.equals(status)) {
                continue;
            }
            if (hasText(roleFilter) && !roleFilter.equals(problem.reporterRole)) {
                continue;
            }
            if (hasText(categoryFilter)) {
                String problemCategory = problem.category != null ? problem.category.trim() : "";
                if (!categoryFilter.trim().equalsIgnoreCase(problemCategory)) {
                    continue;
                }
            }
            if (!normalizedQuery.isEmpty() && !matchesSearchQuery(problem, normalizedQuery)) {
                continue;
            }
            filtered.add(problem);
        }
        return filtered;
    }

    private static boolean matchesSearchQuery(
            @NonNull ProblemThreadItem problem,
            @NonNull String normalizedQuery) {
        String haystack = (safe(problem.category) + " "
                + safe(problem.reporterName) + " "
                + safe(problem.reporterEmail) + " "
                + safe(problem.reporterId) + " "
                + safe(problem.jobTitle) + " "
                + safe(problem.applicationId) + " "
                + safe(problem.counterpartyName) + " "
                + safe(problem.latestMessagePreview) + " "
                + safe(problem.resolutionNote))
                .toLowerCase(Locale.ROOT);
        return haystack.contains(normalizedQuery);
    }

    public static void sortProblemsNewestFirst(@NonNull List<ProblemThreadItem> problems) {
        problems.sort((first, second) -> {
            java.util.Date firstDate = first.getSortTimestamp();
            java.util.Date secondDate = second.getSortTimestamp();
            if (firstDate == null && secondDate == null) return 0;
            if (firstDate == null) return 1;
            if (secondDate == null) return -1;
            return secondDate.compareTo(firstDate);
        });
    }

    /**
     * Picks the best existing suspension appeal thread for a suspended user:
     * prefers the newest {@code OPEN} or {@code IN_REVIEW} appeal, falling back to the
     * newest {@code RESOLVED} appeal if no active appeal exists.
     */
    @Nullable
    public static ProblemThreadItem findPreferredExistingAppeal(
            @NonNull List<ProblemThreadItem> userProblems) {
        List<ProblemThreadItem> appeals = new ArrayList<>();
        for (ProblemThreadItem item : userProblems) {
            if (isSuspensionAppeal(item.category)) {
                appeals.add(item);
            }
        }
        if (appeals.isEmpty()) {
            return null;
        }
        sortProblemsNewestFirst(appeals);
        for (ProblemThreadItem appeal : appeals) {
            String status = hasText(appeal.status) ? appeal.status : AppConstants.TICKET_STATUS_OPEN;
            if (AppConstants.TICKET_STATUS_OPEN.equals(status)
                    || AppConstants.TICKET_STATUS_IN_REVIEW.equals(status)) {
                return appeal;
            }
        }
        return appeals.get(0);
    }

    /**
     * Notifies the assigned admin (or all admins if unassigned) about a new problem or reply.
     */
    public static void notifyAdminsOfProblemEvent(
            @NonNull String problemId,
            @Nullable String category,
            @NonNull String title,
            @NonNull String body,
            @Nullable String assignedAdminId) {
        Map<String, Object> notificationData = new HashMap<>();
        notificationData.put("problemId", problemId);
        if (hasText(category)) {
            notificationData.put("category", category);
        }

        if (hasText(assignedAdminId)) {
            NotificationHelper.send(
                    assignedAdminId,
                    NotificationHelper.TYPE_JOB_NOTICE,
                    title,
                    body,
                    notificationData);
            return;
        }

        FirestoreHelper.getInstance().usersCol()
                .whereEqualTo("role", AppConstants.ROLE_ADMIN)
                .get()
                .addOnSuccessListener(snapshots -> {
                    for (DocumentSnapshot adminDoc : snapshots.getDocuments()) {
                        User adminUser = adminDoc.toObject(User.class);
                        if (adminUser != null && AppConstants.ACCOUNT_STATE_SUSPENDED
                                .equalsIgnoreCase(adminUser.accountState)) {
                            continue;
                        }
                        NotificationHelper.send(
                                adminDoc.getId(),
                                NotificationHelper.TYPE_JOB_NOTICE,
                                title,
                                body,
                                notificationData);
                    }
                });
    }

    /**
     * Appends an in-app notification for the problem reporter inside an existing {@link WriteBatch}.
     */
    public static void addReporterNotificationToBatch(
            @NonNull WriteBatch batch,
            @Nullable String reporterId,
            @NonNull String problemId,
            @Nullable String category,
            @NonNull String title,
            @NonNull String body) {
        if (!hasText(reporterId)) {
            return;
        }
        Map<String, Object> notificationData = new HashMap<>();
        notificationData.put("problemId", problemId);
        if (hasText(category)) {
            notificationData.put("category", category);
        }
        NotificationHelper.addToBatch(
                batch,
                reporterId,
                NotificationHelper.TYPE_JOB_NOTICE,
                title,
                body,
                notificationData);
    }

    private static boolean hasText(@Nullable String value) {
        return value != null && !value.trim().isEmpty();
    }

    @NonNull
    private static String safe(@Nullable String value) {
        return value != null ? value.trim() : "";
    }
}
