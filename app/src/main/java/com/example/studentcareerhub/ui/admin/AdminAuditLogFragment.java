package com.example.studentcareerhub.ui.admin;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.AuditLogEntry;
import com.example.studentcareerhub.data.model.StatusHistoryEntry;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentAdminAuditLogBinding;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Admin Audit Log combining {@code /auditLogs} and {@code collectionGroup("statusHistory")}
 * using paged reads (25 per source per page) to protect Spark read quotas, with actor, action,
 * and date filtering.
 */
public class AdminAuditLogFragment extends Fragment {

    private static final int PAGE_SIZE = 25;

    private FragmentAdminAuditLogBinding binding;
    private AdminAuditLogAdapter adapter;

    private final List<AuditLogEntry> loadedAuditLogs = new ArrayList<>();
    private final List<StatusHistoryEntry> loadedStatusHistory = new ArrayList<>();
    private final Map<String, String> userNamesByUid = new HashMap<>();

    @Nullable private DocumentSnapshot lastAuditDoc;
    @Nullable private DocumentSnapshot lastHistoryDoc;
    private boolean hasMoreAuditLogs = true;
    private boolean hasMoreStatusHistory = true;
    private boolean isLoadingPage = false;

    private String actorRoleFilter = "ALL";
    private String actorQuery = "";
    private String actionCategoryFilter = AdminAuditLogHelper.CAT_ALL;
    private String actionQuery = "";
    @Nullable private Date filterStartDate;
    @Nullable private Date filterEndDate;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminAuditLogBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        adapter = new AdminAuditLogAdapter();
        binding.rvAuditLogs.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvAuditLogs.setAdapter(adapter);

        binding.swipeRefresh.setOnRefreshListener(this::resetAndLoadFirstPage);
        binding.btnLoadMore.setOnClickListener(v -> loadNextPage());

        setupFilterListeners();
        loadUserNamesOnce();
        resetAndLoadFirstPage();
    }

    private void setupFilterListeners() {
        binding.etSearchActor.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                actorQuery = s != null ? s.toString().trim() : "";
                applyFilters();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        binding.etSearchAction.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                actionQuery = s != null ? s.toString().trim() : "";
                applyFilters();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        binding.chipGroupActorRole.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipActorAdmin) actorRoleFilter = AppConstants.ROLE_ADMIN;
            else if (id == R.id.chipActorEmployer) actorRoleFilter = AppConstants.ROLE_EMPLOYER;
            else if (id == R.id.chipActorStudent) actorRoleFilter = AppConstants.ROLE_STUDENT;
            else if (id == R.id.chipActorSystem) actorRoleFilter = AppConstants.ACTOR_SYSTEM;
            else actorRoleFilter = "ALL";
            applyFilters();
        });

        binding.chipGroupCategory.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipCatStatus) actionCategoryFilter = AdminAuditLogHelper.CAT_STATUS_CHANGES;
            else if (id == R.id.chipCatVerifications) actionCategoryFilter = AdminAuditLogHelper.CAT_VERIFICATIONS;
            else if (id == R.id.chipCatJobs) actionCategoryFilter = AdminAuditLogHelper.CAT_JOBS;
            else if (id == R.id.chipCatReports) actionCategoryFilter = AdminAuditLogHelper.CAT_REPORTS;
            else if (id == R.id.chipCatAccounts) actionCategoryFilter = AdminAuditLogHelper.CAT_ACCOUNTS_APPEALS;
            else if (id == R.id.chipCatAuth) actionCategoryFilter = AdminAuditLogHelper.CAT_AUTH_DATA;
            else actionCategoryFilter = AdminAuditLogHelper.CAT_ALL;
            applyFilters();
        });

        binding.chipGroupDate.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            Date now = new Date();
            if (id == R.id.chipDateToday) {
                filterStartDate = now;
                filterEndDate = now;
                binding.chipDateCustom.setText("Custom Range");
                applyFilters();
            } else if (id == R.id.chipDate7d) {
                filterStartDate = daysAgo(6);
                filterEndDate = now;
                binding.chipDateCustom.setText("Custom Range");
                applyFilters();
            } else if (id == R.id.chipDate30d) {
                filterStartDate = daysAgo(29);
                filterEndDate = now;
                binding.chipDateCustom.setText("Custom Range");
                applyFilters();
            } else if (id == R.id.chipDateCustom) {
                pickCustomDateRange();
            } else {
                filterStartDate = null;
                filterEndDate = null;
                binding.chipDateCustom.setText("Custom Range");
                applyFilters();
            }
        });
    }

    private void pickCustomDateRange() {
        if (!isAdded()) return;
        Calendar cal = Calendar.getInstance();
        DatePickerDialog startPicker = new DatePickerDialog(
                requireContext(),
                (view, year, month, dayOfMonth) -> {
                    if (!isAdded()) return;
                    Calendar startCal = Calendar.getInstance();
                    startCal.set(year, month, dayOfMonth, 0, 0, 0);
                    Date chosenStart = startCal.getTime();

                    DatePickerDialog endPicker = new DatePickerDialog(
                            requireContext(),
                            (endView, endYear, endMonth, endDay) -> {
                                Calendar endCal = Calendar.getInstance();
                                endCal.set(endYear, endMonth, endDay, 23, 59, 59);
                                filterStartDate = chosenStart;
                                filterEndDate = endCal.getTime();
                                if (binding != null) {
                                    binding.chipDateCustom.setText(
                                            DateUtil.formatDate(filterStartDate)
                                                    + " – " + DateUtil.formatDate(filterEndDate));
                                }
                                applyFilters();
                            },
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH),
                            cal.get(Calendar.DAY_OF_MONTH));
                    endPicker.setTitle("Select End Date");
                    endPicker.show();
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH));
        startPicker.setTitle("Select Start Date");
        startPicker.show();
    }

    private void loadUserNamesOnce() {
        FirestoreHelper.getInstance().usersCol().get()
                .addOnSuccessListener(snapshots -> {
                    if (!isAdded() || binding == null) return;
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        User user = FirestoreHelper.safeToObject(doc, User.class);
                        if (user != null && user.name != null && !user.name.trim().isEmpty()) {
                            userNamesByUid.put(doc.getId(), user.name.trim());
                        }
                    }
                    applyFilters();
                });
    }

    private void resetAndLoadFirstPage() {
        loadedAuditLogs.clear();
        loadedStatusHistory.clear();
        lastAuditDoc = null;
        lastHistoryDoc = null;
        hasMoreAuditLogs = true;
        hasMoreStatusHistory = true;
        if (binding != null) {
            binding.tvIndexNotice.setVisibility(View.GONE);
        }
        loadNextPage();
    }

    private void loadNextPage() {
        if (isLoadingPage || (!hasMoreAuditLogs && !hasMoreStatusHistory)) {
            return;
        }
        isLoadingPage = true;
        if (binding != null) {
            binding.swipeRefresh.setRefreshing(true);
            binding.btnLoadMore.setEnabled(false);
        }

        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        List<Task<QuerySnapshot>> tasks = new ArrayList<>();

        Task<QuerySnapshot> auditTask = null;
        if (hasMoreAuditLogs) {
            Query auditQuery = firestoreHelper.auditLogsCol()
                    .orderBy("timestamp", Query.Direction.DESCENDING)
                    .limit(PAGE_SIZE);
            if (lastAuditDoc != null) {
                auditQuery = auditQuery.startAfter(lastAuditDoc);
            }
            auditTask = auditQuery.get();
            tasks.add(auditTask);
        }

        Task<QuerySnapshot> historyTask = null;
        if (hasMoreStatusHistory) {
            Query historyQuery = firestoreHelper.getDb()
                    .collectionGroup(AppConstants.SUBCOL_STATUS_HISTORY)
                    .orderBy("timestamp", Query.Direction.DESCENDING)
                    .limit(PAGE_SIZE);
            if (lastHistoryDoc != null) {
                historyQuery = historyQuery.startAfter(lastHistoryDoc);
            }
            historyTask = historyQuery.get();
            tasks.add(historyTask);
        }

        final Task<QuerySnapshot> finalAuditTask = auditTask;
        final Task<QuerySnapshot> finalHistoryTask = historyTask;

        Tasks.whenAllComplete(tasks).addOnCompleteListener(allDone -> {
            isLoadingPage = false;
            if (!isAdded() || binding == null) return;
            binding.swipeRefresh.setRefreshing(false);
            binding.btnLoadMore.setEnabled(true);

            if (finalAuditTask != null) {
                if (finalAuditTask.isSuccessful() && finalAuditTask.getResult() != null) {
                    List<DocumentSnapshot> docs = finalAuditTask.getResult().getDocuments();
                    for (DocumentSnapshot doc : docs) {
                        AuditLogEntry entry = FirestoreHelper.safeToObject(doc, AuditLogEntry.class);
                        if (entry != null) {
                            entry.logId = doc.getId();
                            loadedAuditLogs.add(entry);
                        }
                    }
                    if (!docs.isEmpty()) {
                        lastAuditDoc = docs.get(docs.size() - 1);
                    }
                    hasMoreAuditLogs = docs.size() >= PAGE_SIZE;
                } else {
                    hasMoreAuditLogs = false;
                    SnackbarHelper.show(binding.getRoot(), "Failed to load /auditLogs page.");
                }
            }

            if (finalHistoryTask != null) {
                if (finalHistoryTask.isSuccessful() && finalHistoryTask.getResult() != null) {
                    List<DocumentSnapshot> docs = finalHistoryTask.getResult().getDocuments();
                    for (DocumentSnapshot doc : docs) {
                        StatusHistoryEntry entry = FirestoreHelper.safeToObject(doc, StatusHistoryEntry.class);
                        if (entry != null) {
                            entry.entryId = doc.getId();
                            loadedStatusHistory.add(entry);
                        }
                    }
                    if (!docs.isEmpty()) {
                        lastHistoryDoc = docs.get(docs.size() - 1);
                    }
                    hasMoreStatusHistory = docs.size() >= PAGE_SIZE;
                } else {
                    hasMoreStatusHistory = false;
                    Exception ex = finalHistoryTask.getException();
                    binding.tvIndexNotice.setVisibility(View.VISIBLE);
                    binding.tvIndexNotice.setText(
                            "Collection-group statusHistory index needed in Firebase Console "
                                    + "(collection group: statusHistory, field: timestamp DESC). "
                                    + "Showing /auditLogs entries."
                                    + (ex != null && ex.getMessage() != null ? " [" + ex.getMessage() + "]" : ""));
                }
            }

            binding.btnLoadMore.setVisibility(
                    (hasMoreAuditLogs || hasMoreStatusHistory) ? View.VISIBLE : View.GONE);
            applyFilters();
        });
    }

    private void applyFilters() {
        if (binding == null) return;
        List<AdminAuditLogHelper.AdminAuditItem> filtered = AdminAuditLogHelper.mergeAndFilter(
                loadedAuditLogs,
                loadedStatusHistory,
                actorRoleFilter,
                actorQuery,
                actionCategoryFilter,
                actionQuery,
                filterStartDate,
                filterEndDate,
                userNamesByUid);
        adapter.setItems(filtered);
        binding.tvEmptyState.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @NonNull
    private static Date daysAgo(int days) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, -days);
        return cal.getTime();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
