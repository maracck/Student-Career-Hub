package com.example.studentcareerhub.ui.support;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.databinding.ActivityStage0StubBinding;
import com.example.studentcareerhub.util.ToolbarHelper;

/**
 * Stage 0 cross-track stub (owned by Track P).
 * Fixed public signature: {@link #start(Context, String, String)}.
 */
public class ProblemThreadActivity extends AppCompatActivity {

    public static final String EXTRA_CATEGORY = "extra_category";
    public static final String EXTRA_APPLICATION_ID = "extra_application_id";

    public static void start(
            @NonNull Context context,
            @Nullable String category,
            @Nullable String applicationId) {
        Intent intent = new Intent(context, ProblemThreadActivity.class);
        if (category != null) intent.putExtra(EXTRA_CATEGORY, category);
        if (applicationId != null) intent.putExtra(EXTRA_APPLICATION_ID, applicationId);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivityStage0StubBinding binding = ActivityStage0StubBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ToolbarHelper.setupSecondaryToolbar(this, binding.toolbar, binding.getRoot(), "Problem Thread");
        binding.tvStubTitle.setText("Report a Problem");
        binding.tvStubSubtitle.setText("Problem threads and support messaging will be completed in Track P.");
    }
}
