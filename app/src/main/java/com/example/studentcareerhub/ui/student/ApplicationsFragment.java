package com.example.studentcareerhub.ui.student;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentApplicationsBinding;
import com.example.studentcareerhub.ui.adapter.ApplicationAdapter;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.List;

public class ApplicationsFragment extends Fragment implements ApplicationAdapter.OnApplicationListener {

    private FragmentApplicationsBinding binding;
    private ApplicationAdapter adapter;
    private final List<Application> allApplications = new ArrayList<>();
    private String currentFilter = "ALL";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentApplicationsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        adapter = new ApplicationAdapter(this);
        binding.rvApplications.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvApplications.setAdapter(adapter);

        setupFilterChips();
    }

    @Override
    public void onResume() {
        super.onResume();
        loadApplications();
    }

    private void setupFilterChips() {
        binding.chipAll.setOnClickListener(v -> { currentFilter = "ALL"; applyFilter(); });
        binding.chipPending.setOnClickListener(v -> { currentFilter = AppConstants.STATUS_PENDING; applyFilter(); });
        binding.chipInterview.setOnClickListener(v -> { currentFilter = AppConstants.STATUS_ACCEPTED; applyFilter(); });
        binding.chipHired.setOnClickListener(v -> { currentFilter = AppConstants.STATUS_HIRED; applyFilter(); });
    }

    private void loadApplications() {
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid == null || binding == null) return;

        binding.progressBar.setVisibility(View.VISIBLE);
        binding.tvEmpty.setVisibility(View.GONE);

        FirestoreHelper.getInstance().applicationsCol()
                .whereEqualTo("studentId", uid)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (binding == null || !isAdded()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    allApplications.clear();
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Application app = doc.toObject(Application.class);
                        if (app != null) {
                            allApplications.add(app);
                        }
                    }
                    // Sort newest first
                    allApplications.sort((a, b) -> {
                        if (a.appliedAt == null && b.appliedAt == null) return 0;
                        if (a.appliedAt == null) return 1;
                        if (b.appliedAt == null) return -1;
                        return b.appliedAt.compareTo(a.appliedAt);
                    });
                    applyFilter();
                })
                .addOnFailureListener(e -> {
                    if (binding == null || !isAdded()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                });
    }

    private void applyFilter() {
        if (binding == null) return;
        List<Application> filtered = new ArrayList<>();
        for (Application app : allApplications) {
            if ("ALL".equals(currentFilter) || currentFilter.equals(app.status)) {
                filtered.add(app);
            }
        }
        adapter.setApplications(filtered);
        boolean isEmpty = filtered.isEmpty();
        binding.tvEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        binding.rvApplications.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onWithdrawClick(Application application) {
        if (application == null || application.applicationId == null || !isAdded()) return;
        if (!AppConstants.STATUS_PENDING.equals(application.status)) {
            Toast.makeText(requireContext(), "Only pending applications can be withdrawn.", Toast.LENGTH_SHORT).show();
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.withdraw)
                .setMessage(R.string.withdraw_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm, (dialog, which) -> withdrawApplication(application))
                .show();
    }

    private void withdrawApplication(Application application) {
        FirestoreHelper.getInstance().applicationsCol()
                .document(application.applicationId)
                .delete()
                .addOnSuccessListener(unused -> {
                    if (!isAdded()) return;
                    Toast.makeText(requireContext(), R.string.application_withdrawn, Toast.LENGTH_SHORT).show();
                    allApplications.remove(application);
                    applyFilter();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded()) return;
                    Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
