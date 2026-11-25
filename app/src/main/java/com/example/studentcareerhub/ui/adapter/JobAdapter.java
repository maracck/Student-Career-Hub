package com.example.studentcareerhub.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.util.DateUtil;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class JobAdapter extends RecyclerView.Adapter<JobAdapter.ViewHolder> {

    public interface OnJobClickListener {
        void onJobClick(Job job);
        void onSaveClick(Job job, int position);
    }

    private List<Job> jobs = new ArrayList<>();
    private final OnJobClickListener listener;

    public JobAdapter(OnJobClickListener listener) {
        this.listener = listener;
    }

    public void setJobs(List<Job> jobs) {
        this.jobs = jobs != null ? jobs : new ArrayList<>();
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
        holder.bind(job, listener, position);
    }

    @Override
    public int getItemCount() {
        return jobs.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvTitle, tvEmployer, tvSalary, tvLocation, tvPostedDate;
        ImageView ivVerifiedBadge;
        ImageButton btnSave;
        ChipGroup chipGroup;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTitle = itemView.findViewById(R.id.tvJobTitle);
            tvEmployer = itemView.findViewById(R.id.tvEmployerName);
            tvSalary = itemView.findViewById(R.id.tvSalary);
            tvLocation = itemView.findViewById(R.id.tvLocation);
            tvPostedDate = itemView.findViewById(R.id.tvPostedDate);
            ivVerifiedBadge = itemView.findViewById(R.id.ivVerifiedBadge);
            btnSave = itemView.findViewById(R.id.btnSave);
            chipGroup = itemView.findViewById(R.id.chipGroupTags);
        }

        void bind(Job job, OnJobClickListener listener, int position) {
            tvTitle.setText(job.title);
            tvEmployer.setText(job.employerName);

            NumberFormat nf = NumberFormat.getInstance(new Locale("en", "PH"));
            tvSalary.setText("₱" + nf.format(job.salary) + "/day");

            tvLocation.setText(job.location != null ? job.location : "");

            ivVerifiedBadge.setVisibility(job.isVerified ? View.VISIBLE : View.GONE);

            btnSave.setImageResource(job.isSaved
                    ? android.R.drawable.btn_star_big_on
                    : android.R.drawable.btn_star_big_off);

            chipGroup.removeAllViews();
            if (job.category != null && !job.category.isEmpty()) {
                Chip categoryChip = new Chip(itemView.getContext());
                categoryChip.setText(job.category);
                categoryChip.setClickable(false);
                categoryChip.setCheckable(false);
                chipGroup.addView(categoryChip);
            }
            for (String tag : job.getScheduleList()) {
                String trimmed = tag.trim();
                if (!trimmed.isEmpty()) {
                    Chip scheduleChip = new Chip(itemView.getContext());
                    scheduleChip.setText(trimmed);
                    scheduleChip.setClickable(false);
                    scheduleChip.setCheckable(false);
                    chipGroup.addView(scheduleChip);
                }
            }

            tvPostedDate.setText(job.createdAt != null ? DateUtil.getRelativeTime(job.createdAt) : "");

            itemView.setOnClickListener(v -> {
                if (listener != null) listener.onJobClick(job);
            });
            btnSave.setOnClickListener(v -> {
                if (listener != null) listener.onSaveClick(job, position);
            });
        }
    }
}
