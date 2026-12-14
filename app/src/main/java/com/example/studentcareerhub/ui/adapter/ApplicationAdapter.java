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
        TextView tvJobTitle;
        TextView tvEmployerName;
        Chip chipStatus;
        TextView tvAppliedDate;
        TextView tvInterviewDate;
        MaterialButton btnWithdraw;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvJobTitle = itemView.findViewById(R.id.tvJobTitle);
            tvEmployerName = itemView.findViewById(R.id.tvEmployerName);
            chipStatus = itemView.findViewById(R.id.chipStatus);
            tvAppliedDate = itemView.findViewById(R.id.tvAppliedDate);
            tvInterviewDate = itemView.findViewById(R.id.tvInterviewDate);
            btnWithdraw = itemView.findViewById(R.id.btnWithdraw);
        }

        void bind(Application app, OnApplicationListener listener) {
            tvJobTitle.setText(app.jobTitle != null ? app.jobTitle : "");
            tvEmployerName.setText(app.employerName != null ? app.employerName : "");

            // Status chip
            String status = app.status != null ? app.status : AppConstants.STATUS_PENDING;
            chipStatus.setText(statusLabel(status));
            int chipColor = statusColor(itemView, status);
            chipStatus.setChipBackgroundColor(ColorStateList.valueOf(chipColor));
            chipStatus.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.white));

            // Applied date
            if (app.appliedAt != null) {
                tvAppliedDate.setText("Applied " + DateUtil.getRelativeTime(app.appliedAt));
                tvAppliedDate.setVisibility(View.VISIBLE);
            } else {
                tvAppliedDate.setVisibility(View.GONE);
            }

            // Interview date (only shown for ACCEPTED)
            if (AppConstants.STATUS_ACCEPTED.equals(status) && app.interviewDate != null) {
                SimpleDateFormat sdf = new SimpleDateFormat("MMM d, yyyy h:mm a", Locale.getDefault());
                tvInterviewDate.setText("Interview: " + sdf.format(app.interviewDate));
                tvInterviewDate.setVisibility(View.VISIBLE);
            } else {
                tvInterviewDate.setVisibility(View.GONE);
            }

            // Withdraw button — only for PENDING
            boolean canWithdraw = AppConstants.STATUS_PENDING.equals(status);
            btnWithdraw.setVisibility(canWithdraw ? View.VISIBLE : View.GONE);
            btnWithdraw.setOnClickListener(v -> {
                if (listener != null) listener.onWithdrawClick(app);
            });

            itemView.setOnClickListener(v -> {
                if (app.applicationId != null && !app.applicationId.trim().isEmpty()) {
                    com.example.studentcareerhub.ui.student.ApplicationDetailActivity.start(
                            itemView.getContext(), app.applicationId);
                } else if (app.jobId != null && !app.jobId.trim().isEmpty()) {
                    android.content.Intent intent = new android.content.Intent(
                            itemView.getContext(),
                            com.example.studentcareerhub.ui.student.JobDetailActivity.class);
                    intent.putExtra(
                            com.example.studentcareerhub.ui.student.JobDetailActivity.EXTRA_JOB_ID,
                            app.jobId);
                    itemView.getContext().startActivity(intent);
                }
            });
        }

        private String statusLabel(String status) {
            switch (status) {
                case AppConstants.STATUS_PENDING:  return "Pending";
                case AppConstants.STATUS_VIEWED:   return "Viewed";
                case AppConstants.STATUS_ACCEPTED: return "Interview";
                case AppConstants.STATUS_REJECTED: return "Rejected";
                case AppConstants.STATUS_HIRED:    return "Hired";
                default: return status;
            }
        }

        private int statusColor(View view, String status) {
            switch (status) {
                case AppConstants.STATUS_VIEWED:   return ContextCompat.getColor(view.getContext(), R.color.verified);
                case AppConstants.STATUS_ACCEPTED: return ContextCompat.getColor(view.getContext(), R.color.secondary);
                case AppConstants.STATUS_REJECTED: return ContextCompat.getColor(view.getContext(), R.color.error);
                case AppConstants.STATUS_HIRED:    return ContextCompat.getColor(view.getContext(), R.color.secondary_dark);
                default:                           return ContextCompat.getColor(view.getContext(), R.color.text_placeholder);
            }
        }
    }
}
