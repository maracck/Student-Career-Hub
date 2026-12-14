package com.example.studentcareerhub.ui.support;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Problem;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.Date;

/**
 * View-model wrapper around {@link Problem} that reads both the Stage 0 model fields and
 * Track P's optional metadata fields from a Firestore {@link DocumentSnapshot}.
 */
public class ProblemThreadItem {

    public String problemId;
    public String reporterId;
    public String reporterRole;
    public String reporterName;
    public String reporterEmail;
    public String applicationId;
    public String jobId;
    public String jobTitle;
    public String applicationStatusSnapshot;
    public String counterpartyId;
    public String counterpartyName;
    public String category;
    public String status = AppConstants.TICKET_STATUS_OPEN;
    public String assignedAdminId;
    public String assignedAdminName;
    public String resolutionNote;
    public String latestMessagePreview;
    public Date createdAt;
    public Date updatedAt;

    public ProblemThreadItem() {}

    @NonNull
    public static ProblemThreadItem fromSnapshot(@NonNull DocumentSnapshot snapshot) {
        Problem problem = FirestoreHelper.safeProblemFromSnapshot(snapshot);
        ProblemThreadItem item = new ProblemThreadItem();
        item.problemId = snapshot.getId();
        if (problem != null) {
            if (!isBlank(problem.problemId)) {
                item.problemId = problem.problemId;
            }
            item.reporterId = problem.reporterId;
            item.reporterRole = problem.reporterRole;
            item.applicationId = problem.applicationId;
            item.jobId = problem.jobId;
            item.applicationStatusSnapshot = problem.applicationStatusSnapshot;
            item.category = problem.category;
            item.status = isBlank(problem.status) ? AppConstants.TICKET_STATUS_OPEN : problem.status;
            item.createdAt = problem.createdAt;
            item.updatedAt = problem.updatedAt;
        } else {
            item.reporterId = FirestoreHelper.safeGetString(snapshot, "reporterId");
            item.reporterRole = FirestoreHelper.safeGetString(snapshot, "reporterRole");
            item.applicationId = FirestoreHelper.safeGetString(snapshot, "applicationId");
            item.jobId = FirestoreHelper.safeGetString(snapshot, "jobId");
            item.applicationStatusSnapshot = FirestoreHelper.safeGetString(snapshot, "applicationStatusSnapshot");
            item.category = FirestoreHelper.safeGetString(snapshot, "category");
            String rawStatus = FirestoreHelper.safeGetString(snapshot, "status");
            item.status = isBlank(rawStatus) ? AppConstants.TICKET_STATUS_OPEN : rawStatus;
            item.createdAt = FirestoreHelper.safeGetDate(snapshot, "createdAt");
            item.updatedAt = FirestoreHelper.safeGetDate(snapshot, "updatedAt");
        }
        item.reporterName = FirestoreHelper.safeGetString(snapshot, "reporterName");
        item.reporterEmail = FirestoreHelper.safeGetString(snapshot, "reporterEmail");
        item.jobTitle = FirestoreHelper.safeGetString(snapshot, "jobTitle");
        item.counterpartyId = FirestoreHelper.safeGetString(snapshot, "counterpartyId");
        item.counterpartyName = FirestoreHelper.safeGetString(snapshot, "counterpartyName");
        item.assignedAdminId = FirestoreHelper.safeGetString(snapshot, "assignedAdminId");
        item.assignedAdminName = FirestoreHelper.safeGetString(snapshot, "assignedAdminName");
        item.resolutionNote = FirestoreHelper.safeGetString(snapshot, "resolutionNote");
        item.latestMessagePreview = FirestoreHelper.safeGetString(snapshot, "latestMessagePreview");
        return item;
    }

    @Nullable
    public Date getSortTimestamp() {
        return updatedAt != null ? updatedAt : createdAt;
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.trim().isEmpty();
    }
}
