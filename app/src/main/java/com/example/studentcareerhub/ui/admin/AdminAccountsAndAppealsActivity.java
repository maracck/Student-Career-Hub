package com.example.studentcareerhub.ui.admin;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Problem;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityAdminAccountsAppealsBinding;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Admin management screen for suspending/restoring user accounts and reviewing suspension appeals.
 */
public class AdminAccountsAndAppealsActivity extends AppCompatActivity {

    public static final String EXTRA_START_ON_APPEALS = "extra_start_on_appeals";

    private ActivityAdminAccountsAppealsBinding binding;
    private AdminUserAdapter userAdapter;
    private AdminAppealAdapter appealAdapter;

    private final List<User> allUsers = new ArrayList<>();
    private final Map<String, User> usersByUid = new HashMap<>();
    private final List<Problem> allAppeals = new ArrayList<>();

    private boolean showAppeals = false;
    private int subFilterIndex = 0; // 0..3
    private String searchQuery = "";

    public static void start(@NonNull Context context, boolean startOnAppealsTab) {
        Intent intent = new Intent(context, AdminAccountsAndAppealsActivity.class);
        intent.putExtra(EXTRA_START_ON_APPEALS, startOnAppealsTab);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminAccountsAppealsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), "Accounts & Appeals");

        userAdapter = new AdminUserAdapter(this::onUserClicked);
        appealAdapter = new AdminAppealAdapter(appeal ->
                AdminAppealReviewActivity.start(this, appeal.problemId));

        binding.rvItems.setLayoutManager(new LinearLayoutManager(this));

        showAppeals = getIntent().getBooleanExtra(EXTRA_START_ON_APPEALS, false);
        if (showAppeals) {
            binding.chipSectionAppeals.setChecked(true);
        } else {
            binding.chipSectionAccounts.setChecked(true);
        }
        configureSubFilterChips();

        binding.chipGroupSection.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            showAppeals = (checkedIds.get(0) == R.id.chipSectionAppeals);
            subFilterIndex = 0;
            binding.chipFilter1.setChecked(true);
            configureSubFilterChips();
            applyFilters();
        });

        binding.chipGroupSubFilter.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipFilter1) subFilterIndex = 0;
            else if (id == R.id.chipFilter2) subFilterIndex = 1;
            else if (id == R.id.chipFilter3) subFilterIndex = 2;
            else subFilterIndex = 3;
            applyFilters();
        });

        binding.etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim().toLowerCase(Locale.ROOT) : "";
                applyFilters();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        binding.swipeRefresh.setOnRefreshListener(this::loadData);
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadData();
    }

    private void configureSubFilterChips() {
        if (showAppeals) {
            binding.rvItems.setAdapter(appealAdapter);
            binding.chipFilter1.setText("Open");
            binding.chipFilter2.setText("In Review");
            binding.chipFilter3.setText("Resolved");
            binding.chipFilter4.setText("All");
        } else {
            binding.rvItems.setAdapter(userAdapter);
            binding.chipFilter1.setText("All");
            binding.chipFilter2.setText("Students");
            binding.chipFilter3.setText("Employers");
            binding.chipFilter4.setText("Suspended");
        }
    }

    private void loadData() {
        binding.swipeRefresh.setRefreshing(true);
        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        Task<QuerySnapshot> usersTask = firestoreHelper.usersCol().get();
        Task<QuerySnapshot> appealsTask = firestoreHelper.problemsCol()
                .whereEqualTo("category", AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION)
                .get();

        Tasks.whenAllComplete(usersTask, appealsTask)
                .addOnSuccessListener(tasks -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.swipeRefresh.setRefreshing(false);

                    allUsers.clear();
                    usersByUid.clear();
                    if (usersTask.isSuccessful() && usersTask.getResult() != null) {
                        for (DocumentSnapshot doc : usersTask.getResult().getDocuments()) {
                            User user = FirestoreHelper.safeToObject(doc, User.class);
                            if (user == null) continue;
                            user.uid = doc.getId();
                            usersByUid.put(user.uid, user);
                            if (!AppConstants.ROLE_ADMIN.equals(user.role)) {
                                allUsers.add(user);
                            }
                        }
                    }
                    Collections.sort(allUsers, (a, b) -> {
                        boolean sa = AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(a.accountState);
                        boolean sb = AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(b.accountState);
                        if (sa != sb) return sa ? -1 : 1;
                        String na = a.name != null ? a.name : "";
                        String nb = b.name != null ? b.name : "";
                        return na.compareToIgnoreCase(nb);
                    });

                    allAppeals.clear();
                    if (appealsTask.isSuccessful() && appealsTask.getResult() != null) {
                        for (DocumentSnapshot doc : appealsTask.getResult().getDocuments()) {
                            Problem appeal = FirestoreHelper.safeProblemFromSnapshot(doc);
                            if (appeal == null) continue;
                            if (TextUtils.isEmpty(appeal.problemId)) {
                                appeal.problemId = doc.getId();
                            }
                            allAppeals.add(appeal);
                        }
                    }
                    Collections.sort(allAppeals, (a, b) -> {
                        if (a.createdAt == null && b.createdAt == null) return 0;
                        if (a.createdAt == null) return 1;
                        if (b.createdAt == null) return -1;
                        return b.createdAt.compareTo(a.createdAt);
                    });

                    applyFilters();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.swipeRefresh.setRefreshing(false);
                    SnackbarHelper.show(binding.getRoot(), "Failed to load accounts and appeals.");
                });
    }

    private void applyFilters() {
        if (showAppeals) {
            List<Problem> filtered = new ArrayList<>();
            for (Problem appeal : allAppeals) {
                String status = !TextUtils.isEmpty(appeal.status)
                        ? appeal.status : AppConstants.TICKET_STATUS_OPEN;
                if (subFilterIndex == 0 && !AppConstants.TICKET_STATUS_OPEN.equals(status)) continue;
                if (subFilterIndex == 1 && !AppConstants.TICKET_STATUS_IN_REVIEW.equals(status)) continue;
                if (subFilterIndex == 2 && !AppConstants.TICKET_STATUS_RESOLVED.equals(status)) continue;

                if (!searchQuery.isEmpty()) {
                    User u = usersByUid.get(appeal.reporterId);
                    String name = u != null && u.name != null ? u.name : "";
                    String email = u != null && u.email != null ? u.email : "";
                    String haystack = (name + " " + email + " " + appeal.reporterId)
                            .toLowerCase(Locale.ROOT);
                    if (!haystack.contains(searchQuery)) continue;
                }
                filtered.add(appeal);
            }
            appealAdapter.setItems(filtered, usersByUid);
            binding.tvEmptyState.setText("No suspension appeals match this filter.");
            binding.tvEmptyState.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        } else {
            List<User> filtered = new ArrayList<>();
            for (User user : allUsers) {
                boolean suspended = AppConstants.ACCOUNT_STATE_SUSPENDED
                        .equalsIgnoreCase(user.accountState);
                if (subFilterIndex == 1 && !AppConstants.ROLE_STUDENT.equals(user.role)) continue;
                if (subFilterIndex == 2 && !AppConstants.ROLE_EMPLOYER.equals(user.role)) continue;
                if (subFilterIndex == 3 && !suspended) continue;

                if (!searchQuery.isEmpty()) {
                    String haystack = ((user.name != null ? user.name : "") + " "
                            + (user.email != null ? user.email : "") + " "
                            + user.uid).toLowerCase(Locale.ROOT);
                    if (!haystack.contains(searchQuery)) continue;
                }
                filtered.add(user);
            }
            userAdapter.setItems(filtered);
            binding.tvEmptyState.setText("No accounts match this filter.");
            binding.tvEmptyState.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private void onUserClicked(@NonNull User user) {
        boolean suspended = AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(user.accountState);
        String roleLabel = !TextUtils.isEmpty(user.role) ? user.role : "USER";
        String title = (!TextUtils.isEmpty(user.name) ? user.name : user.uid)
                + " (" + roleLabel + ")";
        StringBuilder details = new StringBuilder();
        details.append("Email: ").append(!TextUtils.isEmpty(user.email) ? user.email : "—").append("\n");
        details.append("Account State: ").append(suspended ? "SUSPENDED" : "ACTIVE");
        if (suspended && !TextUtils.isEmpty(user.suspendedReason)) {
            details.append("\nReason: ").append(user.suspendedReason);
        }
        if (suspended && !TextUtils.isEmpty(user.suspendedReportId)) {
            details.append("\nLinked Report: #").append(user.suspendedReportId);
        }

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setMessage(details.toString())
                .setNegativeButton("Close", null);

        if (suspended) {
            builder.setPositiveButton("Restore Account", (d, w) ->
                    AdminAccountActionHelper.showRestoreDialog(this, user, this::loadData));
        } else {
            builder.setPositiveButton("Suspend Account", (d, w) ->
                    AdminAccountActionHelper.showSuspendDialog(this, user, null, this::loadData));
        }

        if (AppConstants.ROLE_EMPLOYER.equals(user.role)) {
            builder.setNeutralButton("Verification Profile", (d, w) -> {
                Intent intent = new Intent(this, AdminVerificationDetailActivity.class);
                intent.putExtra(AdminVerificationDetailActivity.EXTRA_EMPLOYER_ID, user.uid);
                startActivity(intent);
            });
        } else if (AppConstants.ROLE_STUDENT.equals(user.role)) {
            builder.setNeutralButton("Student ID Profile", (d, w) ->
                    AdminStudentVerificationDetailActivity.start(this, user.uid));
        }

        builder.show();
    }
}
