package com.example.studentcareerhub.ui.admin;

import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Report;
import com.example.studentcareerhub.databinding.ItemAdminReportBinding;
import com.example.studentcareerhub.util.DateUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Adapter for misconduct & fraud reports in {@link AdminReportsFragment}.
 */
public class AdminReportAdapter extends RecyclerView.Adapter<AdminReportAdapter.ViewHolder> {

    public interface OnReportClickListener {
        void onReportClick(@NonNull Report report);
    }

    private final List<Report> items = new ArrayList<>();
    private final OnReportClickListener listener;

    public AdminReportAdapter(@NonNull OnReportClickListener listener) {
        this.listener = listener;
    }

    public void setItems(@Nullable List<Report> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemAdminReportBinding binding = ItemAdminReportBinding.inflate(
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
        private final ItemAdminReportBinding binding;

        ViewHolder(@NonNull ItemAdminReportBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(@NonNull Report report) {
            binding.tvCategory.setText(!TextUtils.isEmpty(report.category) ? report.category : "Report");
            String targetLine = (!TextUtils.isEmpty(report.targetType) ? report.targetType : "TARGET")
                    + " • " + (!TextUtils.isEmpty(report.targetId) ? report.targetId : "");
            if (!TextUtils.isEmpty(report.attachmentId)) {
                targetLine += " • Attachment included";
            }
            binding.tvTargetInfo.setText(targetLine);
            binding.tvDetailsSnippet.setText(!TextUtils.isEmpty(report.details) ? report.details : "No details");

            String status = !TextUtils.isEmpty(report.status) ? report.status : AppConstants.TICKET_STATUS_OPEN;
            binding.chipStatus.setText(status);
            int textColor;
            int bgColor = ContextCompat.getColor(itemView.getContext(), R.color.primary_light);
            if (AppConstants.TICKET_STATUS_OPEN.equals(status)) {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.error);
            } else if (AppConstants.TICKET_STATUS_IN_REVIEW.equals(status)) {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.primary);
            } else {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.secondary_dark);
            }
            binding.chipStatus.setTextColor(textColor);
            binding.chipStatus.setChipBackgroundColor(ColorStateList.valueOf(bgColor));

            String meta = "By " + (!TextUtils.isEmpty(report.reporterRole) ? report.reporterRole : "USER")
                    + (report.createdAt != null ? " • " + DateUtil.getRelativeTime(report.createdAt) : "");
            binding.tvMeta.setText(meta);

            binding.getRoot().setOnClickListener(v -> listener.onReportClick(report));
        }
    }
}
