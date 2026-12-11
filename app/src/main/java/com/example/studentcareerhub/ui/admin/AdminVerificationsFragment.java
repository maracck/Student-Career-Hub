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
import com.example.studentcareerhub.databinding.FragmentAdminVerificationsBinding;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Filterable, searchable list of employer verification applications.
 */
public class AdminVerificationsFragment extends Fragment {

    private FragmentAdminVerificationsBinding binding;
    private AdminEmployerAdapter adapter;
    private final List<Employer> allEmployers = new ArrayList<>();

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

        adapter = new AdminEmployerAdapter(employer -> {
            Intent intent = new Intent(requireContext(), AdminVerificationDetailActivity.class);
            intent.putExtra(AdminVerificationDetailActivity.EXTRA_EMPLOYER_ID, employer.uid);
            startActivity(intent);
        });

        binding.rvEmployers.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvEmployers.setAdapter(adapter);

        binding.swipeRefresh.setOnRefreshListener(this::loadEmployers);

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
            String requestedFilter = ((AdminMainActivity) getActivity()).consumePendingVerificationFilter();
            if (requestedFilter != null || selectedStatusFilter != null) {
                applyChipSelection(requestedFilter != null ? requestedFilter : selectedStatusFilter);
            }
        }
        loadEmployers();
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

    private void loadEmployers() {
        binding.swipeRefresh.setRefreshing(true);
        FirebaseFirestore.getInstance()
                .collection(AppConstants.COL_EMPLOYERS)
                .get()
                .addOnSuccessListener(snapshots -> {
                    if (binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);
                    allEmployers.clear();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        Employer employer = doc.toObject(Employer.class);
                        if (employer == null) continue;
                        employer.uid = doc.getId();
                        allEmployers.add(employer);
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
                    if (binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);
                    SnackbarHelper.show(binding.getRoot(), "Failed to load employers.");
                });
    }

    private void applyFilters() {
        if (binding == null) return;
        List<Employer> filtered = new ArrayList<>();
        for (Employer employer : allEmployers) {
            String status = employer.getEffectiveVerificationStatus();
            if (selectedStatusFilter != null && !selectedStatusFilter.equals(status)) {
                continue;
            }
            if (!searchQuery.isEmpty()) {
                String name = employer.businessName != null
                        ? employer.businessName.toLowerCase(Locale.ROOT)
                        : "";
                if (!name.contains(searchQuery)) {
                    continue;
                }
            }
            filtered.add(employer);
        }

        adapter.setItems(filtered);
        binding.tvEmptyState.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
