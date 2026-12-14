package com.example.studentcareerhub.ui.support;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentAdminProblemInboxBinding;
import com.example.studentcareerhub.ui.admin.AdminAppealReviewActivity;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Admin Problem & Appeals Inbox (Track P) wired to {@code nav_admin_problems}.
 * Displays student and employer problem threads, suspension appeals, schedule conflicts, and
 * feedback with status/role/category/search filters, inline triage, and appeal decision links.
 */
public class AdminProblemInboxFragment extends Fragment {

    private static final String ALL_CATEGORIES_LABEL = "All Categories";

    private FragmentAdminProblemInboxBinding binding;
    private FirestoreHelper firestoreHelper;
    private ProblemListAdapter problemAdapter;

    private final List<ProblemThreadItem> allProblems = new ArrayList<>();
    private final Map<String, User> usersByUid = new HashMap<>();

    @Nullable private String selectedStatus = AppConstants.TICKET_STATUS_OPEN;
    @Nullable private String selectedRole = null;
    @Nullable private String selectedCategory = null;
    private String searchQuery = "";
    private String currentAdminName = "Administrator";

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminProblemInboxBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (!(getActivity() instanceof com.example.studentcareerhub.ui.admin.AdminMainActivity)) {
            binding.tvEmptyState.setVisibility(View.VISIBLE);
            binding.rvProblems.setVisibility(View.GONE);
            return;
        }
        firestoreHelper = FirestoreHelper.getInstance();

        problemAdapter = new ProblemListAdapter(true, new ProblemListAdapter.OnProblemInteractionListener() {
            @Override
            public void onProblemClicked(@NonNull ProblemThreadItem problem) {
                if (!isAdded()) return;
                if (!TextUtils.isEmpty(problem.problemId)) {
                    ProblemThreadActivity.openExisting(requireContext(), problem.problemId);
                }
            }

            @Override
            public void onQuickMarkInReview(@NonNull ProblemThreadItem problem) {
                if (!isAdded()) return;
                markProblemInReview(problem);
            }

            @Override
            public void onQuickResolve(@NonNull ProblemThreadItem problem) {
                if (!isAdded()) return;
                showQuickResolveDialog(problem);
            }

            @Override
            public void onOpenAppealDecision(@NonNull ProblemThreadItem problem) {
                if (!isAdded()) return;
                if (!TextUtils.isEmpty(problem.problemId)) {
                    AdminAppealReviewActivity.start(requireContext(), problem.problemId);
                }
            }
        });

        binding.rvProblems.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvProblems.setAdapter(problemAdapter);

        setupCategoryChips();
        setupFilterListeners();
        binding.swipeRefresh.setOnRefreshListener(this::loadInbox);
    }

    @Override
    public void onResume() {
        super.onResume();
        loadInbox();
    }

    private void setupCategoryChips() {
        binding.chipGroupCategory.removeAllViews();

        Chip allChip = createFilterChip(ALL_CATEGORIES_LABEL, true);
        binding.chipGroupCategory.addView(allChip);

        for (String category : ProblemSupportHelper.getAllInboxCategories()) {
            binding.chipGroupCategory.addView(createFilterChip(category, false));
        }

        binding.chipGroupCategory.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            Chip selectedChip = group.findViewById(checkedIds.get(0));
            if (selectedChip != null && selectedChip.getText() != null) {
                String label = selectedChip.getText().toString();
                selectedCategory = ALL_CATEGORIES_LABEL.equals(label) ? null : label;
            } else {
                selectedCategory = null;
            }
            applyFilters();
        });
    }

    @NonNull
    private Chip createFilterChip(@NonNull String label, boolean checked) {
        Chip chip = new Chip(requireContext());
        chip.setId(View.generateViewId());
        chip.setText(label);
        chip.setCheckable(true);
        chip.setChecked(checked);
        return chip;
    }

    private void setupFilterListeners() {
        binding.chipGroupStatus.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipStatusOpen) {
                selectedStatus = AppConstants.TICKET_STATUS_OPEN;
            } else if (id == R.id.chipStatusInReview) {
                selectedStatus = AppConstants.TICKET_STATUS_IN_REVIEW;
            } else if (id == R.id.chipStatusResolved) {
                selectedStatus = AppConstants.TICKET_STATUS_RESOLVED;
            } else {
                selectedStatus = null;
            }
            applyFilters();
        });

        binding.chipGroupRole.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipRoleStudent) {
                selectedRole = AppConstants.ROLE_STUDENT;
            } else if (id == R.id.chipRoleEmployer) {
                selectedRole = AppConstants.ROLE_EMPLOYER;
            } else {
                selectedRole = null;
            }
            applyFilters();
        });

        binding.etSearchProblems.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim() : "";
                applyFilters();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
    }

    private void loadInbox() {
        if (!isAdded() || binding == null) return;
        if (!(getActivity() instanceof com.example.studentcareerhub.ui.admin.AdminMainActivity)) {
            return;
        }
        binding.swipeRefresh.setRefreshing(true);
        Task<QuerySnapshot> usersTask = firestoreHelper.usersCol().get();
        Task<QuerySnapshot> problemsTask = firestoreHelper.problemsCol().get();

        Tasks.whenAllComplete(usersTask, problemsTask)
                .addOnSuccessListener(tasks -> {
                    if (!isAdded() || binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);

                    usersByUid.clear();
                    String adminUid = AuthHelper.getCurrentUid();
                    if (usersTask.isSuccessful() && usersTask.getResult() != null) {
                        for (DocumentSnapshot userDoc : usersTask.getResult().getDocuments()) {
                            User user = FirestoreHelper.safeToObject(userDoc, User.class);
                            if (user == null) continue;
                            user.uid = userDoc.getId();
                            usersByUid.put(user.uid, user);
                            if (adminUid != null && adminUid.equals(user.uid)
                                    && !TextUtils.isEmpty(user.name)) {
                                currentAdminName = user.name.trim();
                            }
                        }
                    }

                    User currentUser = adminUid != null ? usersByUid.get(adminUid) : null;
                    if (currentUser == null || !AppConstants.ROLE_ADMIN.equals(currentUser.role)) {
                        allProblems.clear();
                        applyFilters();
                        return;
                    }

                    allProblems.clear();
                    if (problemsTask.isSuccessful() && problemsTask.getResult() != null) {
                        for (DocumentSnapshot problemDoc : problemsTask.getResult().getDocuments()) {
                            ProblemThreadItem item = ProblemThreadItem.fromSnapshot(problemDoc);
                            User reporter = !TextUtils.isEmpty(item.reporterId)
                                    ? usersByUid.get(item.reporterId)
                                    : null;
                            if (reporter != null) {
                                if (TextUtils.isEmpty(item.reporterName) && !TextUtils.isEmpty(reporter.name)) {
                                    item.reporterName = reporter.name.trim();
                                }
                                if (TextUtils.isEmpty(item.reporterEmail) && !TextUtils.isEmpty(reporter.email)) {
                                    item.reporterEmail = reporter.email.trim();
                                }
                            }
                            allProblems.add(item);
                        }
                    }

                    ProblemSupportHelper.sortProblemsNewestFirst(allProblems);
                    updateSummaryHeader();
                    applyFilters();
                })
                .addOnFailureListener(exception -> {
                    if (!isAdded() || binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Failed to load problem inbox: " + exception.getMessage());
                });
    }

    private void updateSummaryHeader() {
        if (binding == null) return;
        int openCount = 0;
        int inReviewCount = 0;
        int activeAppealsCount = 0;

        for (ProblemThreadItem item : allProblems) {
            String status = !TextUtils.isEmpty(item.status)
                    ? item.status
                    : AppConstants.TICKET_STATUS_OPEN;
            if (AppConstants.TICKET_STATUS_OPEN.equals(status)) {
                openCount++;
            } else if (AppConstants.TICKET_STATUS_IN_REVIEW.equals(status)) {
                inReviewCount++;
            }
            if (ProblemSupportHelper.isSuspensionAppeal(item.category)
                    && !AppConstants.TICKET_STATUS_RESOLVED.equals(status)) {
                activeAppealsCount++;
            }
        }
        binding.tvInboxSummary.setText(
                "Open: " + openCount + " · In review: " + inReviewCount + " · Active appeals: " + activeAppealsCount);
    }

    private void applyFilters() {
        if (binding == null) return;
        List<ProblemThreadItem> filtered = ProblemSupportHelper.filterProblems(
                allProblems,
                selectedStatus,
                selectedRole,
                selectedCategory,
                searchQuery);
        problemAdapter.setProblems(filtered);
        binding.tvEmptyState.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void markProblemInReview(@NonNull ProblemThreadItem problem) {
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid) || TextUtils.isEmpty(problem.problemId)) return;

        Date now = new Date();
        WriteBatch batch = firestoreHelper.getDb().batch();

        Map<String, Object> updates = new HashMap<>();
        updates.put("status", AppConstants.TICKET_STATUS_IN_REVIEW);
        updates.put("assignedAdminId", adminUid);
        updates.put("assignedAdminName", currentAdminName);
        updates.put("updatedAt", now);
        batch.update(firestoreHelper.problemDoc(problem.problemId), updates);

        ProblemSupportHelper.addReporterNotificationToBatch(
                batch,
                problem.reporterId,
                problem.problemId,
                problem.category,
                "Support Thread In Review",
                currentAdminName + " is reviewing your " + problem.category + " thread.");

        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                ProblemSupportHelper.AUDIT_PROBLEM_IN_REVIEW,
                "PROBLEM",
                problem.problemId,
                "Assigned and marked In Review from Admin Problem Inbox");

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (!isAdded() || binding == null) return;
                    SnackbarHelper.show(binding.getRoot(), "Marked In review.");
                    loadInbox();
                })
                .addOnFailureListener(exception -> {
                    if (!isAdded() || binding == null) return;
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Failed to update status: " + exception.getMessage());
                });
    }

    private void showQuickResolveDialog(@NonNull ProblemThreadItem problem) {
        TextInputLayout inputLayout = new TextInputLayout(
                requireContext(), null, com.google.android.material.R.attr.textInputOutlinedStyle);
        inputLayout.setHint("Resolution note (required)");
        TextInputEditText etResolutionNote = new TextInputEditText(inputLayout.getContext());
        etResolutionNote.setMinLines(3);
        inputLayout.addView(etResolutionNote);

        FrameLayout container = new FrameLayout(requireContext());
        int paddingPx = Math.round(20 * getResources().getDisplayMetrics().density);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(inputLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Resolve Support Thread")
                .setMessage("Resolution note will be added to the thread and sent to the reporter.")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Resolve", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String resolutionNote = etResolutionNote.getText() != null
                    ? etResolutionNote.getText().toString().trim()
                    : "";
            if (!ProblemSupportHelper.validateResolutionNote(resolutionNote)) {
                inputLayout.setError("Enter at least 3 characters.");
                return;
            }
            dialog.dismiss();
            resolveProblemWithNote(problem, resolutionNote);
        }));
        dialog.show();
    }

    private void resolveProblemWithNote(
            @NonNull ProblemThreadItem problem,
            @NonNull String resolutionNote) {
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid) || TextUtils.isEmpty(problem.problemId)) return;

        Date now = new Date();
        String closingText = "Resolved by admin: " + resolutionNote;
        WriteBatch batch = firestoreHelper.getDb().batch();

        Map<String, Object> closingMessage = new HashMap<>();
        closingMessage.put("senderId", adminUid);
        closingMessage.put("senderRole", AppConstants.ROLE_ADMIN);
        closingMessage.put("senderName", currentAdminName);
        closingMessage.put("text", closingText);
        closingMessage.put("createdAt", now);
        batch.set(firestoreHelper.problemMessagesCol(problem.problemId).document(), closingMessage);

        Map<String, Object> updates = new HashMap<>();
        updates.put("status", AppConstants.TICKET_STATUS_RESOLVED);
        updates.put("resolutionNote", resolutionNote);
        updates.put("assignedAdminId", adminUid);
        updates.put("assignedAdminName", currentAdminName);
        updates.put("latestMessagePreview", ProblemSupportHelper.buildPreview(closingText, null));
        updates.put("updatedAt", now);
        batch.update(firestoreHelper.problemDoc(problem.problemId), updates);

        ProblemSupportHelper.addReporterNotificationToBatch(
                batch,
                problem.reporterId,
                problem.problemId,
                problem.category,
                "Support Thread Resolved",
                "Your " + problem.category + " thread was resolved: " + resolutionNote);

        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                ProblemSupportHelper.AUDIT_PROBLEM_RESOLVED,
                "PROBLEM",
                problem.problemId,
                "Resolved thread: " + resolutionNote);

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (!isAdded() || binding == null) return;
                    SnackbarHelper.show(binding.getRoot(), "Support thread resolved.");
                    loadInbox();
                })
                .addOnFailureListener(exception -> {
                    if (!isAdded() || binding == null) return;
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Could not resolve thread: " + exception.getMessage());
                });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
