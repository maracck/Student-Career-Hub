package com.example.studentcareerhub.ui.admin;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.databinding.ActivityStage0StubBinding;
import com.example.studentcareerhub.util.ToolbarHelper;

/**
 * Stage 0 cross-track stub (owned by Track E2).
 * Fixed public signature: {@link #start(Context, String, String, String)}.
 */
public class ReportFormActivity extends AppCompatActivity {

    public static final String EXTRA_TARGET_TYPE = "extra_target_type";
    public static final String EXTRA_TARGET_ID = "extra_target_id";
    public static final String EXTRA_ATTACHMENT_ID = "extra_attachment_id";

    public static void start(
            @NonNull Context context,
            @NonNull String targetType,
            @NonNull String targetId,
            @Nullable String attachmentId) {
        Intent intent = new Intent(context, ReportFormActivity.class);
        intent.putExtra(EXTRA_TARGET_TYPE, targetType);
        intent.putExtra(EXTRA_TARGET_ID, targetId);
        if (attachmentId != null) {
            intent.putExtra(EXTRA_ATTACHMENT_ID, attachmentId);
        }
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivityStage0StubBinding binding = ActivityStage0StubBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ToolbarHelper.setupSecondaryToolbar(this, binding.toolbar, binding.getRoot(), "Report Misconduct");
        binding.tvStubTitle.setText("Report Form");
        binding.tvStubSubtitle.setText("Misconduct and fraud reporting will be completed in Track E2.");
    }
}
