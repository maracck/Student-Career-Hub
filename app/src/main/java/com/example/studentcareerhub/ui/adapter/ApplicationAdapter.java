package com.example.studentcareerhub.ui.adapter;

import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.util.DateUtil;
import com.google.android.material.chip.Chip;
import java.util.ArrayList;
import java.util.List;

public class ApplicationAdapter extends RecyclerView.Adapter<ApplicationAdapter.ViewHolder> {

    public interface OnApplicationClickListener {
        void onApplicationClick(Application application);
    }

    private List<Application> applications = new ArrayList<>();
    private final OnApplicationClickListener listener;

    public ApplicationAdapter(OnApplicationClickListener listener) {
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
        Application app = applications.get(position);
        holder.bind(app, listener);
    }

    @Override
    public int getItemCount() {
        return applications.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvJobTitle, tvEmployerName, tvAppliedDate, tvInterviewDate;
        Chip chipStatus;
        LinearLayout layoutInterview;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvJobTitle = itemView.findViewById(R.id.tvAppJobTitle);
            tvEmployerName = itemView.findViewById(R.id.tvAppEmployerName);
            tvAppliedDate = itemView.findViewById(R.id.tvAppliedDate);
            tvInterviewDate = itemView.findViewById(R.id.tvInterviewDate);
            chipStatus = itemView.findViewById(R.id.chipStatus);
            layoutInterview = itemView.findViewById(R.id.layoutInterview);
        }

        void bind(Application app, OnApplicationClickListener listener) {
            tvJobTitle.setText(app.jobTitle);
            tvEmployerName.setText(app.employerName);
            tvAppliedDate.setText(DateUtil.getRelativeTime(app.appliedAt));

            chipStatus.setText(app.status);
            int chipColor;
            switch (app.status != null ? app.status : "") {
                case "VIEWED":
                    chipColor = ContextCompat.getColor(itemView.getContext(), R.color.primary);
                    break;
                case "ACCEPTED":
                    chipColor = ContextCompat.getColor(itemView.getContext(), R.color.secondary);
                    break;
                case "HIRED":
                    chipColor = ContextCompat.getColor(itemView.getContext(), R.color.secondary_dark);
                    break;
                case "REJECTED":
                    chipColor = ContextCompat.getColor(itemView.getContext(), R.color.error);
                    break;
                case "PENDING":
                default:
                    chipColor = ContextCompat.getColor(itemView.getContext(), R.color.text_placeholder);
                    break;
            }
            chipStatus.setChipBackgroundColor(ColorStateList.valueOf(chipColor));
            chipStatus.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.white));

            if (app.interviewDate != null) {
                layoutInterview.setVisibility(View.VISIBLE);
                tvInterviewDate.setText(DateUtil.formatDateTime(app.interviewDate));
            } else {
                layoutInterview.setVisibility(View.GONE);
            }

            itemView.setOnClickListener(v -> {
                if (listener != null) listener.onApplicationClick(app);
            });
        }
    }
}
