package com.example.studentcareerhub.ui.adapter;

import android.content.res.ColorStateList;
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
import com.example.studentcareerhub.util.DateUtil;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class EmployerJobAdapter extends RecyclerView.Adapter<EmployerJobAdapter.ViewHolder> {

    public interface OnEmployerJobListener {
        void onJobClick(Job job);
        void onEditClick(Job job);
        void onCloseClick(Job job);
        void onReopenClick(Job job);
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
        int count = 0;
        if (job.jobId != null && applicantCounts.containsKey(job.jobId)) {
            Integer value = applicantCounts.get(job.jobId);
            if (value != null) {
                count = value;
            }
        }
        holder.bind(job, count, listener);
    }

    @Override
    public int getItemCount() {
        return jobs.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvJobTitle;
        Chip chipJobStatus;
        TextView tvSalary;
        TextView tvPostedDate;
        TextView tvApplicantCount;
        MaterialButton btnEditJob;
        MaterialButton btnCloseJob;
        MaterialButton btnReopenJob;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvJobTitle = itemView.findViewById(R.id.tvJobTitle);
            chipJobStatus = itemView.findViewById(R.id.chipJobStatus);
            tvSalary = itemView.findViewById(R.id.tvSalary);
            tvPostedDate = itemView.findViewById(R.id.tvPostedDate);
            tvApplicantCount = itemView.findViewById(R.id.tvApplicantCount);
            btnEditJob = itemView.findViewById(R.id.btnEditJob);
            btnCloseJob = itemView.findViewById(R.id.btnCloseJob);
            btnReopenJob = itemView.findViewById(R.id.btnReopenJob);
        }

        void bind(Job job, int applicantCount, OnEmployerJobListener listener) {
            tvJobTitle.setText(job.title != null ? job.title : "");

            boolean isClosed = AppConstants.JOB_CLOSED.equals(job.status);
            chipJobStatus.setText(isClosed ? AppConstants.JOB_CLOSED : AppConstants.JOB_ACTIVE);
            int chipColor = ContextCompat.getColor(itemView.getContext(),
                    isClosed ? R.color.text_placeholder : R.color.secondary);
            chipJobStatus.setChipBackgroundColor(ColorStateList.valueOf(chipColor));
            chipJobStatus.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.white));

            NumberFormat nf = NumberFormat.getInstance(new Locale("en", "PH"));
            tvSalary.setText(job.salary <= 0 ? "Unpaid" : "₱" + nf.format(job.salary) + "/day");

            tvPostedDate.setText(job.createdAt != null ? DateUtil.getRelativeTime(job.createdAt) : "");

            tvApplicantCount.setText(applicantCount == 1
                    ? "1 applicant"
                    : applicantCount + " applicants");
            tvApplicantCount.setOnClickListener(v -> {
                if (listener != null) listener.onJobClick(job);
            });

            btnCloseJob.setVisibility(isClosed ? View.GONE : View.VISIBLE);
            btnReopenJob.setVisibility(isClosed ? View.VISIBLE : View.GONE);

            itemView.setOnClickListener(v -> {
                if (listener != null) listener.onJobClick(job);
            });
            btnEditJob.setOnClickListener(v -> {
                if (listener != null) listener.onEditClick(job);
            });
            btnCloseJob.setOnClickListener(v -> {
                if (listener != null) listener.onCloseClick(job);
            });
            btnReopenJob.setOnClickListener(v -> {
                if (listener != null) listener.onReopenClick(job);
            });
        }
    }
}
