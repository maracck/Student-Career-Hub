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
 * Stage 0 navigation stub for the Admin Job Approvals queue (owned by Track E2).
 */
public class AdminJobApprovalsFragment extends Fragment {
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        FragmentStage0StubBinding binding = FragmentStage0StubBinding.inflate(inflater, container, false);
        binding.tvStubTitle.setText("Job Approvals Queue");
        binding.tvStubSubtitle.setText("New job approvals, minimum wage flags, and side-by-side live job edit reviews will be implemented in Track E2.");
        return binding.getRoot();
    }
}
