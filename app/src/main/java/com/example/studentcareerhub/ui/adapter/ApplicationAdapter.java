package com.example.studentcareerhub.ui.adapter;

import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.ui.student.ApplicationDetailActivity;
import com.example.studentcareerhub.ui.student.JobDetailActivity;
import com.example.studentcareerhub.ui.student.actions.WithdrawActionHandler;
import com.example.studentcareerhub.util.DateUtil;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ApplicationAdapter extends RecyclerView.Adapter<ApplicationAdapter.ViewHolder> {

    public interface OnApplicationListener {
        void onWithdrawClick(Application application);
    }

    private List<Application> applications = new ArrayList<>();
    private final OnApplicationListener listener;

    public ApplicationAdapter(OnApplicationListener listener) {
        this.listener = listener;
    }

    public void setApplications(List<Application> applications) {
        this.applications = applications != null ? applications : new ArrayList<>();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_application, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(applications.get(position), listener);
    }

    @Override
    public int getItemCount() {
        return applications.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        private static final WithdrawActionHandler WITHDRAW_HANDLER = new WithdrawActionHandler();

        final TextView tvJobTitle;
        final TextView tvEmployerName;
        final Chip chipStatus;
        final TextView tvAppliedDate;
        final TextView tvInterviewDate;
        final TextView tvStatusReason;
        final MaterialButton btnWithdraw;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvJobTitle = itemView.findViewById(R.id.tvJobTitle);
            tvEmployerName = itemView.findViewById(R.id.tvEmployerName);
            chipStatus = itemView.findViewById(R.id.chipStatus);
            tvAppliedDate = itemView.findViewById(R.id.tvAppliedDate);
            tvInterviewDate = itemView.findViewById(R.id.tvInterviewDate);
            tvStatusReason = itemView.findViewById(R.id.tvStatusReason);
            btnWithdraw = itemView.findViewById(R.id.btnWithdraw);
        }

        void bind(Application application, OnApplicationListener listener) {
            tvJobTitle.setText(application.jobTitle != null ? application.jobTitle : "");
            tvEmployerName.setText(application.employerName != null ? application.employerName : "");

            String status = application.status != null ? application.status : AppConstants.STATUS_PENDING;
            chipStatus.setText(AppConstants.getStudentStatusLabel(status));
            chipStatus.setChipBackgroundColor(ColorStateList.valueOf(statusColor(itemView, status)));
            chipStatus.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.white));

            if (application.appliedAt != null) {
                tvAppliedDate.setText("Applied " + DateUtil.getRelativeTime(application.appliedAt));
                tvAppliedDate.setVisibility(View.VISIBLE);
            } else {
                tvAppliedDate.setVisibility(View.GONE);
            }

            if ((AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(status)
                    || AppConstants.STATUS_ACCEPTED.equals(status))
                    && application.interviewDate != null) {
                SimpleDateFormat sdf = new SimpleDateFormat("MMM d, yyyy h:mm a", Locale.getDefault());
                tvInterviewDate.setText("Interview: " + sdf.format(application.interviewDate));
                tvInterviewDate.setVisibility(View.VISIBLE);
            } else {
                tvInterviewDate.setVisibility(View.GONE);
            }

            String reason = firstNonEmpty(
                    application.rejectionReason,
                    application.withdrawReason,
                    application.closeReason,
                    application.endReason);
            if (!TextUtils.isEmpty(reason)) {
                tvStatusReason.setText("Note: " + reason);
                tvStatusReason.setVisibility(View.VISIBLE);
            } else {
                tvStatusReason.setVisibility(View.GONE);
            }

            boolean canWithdraw = WITHDRAW_HANDLER.isAvailable(application, AppConstants.ROLE_STUDENT);
            btnWithdraw.setVisibility(canWithdraw ? View.VISIBLE : View.GONE);
            btnWithdraw.setOnClickListener(v -> {
                if (listener != null) listener.onWithdrawClick(application);
            });

            itemView.setOnClickListener(v -> {
                if (application.applicationId != null && !application.applicationId.trim().isEmpty()) {
                    ApplicationDetailActivity.start(itemView.getContext(), application.applicationId);
                } else if (application.jobId != null && !application.jobId.trim().isEmpty()) {
                    android.content.Intent intent = new android.content.Intent(
                            itemView.getContext(),
                            JobDetailActivity.class);
                    intent.putExtra(JobDetailActivity.EXTRA_JOB_ID, application.jobId);
                    itemView.getContext().startActivity(intent);
                }
            });
        }

        @Nullable
        private String firstNonEmpty(@Nullable String... values) {
            for (String value : values) {
                if (!TextUtils.isEmpty(value)) return value.trim();
            }
            return null;
        }

        private int statusColor(View view, String status) {
            if (status == null) {
                return ContextCompat.getColor(view.getContext(), R.color.text_placeholder);
            }
            switch (status) {
                case AppConstants.STATUS_UNDER_REVIEW:
                case AppConstants.STATUS_VIEWED:
                case AppConstants.STATUS_SHORTLISTED:
                    return ContextCompat.getColor(view.getContext(), R.color.verified);
                case AppConstants.STATUS_INTERVIEW_SCHEDULED:
                case AppConstants.STATUS_INTERVIEW_DONE:
                case AppConstants.STATUS_ACCEPTED:
                    return ContextCompat.getColor(view.getContext(), R.color.secondary);
                case AppConstants.STATUS_OFFERED:
                case AppConstants.STATUS_OFFER_ACCEPTED:
                case AppConstants.STATUS_HIRED:
                case AppConstants.STATUS_ACTIVE:
                    return ContextCompat.getColor(view.getContext(), R.color.secondary_dark);
                case AppConstants.STATUS_REJECTED:
                case AppConstants.STATUS_WITHDRAWN:
                case AppConstants.STATUS_OFFER_DECLINED:
                case AppConstants.STATUS_OFFER_EXPIRED:
                case AppConstants.STATUS_OFFER_RESCINDED:
                case AppConstants.STATUS_HIRE_CANCELLED:
                case AppConstants.STATUS_JOB_CLOSED:
                    return ContextCompat.getColor(view.getContext(), R.color.error);
                default:
                    return ContextCompat.getColor(view.getContext(), R.color.text_placeholder);
            }
        }
    }
}
