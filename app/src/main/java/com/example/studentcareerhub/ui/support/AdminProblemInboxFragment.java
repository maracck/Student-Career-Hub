package com.example.studentcareerhub.ui.support;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.studentcareerhub.databinding.FragmentStage0StubBinding;

/**
 * Stage 0 navigation stub for the Admin Problem Inbox (owned by Track P).
 */
public class AdminProblemInboxFragment extends Fragment {
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        FragmentStage0StubBinding binding = FragmentStage0StubBinding.inflate(inflater, container, false);
        binding.tvStubTitle.setText("Problem & Appeals Inbox");
        binding.tvStubSubtitle.setText("Student and employer problem threads and suspension appeals will be implemented in Track P.");
        return binding.getRoot();
    }
}
