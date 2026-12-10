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

public class ApplicantAdapter extends RecyclerView.Adapter<ApplicantAdapter.ViewHolder> {

    public interface OnApplicantActionListener {
        void onViewProfile(Application application);
        void onMessage(Application application);
        void onAccept(Application application);
        void onReject(Application application);
        void onHire(Application application);
    }

    private List<Application> applicants = new ArrayList<>();
    private final java.util.Map<String, String> studentNames = new java.util.HashMap<>();
    private final OnApplicantActionListener listener;

    public ApplicantAdapter(OnApplicantActionListener listener) {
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
        Application app = applicants.get(position);
        String name = app.studentId != null ? studentNames.get(app.studentId) : null;
        holder.bind(app, name, listener);
    }

    @Override
    public int getItemCount() {
        return applicants.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvStudentName;
        Chip chipStatus;
        TextView tvAppliedDate;
        TextView tvInterviewDate;
        MaterialButton btnViewProfile;
        MaterialButton btnMessage;
        MaterialButton btnAccept;
        MaterialButton btnReject;
        MaterialButton btnHire;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvStudentName = itemView.findViewById(R.id.tvStudentName);
            chipStatus = itemView.findViewById(R.id.chipStatus);
            tvAppliedDate = itemView.findViewById(R.id.tvAppliedDate);
            tvInterviewDate = itemView.findViewById(R.id.tvInterviewDate);
            btnViewProfile = itemView.findViewById(R.id.btnViewProfile);
            btnMessage = itemView.findViewById(R.id.btnMessage);
            btnAccept = itemView.findViewById(R.id.btnAccept);
            btnReject = itemView.findViewById(R.id.btnReject);
            btnHire = itemView.findViewById(R.id.btnHire);
        }

        void bind(Application app, String resolvedName, OnApplicantActionListener listener) {
            if (resolvedName != null && !resolvedName.trim().isEmpty()) {
                tvStudentName.setText(resolvedName);
            } else {
                tvStudentName.setText(app.studentId != null
                        ? "Applicant " + app.studentId.substring(0, Math.min(6, app.studentId.length())) + "…"
                        : "Applicant");
            }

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

            // Interview date
            if (AppConstants.STATUS_ACCEPTED.equals(status) && app.interviewDate != null) {
                SimpleDateFormat sdf = new SimpleDateFormat("MMM d, yyyy h:mm a", Locale.getDefault());
                tvInterviewDate.setText("Interview: " + sdf.format(app.interviewDate));
                tvInterviewDate.setVisibility(View.VISIBLE);
            } else {
                tvInterviewDate.setVisibility(View.GONE);
            }

            // Action buttons visibility
            boolean isFinal = AppConstants.STATUS_REJECTED.equals(status) || AppConstants.STATUS_HIRED.equals(status);
            btnAccept.setVisibility((!AppConstants.STATUS_ACCEPTED.equals(status) && !isFinal) ? View.VISIBLE : View.GONE);
            btnReject.setVisibility(!isFinal ? View.VISIBLE : View.GONE);
            btnHire.setVisibility(AppConstants.STATUS_ACCEPTED.equals(status) ? View.VISIBLE : View.GONE);

            btnViewProfile.setOnClickListener(v -> { if (listener != null) listener.onViewProfile(app); });
            btnMessage.setOnClickListener(v -> { if (listener != null) listener.onMessage(app); });
            btnAccept.setOnClickListener(v -> { if (listener != null) listener.onAccept(app); });
            btnReject.setOnClickListener(v -> { if (listener != null) listener.onReject(app); });
            btnHire.setOnClickListener(v -> { if (listener != null) listener.onHire(app); });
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
