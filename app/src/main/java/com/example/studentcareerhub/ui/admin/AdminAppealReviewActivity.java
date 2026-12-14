package com.example.studentcareerhub.ui.admin;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Problem;
import com.example.studentcareerhub.data.model.ProblemMessage;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityAdminAppealReviewBinding;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.NotificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * Admin review screen for handling suspension appeals (from Track P's {@code /problems} thread):
 * allows replying to the suspended user, restoring their account with a note, or upholding
 * the suspension with a written rationale. All outcomes are logged via {@link AuditLogger}.
 */
public class AdminAppealReviewActivity extends AppCompatActivity {

    public static final String EXTRA_PROBLEM_ID = "extra_problem_id";

    private ActivityAdminAppealReviewBinding binding;
    private FirestoreHelper firestoreHelper;
    private String problemId;
    @Nullable private Problem currentProblem;
    @Nullable private User appellantUser;

    public static void start(@NonNull Context context, @NonNull String problemId) {
        Intent intent = new Intent(context, AdminAppealReviewActivity.class);
        intent.putExtra(EXTRA_PROBLEM_ID, problemId);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminAppealReviewBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), "Suspension Appeal");

        firestoreHelper = FirestoreHelper.getInstance();
        problemId = getIntent().getStringExtra(EXTRA_PROBLEM_ID);
        if (TextUtils.isEmpty(problemId)) {
            finish();
            return;
        }

        binding.btnSendReply.setOnClickListener(v -> sendReply());
        binding.btnRestoreAccount.setOnClickListener(v -> restoreWithNote());
        binding.btnUpholdSuspension.setOnClickListener(v -> upholdSuspension());
        binding.btnOpenLinkedReport.setOnClickListener(v -> {
            if (appellantUser != null && !TextUtils.isEmpty(appellantUser.suspendedReportId)) {
                AdminReportDetailActivity.start(this, appellantUser.suspendedReportId);
            }
        });

        loadAppeal();
    }

    private void loadAppeal() {
        binding.progressBar.setVisibility(View.VISIBLE);
        firestoreHelper.problemDoc(problemId).get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!doc.exists()) {
                        binding.progressBar.setVisibility(View.GONE);
                        SnackbarHelper.showLong(binding.getRoot(), "Appeal thread not found.");
                        return;
                    }
                    currentProblem = FirestoreHelper.safeProblemFromSnapshot(doc);
                    if (currentProblem == null) {
                        binding.progressBar.setVisibility(View.GONE);
                        SnackbarHelper.showLong(binding.getRoot(), "Failed to load appeal thread.");
                        return;
                    }
                    if (TextUtils.isEmpty(currentProblem.problemId)) {
                        currentProblem.problemId = doc.getId();
                    }

                    loadAppellantUser(currentProblem.reporterId);
                    loadMessages();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to load appeal: " + e.getMessage());
                });
    }

    private void loadAppellantUser(@Nullable String reporterId) {
        if (TextUtils.isEmpty(reporterId) || currentProblem == null) return;
        firestoreHelper.userDoc(reporterId).get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed() || currentProblem == null) return;
                    appellantUser = FirestoreHelper.safeToObject(doc, User.class);
                    if (appellantUser != null) appellantUser.uid = doc.getId();

                    String name = (appellantUser != null && !TextUtils.isEmpty(appellantUser.name))
                            ? appellantUser.name : reporterId;
                    binding.tvAppellantHeader.setText(name + " (" + safe(currentProblem.reporterRole) + ")"
                            + " • Appeal: " + safe(currentProblem.status));

                    StringBuilder details = new StringBuilder();
                    String state = appellantUser != null ? safe(appellantUser.accountState) : "UNKNOWN";
                    details.append("Account State: ").append(state);
                    if (appellantUser != null && !TextUtils.isEmpty(appellantUser.suspendedReason)) {
                        details.append("\nSuspension Reason: ").append(appellantUser.suspendedReason);
                    }
                    binding.tvSuspensionDetails.setText(details.toString());

                    boolean hasLinkedReport = appellantUser != null
                            && !TextUtils.isEmpty(appellantUser.suspendedReportId);
                    binding.btnOpenLinkedReport.setVisibility(hasLinkedReport ? View.VISIBLE : View.GONE);

                    boolean isSuspended = appellantUser != null
                            && AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(appellantUser.accountState);
                    binding.btnRestoreAccount.setEnabled(isSuspended);
                    binding.btnUpholdSuspension.setEnabled(isSuspended);
                });
    }

    private void loadMessages() {
        firestoreHelper.problemMessagesCol(problemId)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get()
                .addOnSuccessListener(snapshots -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.layoutMessagesContainer.removeAllViews();

                    if (snapshots.isEmpty()) {
                        TextView empty = new TextView(this);
                        empty.setText("No messages in this appeal thread yet.");
                        empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
                        empty.setPadding(8, 16, 8, 16);
                        binding.layoutMessagesContainer.addView(empty);
                        return;
                    }

                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        ProblemMessage message = FirestoreHelper.safeToObject(doc, ProblemMessage.class);
                        if (message != null) {
                            if (TextUtils.isEmpty(message.messageId)) {
                                message.messageId = doc.getId();
                            }
                            addMessageBubble(message);
                        }
                    }
                    binding.scrollMessages.post(() -> binding.scrollMessages.fullScroll(View.FOCUS_DOWN));
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                });
    }

    private void addMessageBubble(@NonNull ProblemMessage message) {
        boolean isAdmin = AppConstants.ROLE_ADMIN.equals(message.senderRole);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(ContextCompat.getColor(
                this, isAdmin ? R.color.primary_light : R.color.surface));
        card.setPadding(24, 16, 24, 16);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = 10;
        card.setLayoutParams(params);

        TextView tvSender = new TextView(this);
        String role = !TextUtils.isEmpty(message.senderRole) ? message.senderRole : "USER";
        String senderName = !TextUtils.isEmpty(message.senderName) ? message.senderName : role;
        String time = message.createdAt != null ? " • " + DateUtil.getRelativeTime(message.createdAt) : "";
        tvSender.setText(senderName + " (" + role + ")" + time);
        tvSender.setTextColor(ContextCompat.getColor(
                this, isAdmin ? R.color.primary : R.color.text_secondary));
        tvSender.setTypeface(null, Typeface.BOLD);
        tvSender.setTextSize(12f);

        TextView tvText = new TextView(this);
        tvText.setText(safe(message.text));
        tvText.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvText.setTextSize(14f);
        tvText.setPadding(0, 6, 0, 0);

        card.addView(tvSender);
        card.addView(tvText);
        binding.layoutMessagesContainer.addView(card);
    }

    private void sendReply() {
        if (currentProblem == null) return;
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;
        String text = binding.etReply.getText() != null ? binding.etReply.getText().toString().trim() : "";
        if (text.isEmpty()) {
            binding.tilReply.setError("Enter a reply message.");
            return;
        }
        binding.tilReply.setError(null);

        setInputsEnabled(false);
        Date now = new Date();
        WriteBatch batch = firestoreHelper.getDb().batch();

        ProblemMessage msg = new ProblemMessage();
        msg.senderId = adminUid;
        msg.senderRole = AppConstants.ROLE_ADMIN;
        msg.senderName = "Administrator";
        msg.text = text;
        msg.createdAt = now;
        batch.set(firestoreHelper.problemMessagesCol(problemId).document(), msg);

        Map<String, Object> problemUpdates = new HashMap<>();
        problemUpdates.put("updatedAt", now);
        if (AppConstants.TICKET_STATUS_OPEN.equals(currentProblem.status)) {
            problemUpdates.put("status", AppConstants.TICKET_STATUS_IN_REVIEW);
        }
        batch.update(firestoreHelper.problemDoc(problemId), problemUpdates);

        Map<String, Object> notifData = new HashMap<>();
        notifData.put("problemId", problemId);
        NotificationHelper.addToBatch(
                batch,
                currentProblem.reporterId,
                NotificationHelper.TYPE_JOB_NOTICE,
                "Appeal Reply Received",
                "An administrator replied to your suspension appeal: " + text,
                notifData);

        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                "APPEAL_REPLIED",
                "PROBLEM",
                problemId,
                "Replied to suspension appeal for user " + currentProblem.reporterId);

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    setInputsEnabled(true);
                    binding.etReply.setText("");
                    SnackbarHelper.show(binding.getRoot(), "Reply sent.");
                    loadAppeal();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    setInputsEnabled(true);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to send reply: " + e.getMessage());
                });
    }

    private void restoreWithNote() {
        if (currentProblem == null || appellantUser == null) return;
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;
        String note = binding.etReply.getText() != null ? binding.etReply.getText().toString().trim() : "";
        if (note.isEmpty()) {
            binding.tilReply.setError("Enter a written note to restore this account.");
            return;
        }
        binding.tilReply.setError(null);
        setInputsEnabled(false);

        AdminAccountActionHelper.restoreAccount(
                adminUid,
                appellantUser,
                "Appeal approved: " + note,
                new AdminAccountActionHelper.ActionCallback() {
                    @Override
                    public void onSuccess() {
                        closeAppealThread(adminUid,
                                "Account restored. Admin note: " + note,
                                "APPEAL_RESTORED",
                                "Restored account from suspension appeal: " + note);
                    }

                    @Override
                    public void onError(@NonNull Exception exception) {
                        if (isFinishing() || isDestroyed()) return;
                        setInputsEnabled(true);
                        SnackbarHelper.showLong(binding.getRoot(),
                                "Failed to restore account: " + exception.getMessage());
                    }
                });
    }

    private void upholdSuspension() {
        if (currentProblem == null || appellantUser == null) return;
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;
        String note = binding.etReply.getText() != null ? binding.etReply.getText().toString().trim() : "";
        if (note.isEmpty()) {
            binding.tilReply.setError("Enter a written reason to uphold the suspension.");
            return;
        }
        binding.tilReply.setError(null);
        setInputsEnabled(false);

        closeAppealThread(adminUid,
                "Suspension upheld. Admin decision: " + note,
                "SUSPENSION_UPHELD",
                "Upheld suspension on appeal for user " + appellantUser.uid + ": " + note);
    }

    private void closeAppealThread(
            @NonNull String adminUid,
            @NonNull String closingMessage,
            @NonNull String auditAction,
            @NonNull String auditDetails) {
        if (currentProblem == null) return;
        Date now = new Date();
        WriteBatch batch = firestoreHelper.getDb().batch();

        ProblemMessage msg = new ProblemMessage();
        msg.senderId = adminUid;
        msg.senderRole = AppConstants.ROLE_ADMIN;
        msg.senderName = "Administrator";
        msg.text = closingMessage;
        msg.createdAt = now;
        batch.set(firestoreHelper.problemMessagesCol(problemId).document(), msg);

        Map<String, Object> problemUpdates = new HashMap<>();
        problemUpdates.put("status", AppConstants.TICKET_STATUS_RESOLVED);
        problemUpdates.put("updatedAt", now);
        batch.update(firestoreHelper.problemDoc(problemId), problemUpdates);

        Map<String, Object> notifData = new HashMap<>();
        notifData.put("problemId", problemId);
        NotificationHelper.addToBatch(
                batch,
                currentProblem.reporterId,
                NotificationHelper.TYPE_JOB_NOTICE,
                "Suspension Appeal Decision",
                closingMessage,
                notifData);

        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                auditAction,
                "PROBLEM",
                problemId,
                auditDetails);

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    setInputsEnabled(true);
                    binding.etReply.setText("");
                    SnackbarHelper.show(binding.getRoot(), "Appeal decision recorded.");
                    loadAppeal();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    setInputsEnabled(true);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Failed to update appeal thread: " + e.getMessage());
                });
    }

    private void setInputsEnabled(boolean enabled) {
        binding.progressBar.setVisibility(enabled ? View.GONE : View.VISIBLE);
        binding.btnSendReply.setEnabled(enabled);
        binding.btnRestoreAccount.setEnabled(enabled);
        binding.btnUpholdSuspension.setEnabled(enabled);
    }

    @NonNull
    private static String safe(@Nullable String val) {
        return val != null && !val.trim().isEmpty() ? val.trim() : "—";
    }
}
