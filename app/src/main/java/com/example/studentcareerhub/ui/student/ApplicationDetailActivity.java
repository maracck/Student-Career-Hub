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
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.student.actions.StudentApplicationActionRegistry;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.button.MaterialButton;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

/**
 * Student Application Detail screen (Track A layout and timeline).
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

        binding.swipeRefresh.setOnRefreshListener(this::refreshApplication);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!TextUtils.isEmpty(applicationId)) {
            refreshApplication();
        }
    }

    public void refreshApplication() {
        if (TextUtils.isEmpty(applicationId)) return;
        if (!binding.swipeRefresh.isRefreshing()) {
            binding.progressBar.setVisibility(View.VISIBLE);
        }
        FirestoreHelper.getInstance().applicationDoc(applicationId).get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);
                    Application application = FirestoreHelper.safeToObject(doc, Application.class);
                    if (application == null) {
                        SnackbarHelper.show(binding.getRoot(), "Application not found.");
                        return;
                    }
                    application.applicationId = doc.getId();
                    ApplicationService.getInstance().expireOfferIfPast(application);
                    bindApplication(application);
                    binding.statusTimelineView.bind(applicationId, application);
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void bindApplication(@NonNull Application application) {
        binding.tvJobTitle.setText(!TextUtils.isEmpty(application.jobTitle) ? application.jobTitle : "Job Application");
        binding.tvEmployerName.setText(!TextUtils.isEmpty(application.employerName) ? application.employerName : "");

        String status = application.status != null ? application.status : AppConstants.STATUS_PENDING;
        binding.chipStatus.setText(AppConstants.getStudentStatusLabel(status));
        binding.chipStatus.setChipBackgroundColor(ColorStateList.valueOf(resolveStatusColor(status)));

        if (application.appliedAt != null) {
            binding.tvAppliedDate.setText("Applied " + DateUtil.getRelativeTime(application.appliedAt));
        } else {
            binding.tvAppliedDate.setText("");
        }

        if (application.viewedAt != null) {
            binding.tvViewedDate.setVisibility(View.VISIBLE);
            binding.tvViewedDate.setText("First reviewed: " + DateUtil.formatDate(application.viewedAt)
                    + " · " + DateUtil.getShortTime(application.viewedAt));
        } else {
            binding.tvViewedDate.setVisibility(View.GONE);
        }

        if ((AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(status)
                || AppConstants.STATUS_ACCEPTED.equals(status))
                && application.interviewDate != null) {
            SimpleDateFormat sdf = new SimpleDateFormat("MMM d, yyyy h:mm a", Locale.getDefault());
            binding.tvInterviewDate.setVisibility(View.VISIBLE);
            binding.tvInterviewDate.setText("Interview: " + sdf.format(application.interviewDate));
        } else {
            binding.tvInterviewDate.setVisibility(View.GONE);
        }

        String reason = firstNonEmpty(
                application.rejectionReason,
                application.withdrawReason,
                application.closeReason,
                application.endReason);
        if (!TextUtils.isEmpty(reason)) {
            binding.tvStatusReason.setVisibility(View.VISIBLE);
            binding.tvStatusReason.setText("Reason / Note: " + reason);
        } else {
            binding.tvStatusReason.setVisibility(View.GONE);
        }

        if (ApplicationStatusRules.isFinalStatus(status)) {
            binding.tvReapplyNotice.setVisibility(View.VISIBLE);
            if (ApplicationStatusRules.canReapplyAfter(status)) {
                binding.tvReapplyNotice.setText("You may apply again if this job is open and active.");
            } else {
                binding.tvReapplyNotice.setText("Reapplying to this job is closed after a cancelled hire or completed employment.");
            }
        } else {
            binding.tvReapplyNotice.setVisibility(View.GONE);
        }

        if (!TextUtils.isEmpty(application.jobId)) {
            binding.btnViewJob.setVisibility(View.VISIBLE);
            binding.btnViewJob.setOnClickListener(v -> {
                Intent intent = new Intent(this, JobDetailActivity.class);
                intent.putExtra(JobDetailActivity.EXTRA_JOB_ID, application.jobId);
                startActivity(intent);
            });
        } else {
            binding.btnViewJob.setVisibility(View.GONE);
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

    private int resolveStatusColor(@Nullable String status) {
        if (status == null) {
            return ContextCompat.getColor(this, R.color.primary);
        }
        switch (status) {
            case AppConstants.STATUS_UNDER_REVIEW:
            case AppConstants.STATUS_VIEWED:
            case AppConstants.STATUS_SHORTLISTED:
                return ContextCompat.getColor(this, R.color.verified);
            case AppConstants.STATUS_INTERVIEW_SCHEDULED:
            case AppConstants.STATUS_INTERVIEW_DONE:
            case AppConstants.STATUS_ACCEPTED:
                return ContextCompat.getColor(this, R.color.secondary);
            case AppConstants.STATUS_OFFERED:
            case AppConstants.STATUS_OFFER_ACCEPTED:
            case AppConstants.STATUS_HIRED:
            case AppConstants.STATUS_ACTIVE:
                return ContextCompat.getColor(this, R.color.secondary_dark);
            case AppConstants.STATUS_REJECTED:
            case AppConstants.STATUS_WITHDRAWN:
            case AppConstants.STATUS_OFFER_DECLINED:
            case AppConstants.STATUS_OFFER_EXPIRED:
            case AppConstants.STATUS_OFFER_RESCINDED:
            case AppConstants.STATUS_HIRE_CANCELLED:
            case AppConstants.STATUS_JOB_CLOSED:
                return ContextCompat.getColor(this, R.color.error);
            default:
                return ContextCompat.getColor(this, R.color.primary);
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
