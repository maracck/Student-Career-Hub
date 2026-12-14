package com.example.studentcareerhub.ui.student;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityApplicationDetailBinding;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.student.actions.StudentApplicationActionRegistry;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.button.MaterialButton;

import java.util.List;

/**
 * Student Application Detail shell (Stage 0; layout and full timeline UX owned by Track A).
 * Action buttons are populated exclusively via {@link StudentApplicationActionRegistry}.
 */
public class ApplicationDetailActivity extends AppCompatActivity {

    public static final String EXTRA_APPLICATION_ID = "extra_application_id";

    private ActivityApplicationDetailBinding binding;
    private String applicationId;

    public static void start(@NonNull Context context, @NonNull String applicationId) {
        Intent intent = new Intent(context, ApplicationDetailActivity.class);
        intent.putExtra(EXTRA_APPLICATION_ID, applicationId);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityApplicationDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(this, binding.toolbar, binding.getRoot(), "Application Details");

        applicationId = getIntent().getStringExtra(EXTRA_APPLICATION_ID);
        if (TextUtils.isEmpty(applicationId)) {
            finish();
            return;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!TextUtils.isEmpty(applicationId)) {
            loadApplication();
        }
    }

    private void loadApplication() {
        binding.progressBar.setVisibility(View.VISIBLE);
        FirestoreHelper.getInstance().applicationDoc(applicationId).get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    Application application = doc.toObject(Application.class);
                    if (application == null) {
                        SnackbarHelper.show(binding.getRoot(), "Application not found.");
                        return;
                    }
                    application.applicationId = doc.getId();
                    ApplicationService.getInstance().expireOfferIfPast(application);
                    bindApplication(application);
                    binding.statusTimelineView.bind(applicationId);
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void bindApplication(@NonNull Application application) {
        binding.tvJobTitle.setText(!TextUtils.isEmpty(application.jobTitle) ? application.jobTitle : "Job Application");
        binding.tvEmployerName.setText(!TextUtils.isEmpty(application.employerName) ? application.employerName : "");

        String status = application.status != null ? application.status : AppConstants.STATUS_PENDING;
        binding.chipStatus.setText(AppConstants.getStudentStatusLabel(status));
        binding.chipStatus.setChipBackgroundColor(ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.primary)));

        if (application.appliedAt != null) {
            binding.tvAppliedDate.setText("Applied " + DateUtil.getRelativeTime(application.appliedAt));
        }

        String reason = firstNonEmpty(
                application.rejectionReason,
                application.withdrawReason,
                application.closeReason,
                application.endReason);
        if (!TextUtils.isEmpty(reason)) {
            binding.tvStatusReason.setVisibility(View.VISIBLE);
            binding.tvStatusReason.setText("Note: " + reason);
        } else {
            binding.tvStatusReason.setVisibility(View.GONE);
        }

        binding.cgStudentActions.removeAllViews();
        List<ApplicationActionHandler> available =
                StudentApplicationActionRegistry.getAvailableHandlers(application);
        if (available.isEmpty()) {
            binding.cgStudentActions.setVisibility(View.GONE);
        } else {
            binding.cgStudentActions.setVisibility(View.VISIBLE);
            for (ApplicationActionHandler handler : available) {
                MaterialButton actionButton = new MaterialButton(
                        this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
                actionButton.setText(handler.label());
                actionButton.setOnClickListener(v -> handler.perform(this, application));
                binding.cgStudentActions.addView(actionButton);
            }
        }
    }

    @Nullable
    private String firstNonEmpty(@Nullable String... values) {
        for (String value : values) {
            if (!TextUtils.isEmpty(value)) return value.trim();
        }
        return null;
    }
}
