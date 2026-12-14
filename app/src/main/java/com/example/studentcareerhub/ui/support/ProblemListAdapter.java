package com.example.studentcareerhub.ui.support;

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
import com.example.studentcareerhub.databinding.ItemProblemSummaryBinding;
import com.example.studentcareerhub.util.DateUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared adapter for listing problem and support threads in both {@link HelpActivity}
 * (reporter view) and {@link AdminProblemInboxFragment} (admin inbox view with quick actions).
 */
public class ProblemListAdapter extends RecyclerView.Adapter<ProblemListAdapter.ProblemViewHolder> {

    public interface OnProblemInteractionListener {
        void onProblemClicked(@NonNull ProblemThreadItem problem);

        default void onQuickMarkInReview(@NonNull ProblemThreadItem problem) {}

        default void onQuickResolve(@NonNull ProblemThreadItem problem) {}

        default void onOpenAppealDecision(@NonNull ProblemThreadItem problem) {}
    }

    private final List<ProblemThreadItem> problems = new ArrayList<>();
    private final boolean adminMode;
    private final OnProblemInteractionListener listener;

    public ProblemListAdapter(boolean adminMode, @NonNull OnProblemInteractionListener listener) {
        this.adminMode = adminMode;
        this.listener = listener;
    }

    public void setProblems(@NonNull List<ProblemThreadItem> newProblems) {
        problems.clear();
        problems.addAll(newProblems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ProblemViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemProblemSummaryBinding binding = ItemProblemSummaryBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ProblemViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ProblemViewHolder holder, int position) {
        holder.bind(problems.get(position));
    }

    @Override
    public int getItemCount() {
        return problems.size();
    }

    class ProblemViewHolder extends RecyclerView.ViewHolder {

        private final ItemProblemSummaryBinding binding;

        ProblemViewHolder(@NonNull ItemProblemSummaryBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(@NonNull ProblemThreadItem problem) {
            String category = !TextUtils.isEmpty(problem.category) ? problem.category : "Support Thread";
            binding.tvCategory.setText(category);

            boolean isAppeal = ProblemSupportHelper.isSuspensionAppeal(category);
            binding.tvAppealBadge.setVisibility(isAppeal ? View.VISIBLE : View.GONE);

            String status = !TextUtils.isEmpty(problem.status)
                    ? problem.status
                    : AppConstants.TICKET_STATUS_OPEN;
            binding.chipStatus.setText(ProblemSupportHelper.getStatusDisplayLabel(status));
            bindStatusChipColors(status);

            if (adminMode) {
                String reporterLabel = !TextUtils.isEmpty(problem.reporterName)
                        ? problem.reporterName
                        : (!TextUtils.isEmpty(problem.reporterId) ? problem.reporterId : "Unknown user");
                String roleLabel = !TextUtils.isEmpty(problem.reporterRole)
                        ? problem.reporterRole
                        : "USER";
                binding.tvReporterAndRole.setText(reporterLabel + " · " + roleLabel);
                binding.tvReporterAndRole.setVisibility(View.VISIBLE);
            } else {
                binding.tvReporterAndRole.setVisibility(View.GONE);
            }

            binding.tvContextInfo.setText(buildContextSummary(problem));

            if (!TextUtils.isEmpty(problem.assignedAdminName)) {
                binding.tvAssignedAdmin.setText("Assigned: " + problem.assignedAdminName);
                binding.tvAssignedAdmin.setVisibility(View.VISIBLE);
            } else {
                binding.tvAssignedAdmin.setVisibility(View.GONE);
            }

            String previewText = buildPreviewLine(problem);
            if (!TextUtils.isEmpty(previewText)) {
                binding.tvPreview.setText(previewText);
                binding.tvPreview.setVisibility(View.VISIBLE);
            } else {
                binding.tvPreview.setVisibility(View.GONE);
            }

            java.util.Date timestamp = problem.getSortTimestamp();
            binding.tvTimestamp.setText(timestamp != null
                    ? "Updated " + DateUtil.getRelativeTime(timestamp)
                    : "Just created");

            binding.getRoot().setOnClickListener(v -> listener.onProblemClicked(problem));

            if (adminMode) {
                boolean isOpen = AppConstants.TICKET_STATUS_OPEN.equals(status);
                boolean isResolved = AppConstants.TICKET_STATUS_RESOLVED.equals(status);
                boolean showQuickBar = !isResolved || isAppeal;
                binding.layoutAdminQuickActions.setVisibility(showQuickBar ? View.VISIBLE : View.GONE);
                binding.btnQuickReview.setVisibility(isOpen ? View.VISIBLE : View.GONE);
                binding.btnQuickResolve.setVisibility(!isResolved ? View.VISIBLE : View.GONE);
                binding.btnQuickAppealDecision.setVisibility(isAppeal ? View.VISIBLE : View.GONE);

                binding.btnQuickReview.setOnClickListener(v -> listener.onQuickMarkInReview(problem));
                binding.btnQuickResolve.setOnClickListener(v -> listener.onQuickResolve(problem));
                binding.btnQuickAppealDecision.setOnClickListener(v -> listener.onOpenAppealDecision(problem));
            } else {
                binding.layoutAdminQuickActions.setVisibility(View.GONE);
            }
        }

        private void bindStatusChipColors(@NonNull String status) {
            int bgColorRes;
            int textColorRes;
            if (AppConstants.TICKET_STATUS_RESOLVED.equals(status)) {
                bgColorRes = R.color.secondary_dark;
                textColorRes = R.color.white;
            } else if (AppConstants.TICKET_STATUS_IN_REVIEW.equals(status)) {
                bgColorRes = R.color.primary_light;
                textColorRes = R.color.primary_dark;
            } else {
                bgColorRes = R.color.primary;
                textColorRes = R.color.white;
            }
            binding.chipStatus.setChipBackgroundColor(ColorStateList.valueOf(
                    ContextCompat.getColor(binding.getRoot().getContext(), bgColorRes)));
            binding.chipStatus.setTextColor(
                    ContextCompat.getColor(binding.getRoot().getContext(), textColorRes));
        }

        @NonNull
        private String buildContextSummary(@NonNull ProblemThreadItem problem) {
            List<String> parts = new ArrayList<>();
            if (!TextUtils.isEmpty(problem.jobTitle)) {
                parts.add("Job: " + problem.jobTitle);
            } else if (!TextUtils.isEmpty(problem.jobId)) {
                parts.add("Job #" + problem.jobId);
            }
            if (!TextUtils.isEmpty(problem.counterpartyName)) {
                parts.add("With: " + problem.counterpartyName);
            }
            if (!TextUtils.isEmpty(problem.applicationStatusSnapshot)) {
                parts.add("Status: " + AppConstants.getStudentStatusLabel(problem.applicationStatusSnapshot));
            }
            if (parts.isEmpty() && !TextUtils.isEmpty(problem.applicationId)) {
                parts.add("Application #" + problem.applicationId);
            }
            if (parts.isEmpty()) {
                return ProblemSupportHelper.isSuspensionAppeal(problem.category)
                        ? "Account Suspension Appeal"
                        : "General Support Thread";
            }
            return TextUtils.join(" · ", parts);
        }

        @Nullable
        private String buildPreviewLine(@NonNull ProblemThreadItem problem) {
            if (AppConstants.TICKET_STATUS_RESOLVED.equals(problem.status)
                    && !TextUtils.isEmpty(problem.resolutionNote)) {
                return "Resolution: " + problem.resolutionNote;
            }
            return problem.latestMessagePreview;
        }
    }
}
