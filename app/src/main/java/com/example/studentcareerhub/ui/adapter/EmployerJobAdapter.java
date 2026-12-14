package com.example.studentcareerhub.ui.adapter;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.service.schedule.ScheduleTimeUtil;
import com.example.studentcareerhub.ui.employer.JobPostingRules;
import com.example.studentcareerhub.util.DateUtil;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class EmployerJobAdapter extends RecyclerView.Adapter<EmployerJobAdapter.ViewHolder> {

    public interface OnEmployerJobListener {
        void onJobClick(Job job);
        void onEditClick(Job job);
        void onPauseClick(Job job);
        void onResumeClick(Job job);
        void onCloseHiringClick(Job job);
    }

    private List<Job> jobs = new ArrayList<>();
    private Map<String, Integer> applicantCounts = new HashMap<>();
    private final OnEmployerJobListener listener;

    public EmployerJobAdapter(OnEmployerJobListener listener) {
        this.listener = listener;
    }

    public void setJobs(List<Job> jobs) {
        this.jobs = jobs != null ? jobs : new ArrayList<>();
        notifyDataSetChanged();
    }

    public void setApplicantCounts(Map<String, Integer> applicantCounts) {
        this.applicantCounts = applicantCounts != null ? applicantCounts : new HashMap<>();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_employer_job, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Job job = jobs.get(position);
        int applicantCount = 0;
        if (job.jobId != null && applicantCounts.containsKey(job.jobId)) {
            Integer countValue = applicantCounts.get(job.jobId);
            if (countValue != null) {
                applicantCount = countValue;
            }
        }
        holder.bind(job, applicantCount, listener);
    }

    @Override
    public int getItemCount() {
        return jobs.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvJobTitle;
        Chip chipJobStatus;
        TextView tvSalary;
        TextView tvJobMeta;
        TextView tvJobNotice;
        TextView tvPostedDate;
        TextView tvApplicantCount;
        MaterialButton btnEditJob;
        MaterialButton btnPauseJob;
        MaterialButton btnResumeJob;
        MaterialButton btnCloseHiring;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvJobTitle = itemView.findViewById(R.id.tvJobTitle);
            chipJobStatus = itemView.findViewById(R.id.chipJobStatus);
            tvSalary = itemView.findViewById(R.id.tvSalary);
            tvJobMeta = itemView.findViewById(R.id.tvJobMeta);
            tvJobNotice = itemView.findViewById(R.id.tvJobNotice);
            tvPostedDate = itemView.findViewById(R.id.tvPostedDate);
            tvApplicantCount = itemView.findViewById(R.id.tvApplicantCount);
            btnEditJob = itemView.findViewById(R.id.btnEditJob);
            btnPauseJob = itemView.findViewById(R.id.btnPauseJob);
            btnResumeJob = itemView.findViewById(R.id.btnResumeJob);
            btnCloseHiring = itemView.findViewById(R.id.btnCloseHiring);
        }

        void bind(Job job, int applicantCount, OnEmployerJobListener listener) {
            Context context = itemView.getContext();
            tvJobTitle.setText(job.title != null ? job.title : "");

            String jobState = JobPostingRules.resolveJobState(job);
            chipJobStatus.setText(JobPostingRules.jobStateToLabel(jobState));
            int chipColorRes = resolveStateColorRes(jobState);
            chipJobStatus.setChipBackgroundColor(
                    ColorStateList.valueOf(ContextCompat.getColor(context, chipColorRes)));
            chipJobStatus.setTextColor(ContextCompat.getColor(context, R.color.white));

            tvSalary.setText(JobPostingRules.formatCompensation(job));

            int slotsNeeded = Math.max(1, job.slotsNeeded);
            StringBuilder metaBuilder = new StringBuilder();
            metaBuilder.append(JobPostingRules.jobTypeToLabel(job.jobType));
            metaBuilder.append(String.format(Locale.US, " • %d/%d slots filled",
                    Math.max(0, job.slotsFilled), slotsNeeded));
            if (AppConstants.JOB_STATE_ACTIVE.equals(jobState)
                    && ScheduleTimeUtil.isDeadlinePassed(job.applicationDeadline, new Date())) {
                metaBuilder.append(" • Deadline passed (hidden from search)");
            }
            tvJobMeta.setText(metaBuilder.toString());

            bindNotice(context, job, jobState);

            tvPostedDate.setText(job.createdAt != null ? DateUtil.getRelativeTime(job.createdAt) : "");

            tvApplicantCount.setText(applicantCount == 1
                    ? "1 applicant"
                    : applicantCount + " applicants");
            tvApplicantCount.setOnClickListener(view -> {
                if (listener != null) listener.onJobClick(job);
            });

            configureActionButtons(jobState);

            itemView.setOnClickListener(view -> {
                if (listener != null) listener.onJobClick(job);
            });
            btnEditJob.setOnClickListener(view -> {
                if (listener != null) listener.onEditClick(job);
            });
            btnPauseJob.setOnClickListener(view -> {
                if (listener != null) listener.onPauseClick(job);
            });
            btnResumeJob.setOnClickListener(view -> {
                if (listener != null) listener.onResumeClick(job);
            });
            btnCloseHiring.setOnClickListener(view -> {
                if (listener != null) listener.onCloseHiringClick(job);
            });
        }

        private void bindNotice(Context context, Job job, String jobState) {
            if (AppConstants.JOB_STATE_REJECTED.equals(jobState)) {
                tvJobNotice.setVisibility(View.VISIBLE);
                tvJobNotice.setTextColor(ContextCompat.getColor(context, R.color.error));
                tvJobNotice.setText(!TextUtils.isEmpty(job.rejectionReason)
                        ? "Rejected: " + job.rejectionReason
                        : "Rejected by admin — tap Edit to revise and resubmit.");
            } else if (AppConstants.JOB_STATE_REMOVED_BY_ADMIN.equals(jobState)) {
                tvJobNotice.setVisibility(View.VISIBLE);
                tvJobNotice.setTextColor(ContextCompat.getColor(context, R.color.error));
                tvJobNotice.setText(!TextUtils.isEmpty(job.removedReason)
                        ? "Removed: " + job.removedReason
                        : "Removed by admin.");
            } else if (job.pendingEdit != null && !job.pendingEdit.isEmpty()) {
                tvJobNotice.setVisibility(View.VISIBLE);
                tvJobNotice.setTextColor(ContextCompat.getColor(context, R.color.primary));
                tvJobNotice.setText("Live edit pending admin approval");
            } else if (!TextUtils.isEmpty(job.editRejectedReason)
                    && (AppConstants.JOB_STATE_ACTIVE.equals(jobState)
                    || AppConstants.JOB_STATE_PAUSED.equals(jobState))) {
                tvJobNotice.setVisibility(View.VISIBLE);
                tvJobNotice.setTextColor(ContextCompat.getColor(context, R.color.warning_banner_text));
                tvJobNotice.setText("Previous edit rejected: " + job.editRejectedReason);
            } else if (job.belowMinimumWageWarning) {
                tvJobNotice.setVisibility(View.VISIBLE);
                tvJobNotice.setTextColor(ContextCompat.getColor(context, R.color.warning_banner_text));
                tvJobNotice.setText("Flagged: below regional minimum wage");
            } else {
                tvJobNotice.setVisibility(View.GONE);
            }
        }

        private void configureActionButtons(String jobState) {
            boolean canEdit = AppConstants.JOB_STATE_DRAFT.equals(jobState)
                    || AppConstants.JOB_STATE_REJECTED.equals(jobState)
                    || AppConstants.JOB_STATE_PENDING_REVIEW.equals(jobState)
                    || AppConstants.JOB_STATE_ACTIVE.equals(jobState)
                    || AppConstants.JOB_STATE_PAUSED.equals(jobState);
            boolean isActive = AppConstants.JOB_STATE_ACTIVE.equals(jobState);
            boolean isPaused = AppConstants.JOB_STATE_PAUSED.equals(jobState);

            btnEditJob.setVisibility(canEdit ? View.VISIBLE : View.GONE);
            btnPauseJob.setVisibility(isActive ? View.VISIBLE : View.GONE);
            btnResumeJob.setVisibility(isPaused ? View.VISIBLE : View.GONE);
            btnCloseHiring.setVisibility((isActive || isPaused) ? View.VISIBLE : View.GONE);
        }

        private static int resolveStateColorRes(String jobState) {
            if (jobState == null) {
                return R.color.text_placeholder;
            }
            switch (jobState) {
                case AppConstants.JOB_STATE_ACTIVE:
                    return R.color.secondary;
                case AppConstants.JOB_STATE_PENDING_REVIEW:
                    return R.color.primary;
                case AppConstants.JOB_STATE_PAUSED:
                    return R.color.stat_pending_text;
                case AppConstants.JOB_STATE_FILLED:
                    return R.color.verified;
                case AppConstants.JOB_STATE_REJECTED:
                case AppConstants.JOB_STATE_REMOVED_BY_ADMIN:
                    return R.color.error;
                case AppConstants.JOB_STATE_DRAFT:
                case AppConstants.JOB_STATE_CLOSED:
                default:
                    return R.color.text_placeholder;
            }
        }
    }
}
