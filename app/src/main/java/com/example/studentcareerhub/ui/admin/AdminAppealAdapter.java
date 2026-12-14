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
import com.example.studentcareerhub.data.model.Problem;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.databinding.ItemAdminAppealBinding;
import com.example.studentcareerhub.util.DateUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Adapter for suspension appeal threads in {@link AdminAccountsAndAppealsActivity}.
 */
public class AdminAppealAdapter extends RecyclerView.Adapter<AdminAppealAdapter.ViewHolder> {

    public interface OnAppealClickListener {
        void onAppealClick(@NonNull Problem appealProblem);
    }

    private final List<Problem> items = new ArrayList<>();
    @Nullable private Map<String, User> usersByUid;
    private final OnAppealClickListener listener;

    public AdminAppealAdapter(@NonNull OnAppealClickListener listener) {
        this.listener = listener;
    }

    public void setItems(@Nullable List<Problem> newItems, @Nullable Map<String, User> usersByUid) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        this.usersByUid = usersByUid;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemAdminAppealBinding binding = ItemAdminAppealBinding.inflate(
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
        private final ItemAdminAppealBinding binding;

        ViewHolder(@NonNull ItemAdminAppealBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(@NonNull Problem appeal) {
            User user = usersByUid != null ? usersByUid.get(appeal.reporterId) : null;
            String name = (user != null && !TextUtils.isEmpty(user.name))
                    ? user.name : appeal.reporterId;
            binding.tvAppellantName.setText(!TextUtils.isEmpty(name) ? name : "Suspended Account");

            String role = !TextUtils.isEmpty(appeal.reporterRole) ? appeal.reporterRole : "USER";
            String state = user != null && !TextUtils.isEmpty(user.accountState) ? user.accountState : "—";
            binding.tvAppealMeta.setText("SUSPENSION APPEAL • " + role + " • Account: " + state);

            String status = !TextUtils.isEmpty(appeal.status) ? appeal.status : AppConstants.TICKET_STATUS_OPEN;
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

            binding.tvAppealDate.setText(appeal.createdAt != null
                    ? "Submitted " + DateUtil.getRelativeTime(appeal.createdAt)
                    : "Appeal thread #" + appeal.problemId);

            binding.getRoot().setOnClickListener(v -> listener.onAppealClick(appeal));
        }
    }
}
