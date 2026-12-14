package com.example.studentcareerhub.ui.common;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.StatusHistoryEntry;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Reusable status timeline view built from {@code /applications/{id}/statusHistory} (Track A).
 * Preserves the Stage 0 public signature {@link #bind(String)}.
 */
public class StatusTimelineView extends LinearLayout {

    public StatusTimelineView(@NonNull Context context) {
        super(context);
        init();
    }

    public StatusTimelineView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public StatusTimelineView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setOrientation(VERTICAL);
    }

    public void bind(@Nullable String applicationId) {
        bind(applicationId, null);
    }

    public void bind(@Nullable String applicationId, @Nullable Application preloadedApplication) {
        removeAllViews();
        if (TextUtils.isEmpty(applicationId)) {
            addMessageRow("No application history available.");
            return;
        }

        addMessageRow("Loading status history…");
        FirestoreHelper helper = FirestoreHelper.getInstance();

        Task<QuerySnapshot> historyTask = helper.statusHistoryCol(applicationId)
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .get();

        Task<DocumentSnapshot> appTask = preloadedApplication != null
                ? Tasks.forResult(null)
                : helper.applicationDoc(applicationId).get();

        Tasks.whenAllComplete(historyTask, appTask)
                .addOnSuccessListener(tasks -> {
                    removeAllViews();
                    if (!historyTask.isSuccessful() || historyTask.getResult() == null) {
                        addMessageRow("Unable to load status history.");
                        return;
                    }

                    Application resolvedApp = preloadedApplication;
                    if (resolvedApp == null && appTask.isSuccessful()
                            && appTask.getResult() != null && appTask.getResult().exists()) {
                        resolvedApp = appTask.getResult().toObject(Application.class);
                    }

                    List<StatusHistoryEntry> entries = new ArrayList<>();
                    for (DocumentSnapshot doc : historyTask.getResult().getDocuments()) {
                        StatusHistoryEntry entry = doc.toObject(StatusHistoryEntry.class);
                        if (entry != null) {
                            entries.add(entry);
                        }
                    }

                    if (entries.isEmpty()) {
                        Date submittedAt = resolvedApp != null ? resolvedApp.appliedAt : null;
                        StatusHistoryEntry initial = new StatusHistoryEntry(
                                applicationId,
                                resolvedApp != null ? resolvedApp.studentId : "",
                                AppConstants.ROLE_STUDENT,
                                "",
                                resolvedApp != null && !TextUtils.isEmpty(resolvedApp.status)
                                        ? resolvedApp.status : AppConstants.STATUS_PENDING,
                                "Application submitted",
                                submittedAt);
                        entries.add(initial);
                    } else if (!AppConstants.STATUS_PENDING.equals(entries.get(0).toStatus)) {
                        // Prepend submission milestone so the full path (Pending -> Under review -> ...) is clear
                        Date submittedAt = resolvedApp != null && resolvedApp.appliedAt != null
                                ? resolvedApp.appliedAt
                                : entries.get(0).timestamp;
                        StatusHistoryEntry initial = new StatusHistoryEntry(
                                applicationId,
                                resolvedApp != null ? resolvedApp.studentId : "",
                                AppConstants.ROLE_STUDENT,
                                "",
                                AppConstants.STATUS_PENDING,
                                "Application submitted",
                                submittedAt);
                        entries.add(0, initial);
                    }

                    for (int index = 0; index < entries.size(); index++) {
                        boolean isLast = (index == entries.size() - 1);
                        addTimelineStep(entries.get(index), isLast);
                    }
                })
                .addOnFailureListener(e -> {
                    removeAllViews();
                    addMessageRow("Unable to load status history.");
                });
    }

    private void addTimelineStep(@NonNull StatusHistoryEntry entry, boolean isCurrentStep) {
        Context context = getContext();
        float density = context.getResources().getDisplayMetrics().density;
        int dotSize = Math.round(12 * density);
        int lineWidth = Math.round(2 * density);
        int railWidth = Math.round(24 * density);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // Left rail: dot + connector line
        LinearLayout rail = new LinearLayout(context);
        rail.setOrientation(VERTICAL);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        rail.setLayoutParams(new LayoutParams(railWidth, LayoutParams.MATCH_PARENT));

        View dot = new View(context);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dotSize, dotSize);
        dotParams.topMargin = Math.round(4 * density);
        dot.setLayoutParams(dotParams);
        GradientDrawable dotDrawable = new GradientDrawable();
        dotDrawable.setShape(GradientDrawable.OVAL);
        dotDrawable.setColor(resolveStepColor(entry.toStatus, isCurrentStep));
        dot.setBackground(dotDrawable);
        rail.addView(dot);

        if (!isCurrentStep) {
            View connector = new View(context);
            LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(lineWidth, 0, 1f);
            lineParams.topMargin = Math.round(4 * density);
            lineParams.bottomMargin = Math.round(2 * density);
            connector.setLayoutParams(lineParams);
            connector.setBackgroundColor(ContextCompat.getColor(context, R.color.border));
            rail.addView(connector);
        }

        row.addView(rail);

        // Right content column
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(VERTICAL);
        LinearLayout.LayoutParams contentParams = new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 1f);
        contentParams.setMarginStart(Math.round(8 * density));
        contentParams.bottomMargin = isCurrentStep ? 0 : Math.round(14 * density);
        content.setLayoutParams(contentParams);

        TextView tvStage = new TextView(context);
        tvStage.setText(AppConstants.getStudentStatusLabel(entry.toStatus));
        tvStage.setTextSize(14f);
        tvStage.setTypeface(null, isCurrentStep ? Typeface.BOLD : Typeface.NORMAL);
        tvStage.setTextColor(isCurrentStep
                ? resolveStepColor(entry.toStatus, true)
                : ContextCompat.getColor(context, R.color.text_primary));
        content.addView(tvStage);

        String actorLabel = formatActorRole(entry.actorRole);
        String timeLabel = entry.timestamp != null
                ? DateUtil.formatDate(entry.timestamp) + " · " + DateUtil.getShortTime(entry.timestamp)
                : "";
        String metaText = !actorLabel.isEmpty() && !timeLabel.isEmpty()
                ? actorLabel + " • " + timeLabel
                : (!timeLabel.isEmpty() ? timeLabel : actorLabel);
        if (!metaText.isEmpty()) {
            TextView tvMeta = new TextView(context);
            tvMeta.setText(metaText);
            tvMeta.setTextSize(12f);
            tvMeta.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            content.addView(tvMeta);
        }

        if (entry.reason != null && !entry.reason.trim().isEmpty()) {
            TextView tvReason = new TextView(context);
            tvReason.setText(entry.reason.trim());
            tvReason.setTextSize(12f);
            tvReason.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            tvReason.setPadding(
                    Math.round(8 * density),
                    Math.round(4 * density),
                    Math.round(8 * density),
                    Math.round(4 * density));
            LinearLayout.LayoutParams reasonParams = new LinearLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            reasonParams.topMargin = Math.round(4 * density);
            tvReason.setLayoutParams(reasonParams);
            tvReason.setBackgroundColor(ContextCompat.getColor(context, R.color.primary_light));
            content.addView(tvReason);
        }

        row.addView(content);
        addView(row);
    }

    private int resolveStepColor(@Nullable String status, boolean isCurrentStep) {
        Context context = getContext();
        if (AppConstants.STATUS_REJECTED.equals(status)
                || AppConstants.STATUS_OFFER_RESCINDED.equals(status)
                || AppConstants.STATUS_HIRE_CANCELLED.equals(status)
                || AppConstants.STATUS_JOB_CLOSED.equals(status)
                || AppConstants.STATUS_OFFER_EXPIRED.equals(status)
                || AppConstants.STATUS_OFFER_DECLINED.equals(status)
                || AppConstants.STATUS_WITHDRAWN.equals(status)) {
            return ContextCompat.getColor(context, R.color.error);
        }
        if (isCurrentStep) {
            return ContextCompat.getColor(context, R.color.primary);
        }
        return ContextCompat.getColor(context, R.color.secondary_dark);
    }

    @NonNull
    private String formatActorRole(@Nullable String actorRole) {
        if (actorRole == null || actorRole.trim().isEmpty()) return "";
        switch (actorRole) {
            case AppConstants.ROLE_EMPLOYER: return "Employer";
            case AppConstants.ROLE_STUDENT:  return "Student";
            case AppConstants.ROLE_ADMIN:    return "Admin";
            case AppConstants.ACTOR_SYSTEM:  return "System";
            default:                         return actorRole;
        }
    }

    private void addMessageRow(@NonNull String message) {
        TextView row = new TextView(getContext());
        row.setText(message);
        row.setGravity(Gravity.START);
        row.setTextColor(ContextCompat.getColor(getContext(), R.color.text_secondary));
        row.setTextSize(13f);
        addView(row);
    }
}
