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
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.employer.actions.ApplicantActionRegistry;
import com.example.studentcareerhub.util.DateUtil;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Frozen Stage 0 adapter for employer applicant lists.
 * Action buttons are populated exclusively via {@link ApplicantActionRegistry}.
 */
public class ApplicantAdapter extends RecyclerView.Adapter<ApplicantAdapter.ViewHolder> {

    public interface OnApplicantInteractionListener {
        void onApplicantSelected(@NonNull Application application);
    }

    private List<Application> applicants = new ArrayList<>();
    private final Map<String, String> studentNames = new HashMap<>();
    private final OnApplicantInteractionListener listener;

    public ApplicantAdapter(OnApplicantInteractionListener listener) {
        this.listener = listener;
    }

    public void setApplicants(List<Application> applicants) {
        this.applicants = applicants != null ? applicants : new ArrayList<>();
        notifyDataSetChanged();
    }

    public void setStudentName(String studentId, String name) {
        if (studentId != null && name != null) {
            studentNames.put(studentId, name);
            notifyDataSetChanged();
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_applicant, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Application application = applicants.get(position);
        String name = application.studentId != null ? studentNames.get(application.studentId) : null;
        holder.bind(application, name, listener);
    }

    @Override
    public int getItemCount() {
        return applicants.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvStudentName;
        final Chip chipStatus;
        final TextView tvAppliedDate;
        final TextView tvInterviewDate;
        final ChipGroup cgActionButtons;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvStudentName = itemView.findViewById(R.id.tvStudentName);
            chipStatus = itemView.findViewById(R.id.chipStatus);
            tvAppliedDate = itemView.findViewById(R.id.tvAppliedDate);
            tvInterviewDate = itemView.findViewById(R.id.tvInterviewDate);
            cgActionButtons = itemView.findViewById(R.id.cgActionButtons);
        }

        void bind(
                Application application,
                String resolvedName,
                OnApplicantInteractionListener listener) {
            if (resolvedName != null && !resolvedName.trim().isEmpty()) {
                tvStudentName.setText(resolvedName);
            } else {
                tvStudentName.setText(application.studentId != null
                        ? "Applicant " + application.studentId.substring(0, Math.min(6, application.studentId.length())) + "…"
                        : "Applicant");
            }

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

            cgActionButtons.removeAllViews();
            List<ApplicationActionHandler> availableHandlers =
                    ApplicantActionRegistry.getAvailableHandlers(application);
            if (availableHandlers.isEmpty()) {
                cgActionButtons.setVisibility(View.GONE);
            } else {
                cgActionButtons.setVisibility(View.VISIBLE);
                for (ApplicationActionHandler handler : availableHandlers) {
                    MaterialButton actionButton = new MaterialButton(
                            itemView.getContext(),
                            null,
                            com.google.android.material.R.attr.materialButtonOutlinedStyle);
                    actionButton.setText(handler.label());
                    actionButton.setTextSize(12f);
                    actionButton.setMinHeight(0);
                    actionButton.setMinimumHeight(0);
                    actionButton.setOnClickListener(v -> handler.perform(itemView.getContext(), application));
                    cgActionButtons.addView(actionButton);
                }
            }

            itemView.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onApplicantSelected(application);
                }
            });
        }

        private int statusColor(View view, String status) {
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
                case AppConstants.STATUS_OFFER_RESCINDED:
                case AppConstants.STATUS_HIRE_CANCELLED:
                    return ContextCompat.getColor(view.getContext(), R.color.error);
                default:
                    return ContextCompat.getColor(view.getContext(), R.color.text_placeholder);
            }
        }
    }
}
