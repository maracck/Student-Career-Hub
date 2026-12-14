package com.example.studentcareerhub.ui.admin;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.studentcareerhub.databinding.FragmentStage0StubBinding;

/**
 * Stage 0 navigation stub for the Admin Audit Log screen (owned by Track E2).
 */
public class AdminAuditLogFragment extends Fragment {
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        FragmentStage0StubBinding binding = FragmentStage0StubBinding.inflate(inflater, container, false);
        binding.tvStubTitle.setText("Audit Log & Status History");
        binding.tvStubSubtitle.setText("Merged paged view of /auditLogs and statusHistory collection-group entries will be implemented in Track E2.");
        return binding.getRoot();
    }
}
