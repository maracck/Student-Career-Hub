package com.example.studentcareerhub.ui.admin;

import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.databinding.ItemAdminJobBinding;
import com.example.studentcareerhub.util.DateUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * RecyclerView adapter for Admin job approvals, live edit requests, and active job moderation.
 */
public class AdminJobAdapter extends RecyclerView.Adapter<AdminJobAdapter.ViewHolder> {

    public interface OnJobClickListener {
        void onJobClick(@NonNull Job job);
    }

    private final List<Job> items = new ArrayList<>();
    private final OnJobClickListener listener;

    public AdminJobAdapter(@NonNull OnJobClickListener listener) {
        this.listener = listener;
    }

    public void setItems(@Nullable List<Job> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemAdminJobBinding binding = ItemAdminJobBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(items.get(position));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    class ViewHolder extends RecyclerView.ViewHolder {
        private final ItemAdminJobBinding binding;

        ViewHolder(@NonNull ItemAdminJobBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(@NonNull Job job) {
            binding.tvJobTitle.setText(!TextUtils.isEmpty(job.title) ? job.title : "Untitled Job");
            binding.tvEmployerName.setText(!TextUtils.isEmpty(job.employerName)
                    ? job.employerName : "Employer (" + job.employerId + ")");

            double effectivePay = job.payAmount > 0 ? job.payAmount : job.salary;
            String payLabel = AppConstants.JOB_TYPE_OJT.equals(job.jobType) && effectivePay <= 0
                    ? "OJT / Unpaid or Allowance"
                    : String.format(Locale.US, "₱%.0f %s", effectivePay,
                    !TextUtils.isEmpty(job.payType) ? job.payType : "");
            String typeLabel = !TextUtils.isEmpty(job.jobType) ? job.jobType : "JOB";
            String regionLabel = !TextUtils.isEmpty(job.region) ? job.region : AppConstants.DEFAULT_REGION;
            binding.tvPayAndType.setText(typeLabel + " • " + payLabel + " • " + regionLabel);

            boolean hasPendingEdit = job.pendingEdit != null && !job.pendingEdit.isEmpty();
            String stateLabel = hasPendingEdit
                    ? "Edit Pending"
                    : formatJobState(job.jobState);
            binding.chipJobState.setText(stateLabel);

            int textColor;
            int bgColor = ContextCompat.getColor(itemView.getContext(), R.color.primary_light);
            if (hasPendingEdit || AppConstants.JOB_STATE_PENDING_REVIEW.equals(job.jobState)) {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.primary);
            } else if (AppConstants.JOB_STATE_ACTIVE.equals(job.jobState)) {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.secondary_dark);
            } else if (AppConstants.JOB_STATE_REMOVED_BY_ADMIN.equals(job.jobState)
                    || AppConstants.JOB_STATE_REJECTED.equals(job.jobState)) {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.error);
            } else {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.text_secondary);
                bgColor = ContextCompat.getColor(itemView.getContext(), R.color.background);
            }
            binding.chipJobState.setTextColor(textColor);
            binding.chipJobState.setChipBackgroundColor(ColorStateList.valueOf(bgColor));

            Job effectiveJob = hasPendingEdit
                    ? AdminJobComplianceHelper.applyPendingEditToCopy(job, job.pendingEdit)
                    : job;
            AdminJobComplianceHelper.ComplianceReport compliance =
                    AdminJobComplianceHelper.evaluateJobCompliance(effectiveJob);

            List<String> flags = new ArrayList<>();
            if (hasPendingEdit) flags.add("LIVE EDIT REQUEST");
            if (compliance.belowMinimumWageWarning) flags.add("Below Regional Min Wage");
            if (!compliance.feeOrDepositFlags.isEmpty()) flags.add("Fee/Deposit Keyword");
            if (!compliance.misleadingWordingFlags.isEmpty()) flags.add("Misleading Wording");
            if (compliance.minorSafeguardViolation) flags.add("Minor Limit Issue");
            if (compliance.spesDurationViolation) flags.add("SPES Duration Issue");
            if (!compliance.missingRequiredFields.isEmpty()) flags.add("Missing Fields");

            if (!flags.isEmpty()) {
                binding.tvComplianceBadges.setVisibility(View.VISIBLE);
                binding.tvComplianceBadges.setText(String.join(" • ", flags));
            } else {
                binding.tvComplianceBadges.setVisibility(View.GONE);
            }

            if (hasPendingEdit && job.pendingEditSubmittedAt != null) {
                binding.tvSubmittedAt.setText(
                        "Edit submitted " + DateUtil.getRelativeTime(job.pendingEditSubmittedAt));
            } else if (job.createdAt != null) {
                binding.tvSubmittedAt.setText("Created " + DateUtil.getRelativeTime(job.createdAt));
            } else {
                binding.tvSubmittedAt.setText("");
            }

            binding.getRoot().setOnClickListener(v -> listener.onJobClick(job));
        }

        private String formatJobState(@Nullable String state) {
            if (state == null) return "Unknown";
            switch (state) {
                case AppConstants.JOB_STATE_PENDING_REVIEW: return "Pending Review";
                case AppConstants.JOB_STATE_ACTIVE: return "Active";
                case AppConstants.JOB_STATE_PAUSED: return "Paused";
                case AppConstants.JOB_STATE_FILLED: return "Filled";
                case AppConstants.JOB_STATE_CLOSED: return "Closed";
                case AppConstants.JOB_STATE_REMOVED_BY_ADMIN: return "Removed";
                case AppConstants.JOB_STATE_REJECTED: return "Rejected";
                case AppConstants.JOB_STATE_DRAFT: return "Draft";
                default: return state;
            }
        }
    }
}
