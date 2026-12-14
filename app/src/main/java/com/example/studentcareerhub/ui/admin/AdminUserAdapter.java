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
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.databinding.ItemAdminUserBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * Adapter displaying Student and Employer user accounts for suspension/restoration management.
 */
public class AdminUserAdapter extends RecyclerView.Adapter<AdminUserAdapter.ViewHolder> {

    public interface OnUserClickListener {
        void onUserClick(@NonNull User user);
    }

    private final List<User> items = new ArrayList<>();
    private final OnUserClickListener listener;

    public AdminUserAdapter(@NonNull OnUserClickListener listener) {
        this.listener = listener;
    }

    public void setItems(@Nullable List<User> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemAdminUserBinding binding = ItemAdminUserBinding.inflate(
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
        private final ItemAdminUserBinding binding;

        ViewHolder(@NonNull ItemAdminUserBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(@NonNull User user) {
            binding.tvUserName.setText(!TextUtils.isEmpty(user.name) ? user.name : user.uid);
            binding.tvUserEmail.setText(!TextUtils.isEmpty(user.email) ? user.email : user.uid);
            binding.chipRole.setText(!TextUtils.isEmpty(user.role) ? user.role : "USER");

            boolean suspended = AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(user.accountState);
            binding.chipAccountState.setText(suspended ? "SUSPENDED" : "ACTIVE");
            int textColor = ContextCompat.getColor(
                    itemView.getContext(), suspended ? R.color.error : R.color.secondary_dark);
            int bgColor = ContextCompat.getColor(itemView.getContext(), R.color.primary_light);
            binding.chipAccountState.setTextColor(textColor);
            binding.chipAccountState.setChipBackgroundColor(ColorStateList.valueOf(bgColor));

            if (suspended && !TextUtils.isEmpty(user.suspendedReason)) {
                binding.tvSuspendedReason.setVisibility(View.VISIBLE);
                binding.tvSuspendedReason.setText("Reason: " + user.suspendedReason
                        + (!TextUtils.isEmpty(user.suspendedReportId)
                        ? " (Report #" + user.suspendedReportId + ")" : ""));
            } else {
                binding.tvSuspendedReason.setVisibility(View.GONE);
            }

            binding.getRoot().setOnClickListener(v -> listener.onUserClick(user));
        }
    }
}
