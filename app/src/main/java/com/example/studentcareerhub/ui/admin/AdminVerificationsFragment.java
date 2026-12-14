package com.example.studentcareerhub.ui.admin;

import android.content.Intent;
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
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentAdminVerificationsBinding;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Filterable, searchable verification queue covering both Students (school IDs + birth date)
 * and Employers (business permits and registration documents).
 */
public class AdminVerificationsFragment extends Fragment {

    private FragmentAdminVerificationsBinding binding;
    private AdminEmployerAdapter employerAdapter;
    private AdminStudentVerificationAdapter studentAdapter;

    private final List<Employer> allEmployers = new ArrayList<>();
    private final List<AdminStudentVerificationAdapter.StudentVerificationItem> allStudents = new ArrayList<>();

    private boolean showStudents = true;
    @Nullable
    private String selectedStatusFilter = AppConstants.VERIFICATION_PENDING;
    private String searchQuery = "";

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminVerificationsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        employerAdapter = new AdminEmployerAdapter(employer -> {
            if (!isAdded()) return;
            Intent intent = new Intent(requireContext(), AdminVerificationDetailActivity.class);
            intent.putExtra(AdminVerificationDetailActivity.EXTRA_EMPLOYER_ID, employer.uid);
            startActivity(intent);
        });

        studentAdapter = new AdminStudentVerificationAdapter(item -> {
            if (!isAdded()) return;
            AdminStudentVerificationDetailActivity.start(requireContext(), item.student.uid);
        });

        binding.rvEmployers.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvEmployers.setAdapter(studentAdapter);

        binding.swipeRefresh.setOnRefreshListener(this::loadVerifications);

        binding.chipGroupRole.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            showStudents = (id == R.id.chipRoleStudents);
            binding.rvEmployers.setAdapter(showStudents ? studentAdapter : employerAdapter);
            applyFilters();
        });

        binding.chipGroupFilter.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipPending) {
                selectedStatusFilter = AppConstants.VERIFICATION_PENDING;
            } else if (id == R.id.chipVerified) {
                selectedStatusFilter = AppConstants.VERIFICATION_VERIFIED;
            } else if (id == R.id.chipRejected) {
                selectedStatusFilter = AppConstants.VERIFICATION_REJECTED;
            } else {
                selectedStatusFilter = null;
            }
            applyFilters();
        });

        binding.etSearchBusiness.addTextChangedListener(new TextWatcher() {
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
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() instanceof AdminMainActivity) {
            AdminMainActivity host = (AdminMainActivity) getActivity();
            Boolean requestedStudentTab = host.consumePendingVerificationShowStudents();
            if (requestedStudentTab != null) {
                showStudents = requestedStudentTab;
                if (showStudents) {
                    binding.chipRoleStudents.setChecked(true);
                } else {
                    binding.chipRoleEmployers.setChecked(true);
                }
                binding.rvEmployers.setAdapter(showStudents ? studentAdapter : employerAdapter);
            }
            String requestedFilter = host.consumePendingVerificationFilter();
            if (requestedFilter != null || selectedStatusFilter != null) {
                applyChipSelection(requestedFilter != null ? requestedFilter : selectedStatusFilter);
            }
        }
        loadVerifications();
    }

    private void applyChipSelection(@Nullable String filter) {
        selectedStatusFilter = filter;
        if (AppConstants.VERIFICATION_PENDING.equals(filter)) {
            binding.chipPending.setChecked(true);
        } else if (AppConstants.VERIFICATION_VERIFIED.equals(filter)) {
            binding.chipVerified.setChecked(true);
        } else if (AppConstants.VERIFICATION_REJECTED.equals(filter)) {
            binding.chipRejected.setChecked(true);
        } else {
            binding.chipAll.setChecked(true);
        }
    }

    private void loadVerifications() {
        if (!isAdded() || binding == null) return;
        binding.swipeRefresh.setRefreshing(true);
        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        Task<QuerySnapshot> usersTask = firestoreHelper.usersCol().get();
        Task<QuerySnapshot> studentsTask = firestoreHelper.studentsCol().get();
        Task<QuerySnapshot> employersTask = firestoreHelper.employersCol().get();

        Tasks.whenAllComplete(usersTask, studentsTask, employersTask)
                .addOnSuccessListener(tasks -> {
                    if (!isAdded() || binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);

                    Map<String, User> usersByUid = new HashMap<>();
                    if (usersTask.isSuccessful() && usersTask.getResult() != null) {
                        for (DocumentSnapshot doc : usersTask.getResult().getDocuments()) {
                            User user = FirestoreHelper.safeToObject(doc, User.class);
                            if (user != null) {
                                user.uid = doc.getId();
                                usersByUid.put(user.uid, user);
                            }
                        }
                    }

                    allStudents.clear();
                    if (studentsTask.isSuccessful() && studentsTask.getResult() != null) {
                        for (DocumentSnapshot doc : studentsTask.getResult().getDocuments()) {
                            Student student = FirestoreHelper.safeToObject(doc, Student.class);
                            if (student == null) continue;
                            student.uid = doc.getId();
                            allStudents.add(new AdminStudentVerificationAdapter.StudentVerificationItem(
                                    student, usersByUid.get(student.uid)));
                        }
                    }
                    Collections.sort(allStudents, (a, b) -> {
                        int pa = priorityRank(AdminStudentVerificationAdapter.resolveStudentStatus(a.student));
                        int pb = priorityRank(AdminStudentVerificationAdapter.resolveStudentStatus(b.student));
                        if (pa != pb) return Integer.compare(pa, pb);
                        String na = a.user != null && a.user.name != null ? a.user.name : "";
                        String nb = b.user != null && b.user.name != null ? b.user.name : "";
                        return na.compareToIgnoreCase(nb);
                    });

                    allEmployers.clear();
                    if (employersTask.isSuccessful() && employersTask.getResult() != null) {
                        for (DocumentSnapshot doc : employersTask.getResult().getDocuments()) {
                            Employer employer = FirestoreHelper.safeToObject(doc, Employer.class);
                            if (employer == null) continue;
                            employer.uid = doc.getId();
                            allEmployers.add(employer);
                        }
                    }
                    Collections.sort(allEmployers, (a, b) -> {
                        if (a.verificationSubmittedAt == null && b.verificationSubmittedAt == null) return 0;
                        if (a.verificationSubmittedAt == null) return 1;
                        if (b.verificationSubmittedAt == null) return -1;
                        return a.verificationSubmittedAt.compareTo(b.verificationSubmittedAt);
                    });

                    applyFilters();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);
                    SnackbarHelper.show(binding.getRoot(), "Failed to load verification queues.");
                });
    }

    private int priorityRank(@NonNull String status) {
        if (AppConstants.STUDENT_VERIFICATION_PENDING.equals(status)) return 0;
        if (AppConstants.STUDENT_VERIFICATION_REJECTED.equals(status)) return 1;
        if (AppConstants.STUDENT_VERIFICATION_NOT_SUBMITTED.equals(status)) return 2;
        return 3;
    }

    private void applyFilters() {
        if (binding == null) return;
        if (showStudents) {
            List<AdminStudentVerificationAdapter.StudentVerificationItem> filtered = new ArrayList<>();
            for (AdminStudentVerificationAdapter.StudentVerificationItem item : allStudents) {
                String status = AdminStudentVerificationAdapter.resolveStudentStatus(item.student);
                if (selectedStatusFilter != null) {
                    if (AppConstants.VERIFICATION_VERIFIED.equals(selectedStatusFilter)) {
                        if (!AppConstants.STUDENT_VERIFICATION_APPROVED.equals(status)) continue;
                    } else if (!selectedStatusFilter.equals(status)) {
                        continue;
                    }
                }
                if (!searchQuery.isEmpty()) {
                    String name = item.user != null && item.user.name != null
                            ? item.user.name.toLowerCase(Locale.ROOT) : "";
                    String school = item.student.school != null
                            ? item.student.school.toLowerCase(Locale.ROOT) : "";
                    String email = item.user != null && item.user.email != null
                            ? item.user.email.toLowerCase(Locale.ROOT) : "";
                    if (!name.contains(searchQuery)
                            && !school.contains(searchQuery)
                            && !email.contains(searchQuery)) {
                        continue;
                    }
                }
                filtered.add(item);
            }
            studentAdapter.setItems(filtered);
            binding.tvEmptyState.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        } else {
            List<Employer> filtered = new ArrayList<>();
            for (Employer employer : allEmployers) {
                String status = employer.getEffectiveVerificationStatus();
                if (selectedStatusFilter != null && !selectedStatusFilter.equals(status)) {
                    continue;
                }
                if (!searchQuery.isEmpty()) {
                    String name = employer.getEffectiveCompanyName().toLowerCase(Locale.ROOT);
                    if (!name.contains(searchQuery)) {
                        continue;
                    }
                }
                filtered.add(employer);
            }
            employerAdapter.setItems(filtered);
            binding.tvEmptyState.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
