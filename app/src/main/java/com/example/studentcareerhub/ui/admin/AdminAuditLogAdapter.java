package com.example.studentcareerhub.ui.admin;

import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.databinding.ItemAdminAuditEntryBinding;
import com.example.studentcareerhub.util.DateUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Adapter rendering merged {@code /auditLogs} and {@code statusHistory} items.
 */
public class AdminAuditLogAdapter extends RecyclerView.Adapter<AdminAuditLogAdapter.ViewHolder> {

    private final List<AdminAuditLogHelper.AdminAuditItem> items = new ArrayList<>();

    public void setItems(@Nullable List<AdminAuditLogHelper.AdminAuditItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemAdminAuditEntryBinding binding = ItemAdminAuditEntryBinding.inflate(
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

    static class ViewHolder extends RecyclerView.ViewHolder {
        private final ItemAdminAuditEntryBinding binding;

        ViewHolder(@NonNull ItemAdminAuditEntryBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(@NonNull AdminAuditLogHelper.AdminAuditItem item) {
            binding.tvAction.setText(item.action);
            boolean isStatus = AdminAuditLogHelper.SOURCE_STATUS_HISTORY.equals(item.sourceType);
            binding.chipSource.setText(isStatus ? "STATUS" : "AUDIT");
            int textColor = ContextCompat.getColor(
                    itemView.getContext(), isStatus ? R.color.secondary_dark : R.color.primary);
            int bgColor = ContextCompat.getColor(itemView.getContext(), R.color.primary_light);
            binding.chipSource.setTextColor(textColor);
            binding.chipSource.setChipBackgroundColor(ColorStateList.valueOf(bgColor));

            String roleLabel = !item.actorRole.isEmpty() ? item.actorRole : "USER";
            binding.tvActorRole.setText("Actor: " + item.actorDisplay + " (" + roleLabel + ")");
            binding.tvDetails.setText(!item.details.isEmpty() ? item.details : "—");

            String time = item.timestamp != null
                    ? DateUtil.formatDate(item.timestamp) + " " + DateUtil.getShortTime(item.timestamp)
                    : "Pending timestamp";
            binding.tvTargetAndTime.setText(item.targetType + " • " + item.targetId + " • " + time);
        }
    }
}
