package com.example.studentcareerhub.ui.admin;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.databinding.ItemAdminEmployerBinding;
import com.example.studentcareerhub.util.DateUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Adapter for displaying employer verification records in the Admin Verifications list.
 */
public class AdminEmployerAdapter extends RecyclerView.Adapter<AdminEmployerAdapter.ViewHolder> {

    public interface OnEmployerClickListener {
        void onEmployerClick(Employer employer);
    }

    private final List<Employer> items = new ArrayList<>();
    private final OnEmployerClickListener listener;

    public AdminEmployerAdapter(OnEmployerClickListener listener) {
        this.listener = listener;
    }

    public void setItems(List<Employer> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemAdminEmployerBinding binding = ItemAdminEmployerBinding.inflate(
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
        private final ItemAdminEmployerBinding binding;

        ViewHolder(ItemAdminEmployerBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(Employer employer) {
            String name = employer.businessName != null && !employer.businessName.trim().isEmpty()
                    ? employer.businessName.trim()
                    : "Unnamed Business";
            binding.tvBusinessName.setText(name);

            String address = employer.getDisplayAddress();
            binding.tvAddress.setText(!address.isEmpty() ? address : "No address provided");

            if (employer.verificationSubmittedAt != null) {
                binding.tvSubmittedAt.setText(
                        "Submitted " + DateUtil.formatDate(employer.verificationSubmittedAt));
            } else {
                binding.tvSubmittedAt.setText("Not submitted yet");
            }

            String status = employer.getEffectiveVerificationStatus();
            binding.chipStatus.setText(formatStatusLabel(status));
            int textColor;
            int bgColor;
            if (AppConstants.VERIFICATION_VERIFIED.equals(status)) {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.secondary_dark);
                bgColor = ContextCompat.getColor(itemView.getContext(), R.color.primary_light);
            } else if (AppConstants.VERIFICATION_REJECTED.equals(status)) {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.error);
                bgColor = ContextCompat.getColor(itemView.getContext(), R.color.primary_light);
            } else if (AppConstants.VERIFICATION_PENDING.equals(status)) {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.primary);
                bgColor = ContextCompat.getColor(itemView.getContext(), R.color.primary_light);
            } else {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.text_secondary);
                bgColor = ContextCompat.getColor(itemView.getContext(), R.color.background);
            }
            binding.chipStatus.setTextColor(textColor);
            binding.chipStatus.setChipBackgroundColor(
                    android.content.res.ColorStateList.valueOf(bgColor));

            binding.getRoot().setOnClickListener(v -> listener.onEmployerClick(employer));
        }

        private String formatStatusLabel(String status) {
            if (AppConstants.VERIFICATION_VERIFIED.equals(status)) return "Verified";
            if (AppConstants.VERIFICATION_PENDING.equals(status)) return "Pending";
            if (AppConstants.VERIFICATION_REJECTED.equals(status)) return "Rejected";
            return "Unverified";
        }
    }
}
