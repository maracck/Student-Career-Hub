package com.example.studentcareerhub.ui.support;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityHelpBinding;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * General Help & Support screen (Track P) reachable from Student and Employer profiles.
 * Provides FAQs/guidance, new problem thread submission, feedback/suggestion submission,
 * and a filterable list of the user's own submitted problem threads.
 */
public class HelpActivity extends AppCompatActivity {

    private ActivityHelpBinding binding;
    private FirestoreHelper firestoreHelper;
    private ProblemListAdapter problemAdapter;
    private final List<ProblemThreadItem> userProblems = new ArrayList<>();

    private String currentUserId;
    private String currentUserRole = AppConstants.ROLE_STUDENT;
    private String currentUserName = "";
    private String currentUserEmail = "";
    @Nullable private String selectedStatusFilter = null;

    public static void start(@NonNull Context context) {
        context.startActivity(new Intent(context, HelpActivity.class));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityHelpBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), "Help & Support");

        currentUserId = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(currentUserId)) {
            finish();
            return;
        }
        firestoreHelper = FirestoreHelper.getInstance();

        problemAdapter = new ProblemListAdapter(false, problem -> {
            if (!TextUtils.isEmpty(problem.problemId)) {
                ProblemThreadActivity.openExisting(this, problem.problemId);
            }
        });
        binding.rvMyProblems.setLayoutManager(new LinearLayoutManager(this));
        binding.rvMyProblems.setAdapter(problemAdapter);

        populateFaqs();
        setupListeners();
        loadCurrentUserInfo();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadUserProblems();
    }

    private void setupListeners() {
        binding.btnReportProblem.setOnClickListener(v ->
                ProblemThreadActivity.start(this, null, null));
        binding.btnSubmitFeedback.setOnClickListener(v -> showSubmitFeedbackDialog());
        binding.swipeRefresh.setOnRefreshListener(this::loadUserProblems);

        binding.chipGroupMyStatus.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipHelpOpen) {
                selectedStatusFilter = AppConstants.TICKET_STATUS_OPEN;
            } else if (id == R.id.chipHelpInReview) {
                selectedStatusFilter = AppConstants.TICKET_STATUS_IN_REVIEW;
            } else if (id == R.id.chipHelpResolved) {
                selectedStatusFilter = AppConstants.TICKET_STATUS_RESOLVED;
            } else {
                selectedStatusFilter = null;
            }
            applyFilter();
        });
    }

    private void loadCurrentUserInfo() {
        firestoreHelper.userDoc(currentUserId).get()
                .addOnSuccessListener(snapshot -> {
                    if (isFinishing() || isDestroyed() || !snapshot.exists()) return;
                    User user = FirestoreHelper.safeToObject(snapshot, User.class);
                    if (user == null) return;
                    currentUserRole = !TextUtils.isEmpty(user.role)
                            ? user.role
                            : AppConstants.ROLE_STUDENT;
                    currentUserName = !TextUtils.isEmpty(user.name) ? user.name.trim() : "";
                    currentUserEmail = !TextUtils.isEmpty(user.email) ? user.email.trim() : "";
                });
    }

    private void loadUserProblems() {
        binding.swipeRefresh.setRefreshing(true);
        firestoreHelper.problemsCol()
                .whereEqualTo("reporterId", currentUserId)
                .get()
                .addOnSuccessListener(snapshots -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.swipeRefresh.setRefreshing(false);
                    userProblems.clear();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        userProblems.add(ProblemThreadItem.fromSnapshot(doc));
                    }
                    ProblemSupportHelper.sortProblemsNewestFirst(userProblems);
                    applyFilter();
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.swipeRefresh.setRefreshing(false);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Could not load your support threads: " + exception.getMessage());
                });
    }

    private void applyFilter() {
        List<ProblemThreadItem> filtered = ProblemSupportHelper.filterProblems(
                userProblems,
                selectedStatusFilter,
                null,
                null,
                null);
        problemAdapter.setProblems(filtered);
        binding.tvEmptyProblems.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void showSubmitFeedbackDialog() {
        TextInputLayout inputLayout = new TextInputLayout(
                this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        inputLayout.setHint("Share a suggestion or feedback (required)");
        TextInputEditText etFeedback = new TextInputEditText(inputLayout.getContext());
        etFeedback.setMinLines(3);
        inputLayout.addView(etFeedback);

        FrameLayout container = new FrameLayout(this);
        int paddingPx = Math.round(20 * getResources().getDisplayMetrics().density);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(inputLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Send Feedback / Suggestion")
                .setMessage("Your feedback goes straight to the Student Career Hub admin team.")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Submit", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String feedbackText = etFeedback.getText() != null
                    ? etFeedback.getText().toString().trim()
                    : "";
            if (feedbackText.isEmpty()) {
                inputLayout.setError("Please enter your feedback or suggestion.");
                return;
            }
            dialog.dismiss();
            submitFeedbackEntry(feedbackText);
        }));
        dialog.show();
    }

    private void submitFeedbackEntry(@NonNull String feedbackText) {
        DocumentReference problemRef = firestoreHelper.problemsCol().document();
        String newProblemId = problemRef.getId();
        Date now = new Date();
        String previewText = ProblemSupportHelper.buildPreview(feedbackText, null);

        Map<String, Object> feedbackFields = new HashMap<>();
        feedbackFields.put("problemId", newProblemId);
        feedbackFields.put("reporterId", currentUserId);
        feedbackFields.put("reporterRole", currentUserRole);
        if (!TextUtils.isEmpty(currentUserName)) {
            feedbackFields.put("reporterName", currentUserName);
        }
        if (!TextUtils.isEmpty(currentUserEmail)) {
            feedbackFields.put("reporterEmail", currentUserEmail);
        }
        feedbackFields.put("category", ProblemSupportHelper.CATEGORY_FEEDBACK_SUGGESTIONS);
        feedbackFields.put("status", AppConstants.TICKET_STATUS_OPEN);
        feedbackFields.put("latestMessagePreview", previewText);
        feedbackFields.put("createdAt", now);
        feedbackFields.put("updatedAt", now);

        binding.swipeRefresh.setRefreshing(true);

        // Two-step creation so /problems/{id}/messages passes Firestore rules' get() check.
        problemRef.set(feedbackFields)
                .addOnSuccessListener(unused -> {
                    WriteBatch followUpBatch = firestoreHelper.getDb().batch();

                    Map<String, Object> messageFields = new HashMap<>();
                    messageFields.put("senderId", currentUserId);
                    messageFields.put("senderRole", currentUserRole);
                    messageFields.put("senderName", !TextUtils.isEmpty(currentUserName)
                            ? currentUserName
                            : currentUserRole);
                    messageFields.put("text", feedbackText);
                    messageFields.put("createdAt", now);
                    followUpBatch.set(
                            firestoreHelper.problemMessagesCol(newProblemId).document(),
                            messageFields);

                    AuditLogger.addToBatch(
                            followUpBatch,
                            currentUserId,
                            currentUserRole,
                            ProblemSupportHelper.AUDIT_FEEDBACK_SUBMITTED,
                            "PROBLEM",
                            newProblemId,
                            "Submitted feedback from Help & Support");

                    followUpBatch.commit()
                            .addOnSuccessListener(batchUnused -> {
                                if (isFinishing() || isDestroyed()) return;
                                String senderLabel = !TextUtils.isEmpty(currentUserName)
                                        ? currentUserName
                                        : currentUserRole;
                                ProblemSupportHelper.notifyAdminsOfProblemEvent(
                                        newProblemId,
                                        ProblemSupportHelper.CATEGORY_FEEDBACK_SUGGESTIONS,
                                        "New User Feedback",
                                        senderLabel + ": " + previewText,
                                        null);
                                SnackbarHelper.show(binding.getRoot(), "Thank you! Feedback submitted.");
                                loadUserProblems();
                            })
                            .addOnFailureListener(exception -> {
                                if (isFinishing() || isDestroyed()) return;
                                binding.swipeRefresh.setRefreshing(false);
                                SnackbarHelper.showLong(binding.getRoot(),
                                        "Failed to save feedback message: " + exception.getMessage());
                            });
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.swipeRefresh.setRefreshing(false);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Could not submit feedback: " + exception.getMessage());
                });
    }

    private void populateFaqs() {
        binding.layoutFaqContainer.removeAllViews();
        addFaqCard(
                "How does account verification & document privacy work?",
                "Students upload a school ID and employers upload business verification permits in Verification. Those verification documents are stored privately so only you and administrators can view them.");
        addFaqCard(
                "What do application statuses and offers mean?",
                "Applications progress from Pending and Under review to Shortlisted, Interview, Offer received, Offer accepted, Hired, and Working. Written offers include pay, schedule, and an expiry date—accept or decline before it expires.");
        addFaqCard(
                "Why was my offer blocked by a schedule conflict?",
                "You cannot hold overlapping committed jobs or accept an offer that conflicts with another active job or minor (under-18) RA 9231 work limits. Tap Report a problem to open a Schedule conflict thread for admin review.");
        addFaqCard(
                "When should I use Report Misconduct vs. Report a Problem?",
                "Use Report Misconduct on a job, profile, or chat for fake jobs, unpaid wages, or harassment. Use Report a Problem (on an application or here in Help) for stuck statuses, interview issues, upload errors, schedule conflicts, or account appeals.");
        addFaqCard(
                "How do suspension appeals and data requests work?",
                "Suspended accounts can tap Appeal Suspension to exchange messages and evidence with an administrator. For account data export or deletion requests, visit My Data or submit a Data request problem thread.");
    }

    private void addFaqCard(@NonNull String question, @NonNull String answer) {
        float density = getResources().getDisplayMetrics().density;
        int marginBottom = Math.round(8 * density);
        int paddingPx = Math.round(14 * density);
        int topGap = Math.round(6 * density);

        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = marginBottom;
        card.setLayoutParams(cardParams);
        card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.surface));
        card.setRadius(12 * density);
        card.setCardElevation(0f);
        card.setStrokeColor(ContextCompat.getColor(this, R.color.border));
        card.setStrokeWidth(Math.max(1, Math.round(density)));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(paddingPx, paddingPx, paddingPx, paddingPx);

        TextView tvQuestion = new TextView(this);
        tvQuestion.setText("+ " + question);
        tvQuestion.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvQuestion.setTextSize(14f);
        tvQuestion.setTypeface(null, Typeface.BOLD);

        TextView tvAnswer = new TextView(this);
        tvAnswer.setText(answer);
        tvAnswer.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvAnswer.setTextSize(13f);
        tvAnswer.setPadding(0, topGap, 0, 0);
        tvAnswer.setVisibility(View.GONE);

        content.addView(tvQuestion);
        content.addView(tvAnswer);
        card.addView(content);

        card.setOnClickListener(v -> {
            boolean willExpand = tvAnswer.getVisibility() != View.VISIBLE;
            tvAnswer.setVisibility(willExpand ? View.VISIBLE : View.GONE);
            tvQuestion.setText((willExpand ? "− " : "+ ") + question);
        });

        binding.layoutFaqContainer.addView(card);
    }
}
