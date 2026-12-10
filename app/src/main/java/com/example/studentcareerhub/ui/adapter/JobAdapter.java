package com.example.studentcareerhub.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class JobAdapter extends RecyclerView.Adapter<JobAdapter.ViewHolder> {

    public interface OnJobClickListener {
        void onJobClick(Job job);
        void onSaveClick(Job job, int position);
    }

    private List<Job> jobs = new ArrayList<>();
    private final OnJobClickListener listener;
    private static final Map<String, String> employerNameCache = new HashMap<>();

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
        TextView tvTitle, tvEmployer, tvSalary, tvCategory, tvLocation, tvPostedDate;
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
            ivVerifiedBadge = itemView.findViewById(R.id.ivVerifiedBadge);
            btnSave = itemView.findViewById(R.id.btnSave);
            chipGroup = itemView.findViewById(R.id.chipGroupTags);
        }

        void bind(Job job, OnJobClickListener listener, int position) {
            tvTitle.setText(job.title);
            bindEmployerName(job);

            NumberFormat nf = NumberFormat.getInstance(new Locale("en", "PH"));
            tvSalary.setText(job.salary <= 0 ? "Unpaid" : "₱" + nf.format(job.salary) + "/day");

            if (job.category != null && !job.category.trim().isEmpty()) {
                tvCategory.setText(job.category.trim());
                tvCategory.setVisibility(View.VISIBLE);
            } else {
                tvCategory.setVisibility(View.GONE);
            }

            tvLocation.setText(formatLocation(job.location));

            ivVerifiedBadge.setVisibility(job.isVerified ? View.VISIBLE : View.GONE);

            btnSave.setImageResource(job.isSaved
                    ? R.drawable.ic_star_filled
                    : R.drawable.ic_star_outline);
            btnSave.setColorFilter(ContextCompat.getColor(itemView.getContext(),
                    job.isSaved ? R.color.primary : R.color.text_secondary));

            chipGroup.removeAllViews();
            List<String> scheduleTags = new ArrayList<>();
            for (String tag : job.getScheduleList()) {
                String trimmed = tag.trim();
                if (!trimmed.isEmpty()) scheduleTags.add(trimmed);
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

            tvPostedDate.setText(job.createdAt != null ? DateUtil.getRelativeTime(job.createdAt) : "");

            itemView.setOnClickListener(v -> {
                if (listener != null) listener.onJobClick(job);
            });
            btnSave.setOnClickListener(v -> {
                if (listener != null) listener.onSaveClick(job, position);
            });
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
                tvEmployer.setText("");
                tvEmployer.setVisibility(View.GONE);
                String empId = job.employerId;
                FirestoreHelper.getInstance().employersCol().document(empId).get()
                        .addOnSuccessListener(doc -> {
                            String biz = doc.getString("businessName");
                            String name = (biz != null && !biz.trim().isEmpty()) ? biz.trim() : "";
                            employerNameCache.put(empId, name);
                            if (!name.isEmpty() && empId.equals(job.employerId)) {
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
