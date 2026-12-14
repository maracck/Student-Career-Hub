package com.example.studentcareerhub.ui.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.service.schedule.ScheduleTimeUtil;
import com.example.studentcareerhub.ui.employer.EmployerPublicProfileActivity;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.MatchingUtil;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class JobAdapter extends RecyclerView.Adapter<JobAdapter.ViewHolder> {

    public interface OnJobClickListener {
        void onJobClick(Job job);
        void onSaveClick(Job job, int position);
    }

    private List<Job> jobs = new ArrayList<>();
    private final Map<String, MatchingUtil.MatchResult> matchResultsByJobId = new HashMap<>();
    private final OnJobClickListener listener;
    private static final Map<String, String> employerNameCache = new HashMap<>();

    public JobAdapter(OnJobClickListener listener) {
        this.listener = listener;
    }

    @NonNull
    public static List<Job> filterVisibleJobsForStudents(
            @Nullable List<Job> rawJobs,
            @NonNull Date referenceTime) {
        List<Job> visible = new ArrayList<>();
        if (rawJobs == null) {
            return visible;
        }
        for (Job job : rawJobs) {
            if (MatchingUtil.isJobOpenForStudents(job, referenceTime)) {
                visible.add(job);
            }
        }
        return visible;
    }

    public void setJobs(List<Job> jobs) {
        this.jobs = filterVisibleJobsForStudents(jobs, new Date());
        notifyDataSetChanged();
    }

    public void setMatchResults(@Nullable Map<String, MatchingUtil.MatchResult> matchResults) {
        matchResultsByJobId.clear();
        if (matchResults != null) {
            matchResultsByJobId.putAll(matchResults);
        }
        notifyDataSetChanged();
    }

    public void updateJob(int position, Job job) {
        if (position >= 0 && position < jobs.size()) {
            jobs.set(position, job);
            notifyItemChanged(position);
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_job_card, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Job job = jobs.get(position);
        MatchingUtil.MatchResult matchResult = job.jobId != null
                ? matchResultsByJobId.get(job.jobId)
                : null;
        holder.bind(job, matchResult, listener, position);
    }

    @Override
    public int getItemCount() {
        return jobs.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvTitle, tvEmployer, tvSalary, tvCategory, tvLocation, tvPostedDate;
        TextView tvMatchIndicator, tvMatchReason;
        View layoutEmployerRow;
        ImageView ivVerifiedBadge;
        ImageButton btnSave;
        ChipGroup chipGroup;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvJobTitle);
            tvEmployer = itemView.findViewById(R.id.tvEmployerName);
            tvSalary = itemView.findViewById(R.id.tvSalary);
            tvCategory = itemView.findViewById(R.id.tvCategory);
            tvLocation = itemView.findViewById(R.id.tvLocation);
            tvPostedDate = itemView.findViewById(R.id.tvPostedDate);
            tvMatchIndicator = itemView.findViewById(R.id.tvMatchIndicator);
            tvMatchReason = itemView.findViewById(R.id.tvMatchReason);
            layoutEmployerRow = itemView.findViewById(R.id.layoutEmployerRow);
            ivVerifiedBadge = itemView.findViewById(R.id.ivVerifiedBadge);
            btnSave = itemView.findViewById(R.id.btnSave);
            chipGroup = itemView.findViewById(R.id.chipGroupTags);
        }

        void bind(
                Job job,
                @Nullable MatchingUtil.MatchResult matchResult,
                OnJobClickListener listener,
                int position) {
            Context context = itemView.getContext();
            tvTitle.setText(job.title);
            bindEmployerName(job);

            if (job.employerId != null && !job.employerId.trim().isEmpty()) {
                layoutEmployerRow.setClickable(true);
                layoutEmployerRow.setOnClickListener(v ->
                        EmployerPublicProfileActivity.start(context, job.employerId.trim()));
            } else {
                layoutEmployerRow.setClickable(false);
                layoutEmployerRow.setOnClickListener(null);
            }

            tvSalary.setText(formatCompensation(job));

            if (job.category != null && !job.category.trim().isEmpty()) {
                tvCategory.setText(job.category.trim());
                tvCategory.setVisibility(View.VISIBLE);
            } else {
                tvCategory.setVisibility(View.GONE);
            }

            bindMatchIndicator(context, matchResult);

            tvLocation.setText(formatLocation(job.location));
            ivVerifiedBadge.setVisibility(job.isVerified ? View.VISIBLE : View.GONE);

            btnSave.setImageResource(job.isSaved
                    ? R.drawable.ic_star_filled
                    : R.drawable.ic_star_outline);
            btnSave.setColorFilter(ContextCompat.getColor(context,
                    job.isSaved ? R.color.primary : R.color.text_secondary));

            bindScheduleChips(job);

            tvPostedDate.setText(job.createdAt != null ? DateUtil.getRelativeTime(job.createdAt) : "");

            itemView.setOnClickListener(v -> {
                if (listener != null) listener.onJobClick(job);
            });
            btnSave.setOnClickListener(v -> {
                if (listener != null) listener.onSaveClick(job, position);
            });
        }

        private void bindMatchIndicator(
                @NonNull Context context,
                @Nullable MatchingUtil.MatchResult matchResult) {
            if (matchResult == null) {
                tvMatchIndicator.setVisibility(View.GONE);
                tvMatchReason.setVisibility(View.GONE);
                return;
            }
            tvMatchIndicator.setVisibility(View.VISIBLE);
            tvMatchIndicator.setText(matchResult.badgeLabel);

            int badgeTextColor;
            int reasonTextColor;
            switch (matchResult.level) {
                case GREAT_MATCH:
                case GOOD_MATCH:
                    badgeTextColor = ContextCompat.getColor(context, R.color.secondary_dark);
                    reasonTextColor = ContextCompat.getColor(context, R.color.secondary_dark);
                    break;
                case CONFLICT:
                case INELIGIBLE:
                    badgeTextColor = ContextCompat.getColor(context, R.color.error);
                    reasonTextColor = ContextCompat.getColor(context, R.color.error);
                    break;
                case FAIR_MATCH:
                    badgeTextColor = ContextCompat.getColor(context, R.color.primary_dark);
                    reasonTextColor = ContextCompat.getColor(context, R.color.text_secondary);
                    break;
                default:
                    badgeTextColor = ContextCompat.getColor(context, R.color.text_secondary);
                    reasonTextColor = ContextCompat.getColor(context, R.color.text_secondary);
                    break;
            }
            tvMatchIndicator.setTextColor(badgeTextColor);

            if (!ScheduleTimeUtil.isBlank(matchResult.summaryReason)) {
                tvMatchReason.setText(matchResult.summaryReason);
                tvMatchReason.setTextColor(reasonTextColor);
                tvMatchReason.setVisibility(View.VISIBLE);
            } else {
                tvMatchReason.setVisibility(View.GONE);
            }
        }

        private void bindScheduleChips(@NonNull Job job) {
            chipGroup.removeAllViews();
            List<String> scheduleTags = new ArrayList<>();
            for (String tag : job.getScheduleList()) {
                String trimmed = tag.trim();
                if (!trimmed.isEmpty()) scheduleTags.add(trimmed);
            }

            if (scheduleTags.isEmpty()) {
                Set<String> workDays = ScheduleTimeUtil.normalizeDays(job.workDays);
                if (!workDays.isEmpty()) {
                    String daysLabel = ScheduleTimeUtil.joinDays(workDays);
                    String timeRange = ScheduleTimeUtil.formatDisplayRange(job.startTime, job.endTime);
                    addScheduleChip(!timeRange.isEmpty() ? daysLabel + " · " + timeRange : daysLabel);
                }
                return;
            }

            if (scheduleTags.size() >= 8) {
                addScheduleChip("All days");
            } else if (scheduleTags.size() > 2) {
                addScheduleChip(scheduleTags.get(0));
                addScheduleChip(scheduleTags.get(1));
                addScheduleChip("+" + (scheduleTags.size() - 2) + " more");
            } else {
                for (String tag : scheduleTags) {
                    addScheduleChip(tag);
                }
            }
        }

        @NonNull
        private String formatCompensation(@NonNull Job job) {
            double amount = job.payAmount > 0 ? job.payAmount : job.salary;
            if (amount <= 0) {
                return AppConstants.JOB_TYPE_OJT.equals(job.jobType) ? "OJT / Unpaid" : "Unpaid";
            }
            NumberFormat numberFormat = NumberFormat.getInstance(new Locale("en", "PH"));
            String suffix = "/day";
            if (AppConstants.PAY_TYPE_HOURLY.equals(job.payType)) {
                suffix = "/hr";
            } else if (AppConstants.PAY_TYPE_MONTHLY.equals(job.payType)) {
                suffix = "/mo";
            }
            return "₱" + numberFormat.format(amount) + suffix;
        }

        private void bindEmployerName(Job job) {
            if (job.employerName != null && !job.employerName.trim().isEmpty()) {
                tvEmployer.setText(job.employerName.trim());
                tvEmployer.setVisibility(View.VISIBLE);
                return;
            }
            if (job.employerId != null && !job.employerId.isEmpty()) {
                String cached = employerNameCache.get(job.employerId);
                if (cached != null) {
                    job.employerName = cached;
                    tvEmployer.setText(cached);
                    tvEmployer.setVisibility(cached.isEmpty() ? View.GONE : View.VISIBLE);
                    return;
                }
                tvEmployer.setText("View Employer Profile");
                tvEmployer.setVisibility(View.VISIBLE);
                String employerId = job.employerId;
                FirestoreHelper.getInstance().employersCol().document(employerId).get()
                        .addOnSuccessListener(doc -> {
                            Employer employer = FirestoreHelper.safeToObject(doc, Employer.class);
                            String name = employer != null ? employer.getEffectiveCompanyName() : "";
                            employerNameCache.put(employerId, name);
                            if (tvEmployer.isAttachedToWindow() && !name.isEmpty() && employerId.equals(job.employerId)) {
                                job.employerName = name;
                                tvEmployer.setText(name);
                                tvEmployer.setVisibility(View.VISIBLE);
                            }
                        });
            } else {
                tvEmployer.setVisibility(View.GONE);
            }
        }

        private void addScheduleChip(String text) {
            Chip scheduleChip = new Chip(itemView.getContext());
            scheduleChip.setText(text);
            scheduleChip.setClickable(false);
            scheduleChip.setCheckable(false);
            scheduleChip.setEnsureMinTouchTargetSize(false);
            chipGroup.addView(scheduleChip);
        }

        private String formatLocation(String raw) {
            if (raw == null) return "";
            String cleaned = raw.trim().replaceFirst("^[A-Z0-9]{4,8}\\+[A-Z0-9]{2,3}\\s*,?\\s*", "");
            return cleaned.isEmpty() ? raw.trim() : cleaned;
        }
    }
}
