package com.example.studentcareerhub.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.databinding.ActivityStage0StubBinding;
import com.example.studentcareerhub.util.ToolbarHelper;

/**
 * Stage 0 cross-track stub (owned by Track E1).
 * Fixed public signature: {@link #start(Context)}.
 */
public class VerificationSubmissionActivity extends AppCompatActivity {

    public static void start(@NonNull Context context) {
        context.startActivity(new Intent(context, VerificationSubmissionActivity.class));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivityStage0StubBinding binding = ActivityStage0StubBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ToolbarHelper.setupSecondaryToolbar(this, binding.toolbar, binding.getRoot(), "Verification");
        binding.tvStubTitle.setText("Account Verification");
        binding.tvStubSubtitle.setText("Verification submission (school ID / business documents) will be completed in Track E1.");
    }
}
