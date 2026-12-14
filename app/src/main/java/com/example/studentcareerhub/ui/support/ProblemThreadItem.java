package com.example.studentcareerhub.ui.support;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Problem;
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
        Problem problem = snapshot.toObject(Problem.class);
        ProblemThreadItem item = new ProblemThreadItem();
        item.problemId = snapshot.getId();
        if (problem != null) {
            item.reporterId = problem.reporterId;
            item.reporterRole = problem.reporterRole;
            item.applicationId = problem.applicationId;
            item.jobId = problem.jobId;
            item.applicationStatusSnapshot = problem.applicationStatusSnapshot;
            item.category = problem.category;
            item.status = isBlank(problem.status) ? AppConstants.TICKET_STATUS_OPEN : problem.status;
            item.createdAt = problem.createdAt;
            item.updatedAt = problem.updatedAt;
        }
        item.reporterName = snapshot.getString("reporterName");
        item.reporterEmail = snapshot.getString("reporterEmail");
        item.jobTitle = snapshot.getString("jobTitle");
        item.counterpartyId = snapshot.getString("counterpartyId");
        item.counterpartyName = snapshot.getString("counterpartyName");
        item.assignedAdminId = snapshot.getString("assignedAdminId");
        item.assignedAdminName = snapshot.getString("assignedAdminName");
        item.resolutionNote = snapshot.getString("resolutionNote");
        item.latestMessagePreview = snapshot.getString("latestMessagePreview");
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
