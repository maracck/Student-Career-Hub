package com.example.studentcareerhub.ui.common;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.StatusHistoryEntry;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;

/**
 * Reusable status timeline view (Stage 0 shell; Track A expands styling and full timeline UX).
 * Fixed Stage 0 public signature: {@link #bind(String)}.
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
        removeAllViews();
        if (applicationId == null || applicationId.trim().isEmpty()) {
            addMessageRow("No application history available.");
            return;
        }

        addMessageRow("Loading status history…");
        FirestoreHelper.getInstance().statusHistoryCol(applicationId)
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    removeAllViews();
                    if (querySnapshot.isEmpty()) {
                        addMessageRow("Submitted — awaiting review.");
                        return;
                    }
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        StatusHistoryEntry entry = doc.toObject(StatusHistoryEntry.class);
                        if (entry != null) {
                            addTimelineItem(entry);
                        }
                    }
                })
                .addOnFailureListener(e -> {
                    removeAllViews();
                    addMessageRow("Unable to load status history.");
                });
    }

    private void addTimelineItem(@NonNull StatusHistoryEntry entry) {
        TextView row = new TextView(getContext());
        String label = AppConstants.getStudentStatusLabel(entry.toStatus);
        String time = entry.timestamp != null ? " • " + DateUtil.formatDate(entry.timestamp) : "";
        String reason = (entry.reason != null && !entry.reason.trim().isEmpty())
                ? "\nReason: " + entry.reason.trim()
                : "";
        row.setText("• " + label + time + reason);
        row.setTextColor(ContextCompat.getColor(getContext(), R.color.text_primary));
        row.setTextSize(13f);
        row.setPadding(0, 6, 0, 6);
        addView(row);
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
