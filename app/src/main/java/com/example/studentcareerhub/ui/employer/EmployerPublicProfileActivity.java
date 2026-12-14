package com.example.studentcareerhub.ui.employer;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.databinding.ActivityStage0StubBinding;
import com.example.studentcareerhub.util.ToolbarHelper;

/**
 * Stage 0 cross-track stub (owned by Track D).
 * Fixed public signature: {@link #start(Context, String)}.
 */
public class EmployerPublicProfileActivity extends AppCompatActivity {

    public static final String EXTRA_EMPLOYER_ID = "extra_employer_id";

    public static void start(@NonNull Context context, @NonNull String employerId) {
        Intent intent = new Intent(context, EmployerPublicProfileActivity.class);
        intent.putExtra(EXTRA_EMPLOYER_ID, employerId);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivityStage0StubBinding binding = ActivityStage0StubBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ToolbarHelper.setupSecondaryToolbar(this, binding.toolbar, binding.getRoot(), "Employer Profile");
        binding.tvStubTitle.setText("Employer Public Profile");
        binding.tvStubSubtitle.setText("Employer profile details, verification badge, and reporting will be completed in Track D.");
    }
}
