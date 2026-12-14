package com.example.studentcareerhub.ui.admin;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Problem;
import com.example.studentcareerhub.data.model.ProblemMessage;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentAdminFeedbackBinding;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.NotificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Admin Feedback & Suggestions inbox backed by {@code /problems} (filtering for feedback /
 * suggestion / general "Other" submissions without requiring extra Firestore rules).
 */
public class AdminFeedbackFragment extends Fragment {

    public static final String CATEGORY_FEEDBACK_SUGGESTIONS = "Feedback & Suggestions";

    private FragmentAdminFeedbackBinding binding;
    private AdminFeedbackAdapter adapter;
    private final List<Problem> allFeedbackItems = new ArrayList<>();
    private final Map<String, String> userNamesByUid = new HashMap<>();
    @Nullable private String selectedStatus = AppConstants.TICKET_STATUS_OPEN;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminFeedbackBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        adapter = new AdminFeedbackAdapter(this::openFeedbackThreadDialog);
        binding.rvFeedback.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvFeedback.setAdapter(adapter);

        binding.swipeRefresh.setOnRefreshListener(this::loadFeedback);
        binding.btnAddFeedbackNote.setOnClickListener(v -> showAddFeedbackNoteDialog());

        binding.chipGroupStatus.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipOpen) selectedStatus = AppConstants.TICKET_STATUS_OPEN;
            else if (id == R.id.chipInReview) selectedStatus = AppConstants.TICKET_STATUS_IN_REVIEW;
            else if (id == R.id.chipResolved) selectedStatus = AppConstants.TICKET_STATUS_RESOLVED;
            else selectedStatus = null;
            applyFilter();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        loadFeedback();
    }

    private void loadFeedback() {
        if (!isAdded() || binding == null) return;
        binding.swipeRefresh.setRefreshing(true);
        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        Task<QuerySnapshot> usersTask = firestoreHelper.usersCol().get();
        Task<QuerySnapshot> problemsTask = firestoreHelper.problemsCol().get();

        Tasks.whenAllComplete(usersTask, problemsTask)
                .addOnSuccessListener(tasks -> {
                    if (!isAdded() || binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);

                    userNamesByUid.clear();
                    if (usersTask.isSuccessful() && usersTask.getResult() != null) {
                        for (DocumentSnapshot doc : usersTask.getResult().getDocuments()) {
                            User user = FirestoreHelper.safeToObject(doc, User.class);
                            if (user != null && !TextUtils.isEmpty(user.name)) {
                                userNamesByUid.put(doc.getId(), user.name.trim());
                            }
                        }
                    }

                    allFeedbackItems.clear();
                    if (problemsTask.isSuccessful() && problemsTask.getResult() != null) {
                        for (DocumentSnapshot doc : problemsTask.getResult().getDocuments()) {
                            Problem problem = FirestoreHelper.safeProblemFromSnapshot(doc);
                            if (problem == null) continue;
                            if (TextUtils.isEmpty(problem.problemId)) {
                                problem.problemId = doc.getId();
                            }
                            if (isFeedbackEntry(problem)) {
                                allFeedbackItems.add(problem);
                            }
                        }
                    }
                    Collections.sort(allFeedbackItems, (a, b) -> {
                        if (a.createdAt == null && b.createdAt == null) return 0;
                        if (a.createdAt == null) return 1;
                        if (b.createdAt == null) return -1;
                        return b.createdAt.compareTo(a.createdAt);
                    });
                    applyFilter();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);
                    SnackbarHelper.show(binding.getRoot(), "Failed to load feedback inbox.");
                });
    }

    private static boolean isFeedbackEntry(@NonNull Problem problem) {
        if (TextUtils.isEmpty(problem.category)) return false;
        String cat = problem.category.trim().toLowerCase(Locale.US);
        return cat.contains("feedback")
                || cat.contains("suggestion")
                || ("other".equals(cat) && TextUtils.isEmpty(problem.applicationId)
                && TextUtils.isEmpty(problem.jobId));
    }

    private void applyFilter() {
        if (binding == null) return;
        List<Problem> filtered = new ArrayList<>();
        for (Problem item : allFeedbackItems) {
            String status = !TextUtils.isEmpty(item.status)
                    ? item.status : AppConstants.TICKET_STATUS_OPEN;
            if (selectedStatus != null && !selectedStatus.equals(status)) continue;
            filtered.add(item);
        }
        adapter.setItems(filtered, userNamesByUid);
        binding.tvEmptyState.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void openFeedbackThreadDialog(@NonNull Problem feedback) {
        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        firestoreHelper.problemMessagesCol(feedback.problemId)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get()
                .addOnSuccessListener(snapshots -> {
                    if (!isAdded() || binding == null) return;
                    LinearLayout container = new LinearLayout(requireContext());
                    container.setOrientation(LinearLayout.VERTICAL);
                    int pad = Math.round(20 * getResources().getDisplayMetrics().density);
                    container.setPadding(pad, pad / 2, pad, 0);

                    StringBuilder thread = new StringBuilder();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        ProblemMessage msg = FirestoreHelper.safeToObject(doc, ProblemMessage.class);
                        if (msg == null) continue;
                        if (thread.length() > 0) thread.append("\n\n");
                        String sender = !TextUtils.isEmpty(msg.senderName)
                                ? msg.senderName : (!TextUtils.isEmpty(msg.senderRole) ? msg.senderRole : "USER");
                        thread.append(sender);
                        if (msg.createdAt != null) {
                            thread.append(" (").append(DateUtil.getRelativeTime(msg.createdAt)).append(")");
                        }
                        thread.append(":\n").append(msg.text != null ? msg.text : "");
                    }
                    if (thread.length() == 0) {
                        thread.append("No messages in this feedback item.");
                    }

                    TextView tvMessages = new TextView(requireContext());
                    tvMessages.setText(thread.toString());
                    tvMessages.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary));
                    tvMessages.setTextSize(13f);
                    container.addView(tvMessages);

                    TextInputLayout replyLayout = new TextInputLayout(
                            requireContext(), null, com.google.android.material.R.attr.textInputOutlinedStyle);
                    replyLayout.setHint("Admin reply / acknowledgement (optional)");
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.topMargin = Math.round(12 * getResources().getDisplayMetrics().density);
                    replyLayout.setLayoutParams(lp);
                    TextInputEditText etReply = new TextInputEditText(replyLayout.getContext());
                    etReply.setMinLines(2);
                    replyLayout.addView(etReply);
                    container.addView(replyLayout);

                    boolean resolved = AppConstants.TICKET_STATUS_RESOLVED.equals(feedback.status);
                    AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                            .setTitle(!TextUtils.isEmpty(feedback.category) ? feedback.category : "Feedback")
                            .setView(container)
                            .setNegativeButton("Close", null)
                            .setNeutralButton("Send Reply", (d, w) -> {
                                String text = etReply.getText() != null
                                        ? etReply.getText().toString().trim() : "";
                                if (!text.isEmpty()) {
                                    updateFeedback(feedback, text, AppConstants.TICKET_STATUS_IN_REVIEW);
                                }
                            })
                            .setPositiveButton(resolved ? "Reopen" : "Mark Resolved", (d, w) -> {
                                String text = etReply.getText() != null
                                        ? etReply.getText().toString().trim() : "";
                                String nextStatus = resolved
                                        ? AppConstants.TICKET_STATUS_OPEN
                                        : AppConstants.TICKET_STATUS_RESOLVED;
                                updateFeedback(feedback, text, nextStatus);
                            })
                            .create();
                    dialog.show();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    SnackbarHelper.show(binding.getRoot(), "Failed to load feedback thread.");
                });
    }

    private void updateFeedback(
            @NonNull Problem feedback,
            @NonNull String replyText,
            @NonNull String nextStatus) {
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;

        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        Date now = new Date();
        WriteBatch batch = firestoreHelper.getDb().batch();

        Map<String, Object> updates = new HashMap<>();
        updates.put("status", nextStatus);
        updates.put("updatedAt", now);
        batch.update(firestoreHelper.problemDoc(feedback.problemId), updates);

        if (!replyText.isEmpty()) {
            ProblemMessage msg = new ProblemMessage();
            msg.senderId = adminUid;
            msg.senderRole = AppConstants.ROLE_ADMIN;
            msg.senderName = "Administrator";
            msg.text = replyText;
            msg.createdAt = now;
            batch.set(firestoreHelper.problemMessagesCol(feedback.problemId).document(), msg);

            if (!TextUtils.isEmpty(feedback.reporterId) && !adminUid.equals(feedback.reporterId)) {
                Map<String, Object> notifData = new HashMap<>();
                notifData.put("problemId", feedback.problemId);
                NotificationHelper.addToBatch(
                        batch,
                        feedback.reporterId,
                        NotificationHelper.TYPE_JOB_NOTICE,
                        "Feedback Update",
                        "Admin responded to your feedback: " + replyText,
                        notifData);
            }
        }

        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                "FEEDBACK_UPDATED",
                "PROBLEM",
                feedback.problemId,
                "Updated feedback status to " + nextStatus
                        + (!replyText.isEmpty() ? " with reply" : ""));

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (!isAdded() || binding == null) return;
                    SnackbarHelper.show(binding.getRoot(), "Feedback updated.");
                    loadFeedback();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    SnackbarHelper.showLong(binding.getRoot(), "Update failed: " + e.getMessage());
                });
    }

    private void showAddFeedbackNoteDialog() {
        TextInputLayout inputLayout = new TextInputLayout(
                requireContext(), null, com.google.android.material.R.attr.textInputOutlinedStyle);
        inputLayout.setHint("Feedback or suggestion note");
        TextInputEditText etNote = new TextInputEditText(inputLayout.getContext());
        etNote.setMinLines(3);
        inputLayout.addView(etNote);

        FrameLayout container = new FrameLayout(requireContext());
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(inputLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Add Feedback / Suggestion")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String note = etNote.getText() != null ? etNote.getText().toString().trim() : "";
            if (note.isEmpty()) {
                inputLayout.setError("Please enter feedback text.");
                return;
            }
            dialog.dismiss();
            createFeedbackEntry(note);
        }));
        dialog.show();
    }

    private void createFeedbackEntry(@NonNull String text) {
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;
        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        Date now = new Date();
        DocumentReference problemRef = firestoreHelper.problemsCol().document();

        Problem problem = new Problem();
        problem.problemId = problemRef.getId();
        problem.reporterId = adminUid;
        problem.reporterRole = AppConstants.ROLE_ADMIN;
        problem.category = CATEGORY_FEEDBACK_SUGGESTIONS;
        problem.status = AppConstants.TICKET_STATUS_OPEN;
        problem.createdAt = now;
        problem.updatedAt = now;

        ProblemMessage initialMsg = new ProblemMessage();
        initialMsg.senderId = adminUid;
        initialMsg.senderRole = AppConstants.ROLE_ADMIN;
        initialMsg.senderName = "Admin Note";
        initialMsg.text = text;
        initialMsg.createdAt = now;

        WriteBatch batch = firestoreHelper.getDb().batch();
        batch.set(problemRef, problem);
        batch.set(firestoreHelper.problemMessagesCol(problemRef.getId()).document(), initialMsg);
        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                "FEEDBACK_CREATED",
                "PROBLEM",
                problemRef.getId(),
                "Added feedback/suggestion entry");

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (!isAdded() || binding == null) return;
                    SnackbarHelper.show(binding.getRoot(), "Feedback saved.");
                    loadFeedback();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to save feedback: " + e.getMessage());
                });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
