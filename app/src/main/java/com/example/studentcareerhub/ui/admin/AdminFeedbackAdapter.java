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
import com.example.studentcareerhub.databinding.ItemAdminFeedbackBinding;
import com.example.studentcareerhub.util.DateUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Adapter for user feedback and suggestions in {@link AdminFeedbackFragment}.
 */
public class AdminFeedbackAdapter extends RecyclerView.Adapter<AdminFeedbackAdapter.ViewHolder> {

    public interface OnFeedbackClickListener {
        void onFeedbackClick(@NonNull Problem feedbackItem);
    }

    private final List<Problem> items = new ArrayList<>();
    @Nullable private Map<String, String> userNamesByUid;
    private final OnFeedbackClickListener listener;

    public AdminFeedbackAdapter(@NonNull OnFeedbackClickListener listener) {
        this.listener = listener;
    }

    public void setItems(@Nullable List<Problem> newItems, @Nullable Map<String, String> userNamesByUid) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        this.userNamesByUid = userNamesByUid;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemAdminFeedbackBinding binding = ItemAdminFeedbackBinding.inflate(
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
        private final ItemAdminFeedbackBinding binding;

        ViewHolder(@NonNull ItemAdminFeedbackBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(@NonNull Problem feedback) {
            binding.tvCategory.setText(!TextUtils.isEmpty(feedback.category)
                    ? feedback.category : "Feedback & Suggestions");

            String senderName = (userNamesByUid != null && userNamesByUid.containsKey(feedback.reporterId))
                    ? userNamesByUid.get(feedback.reporterId) : feedback.reporterId;
            String role = !TextUtils.isEmpty(feedback.reporterRole) ? feedback.reporterRole : "USER";
            binding.tvSenderInfo.setText("From " + senderName + " (" + role + ")");

            String status = !TextUtils.isEmpty(feedback.status)
                    ? feedback.status : AppConstants.TICKET_STATUS_OPEN;
            binding.chipStatus.setText(status);

            int textColor;
            int bgColor = ContextCompat.getColor(itemView.getContext(), R.color.primary_light);
            if (AppConstants.TICKET_STATUS_OPEN.equals(status)) {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.primary);
            } else if (AppConstants.TICKET_STATUS_IN_REVIEW.equals(status)) {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.verified);
            } else {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.secondary_dark);
            }
            binding.chipStatus.setTextColor(textColor);
            binding.chipStatus.setChipBackgroundColor(ColorStateList.valueOf(bgColor));

            binding.tvTimestamp.setText(feedback.createdAt != null
                    ? DateUtil.getRelativeTime(feedback.createdAt)
                    : "ID: " + feedback.problemId);

            binding.getRoot().setOnClickListener(v -> listener.onFeedbackClick(feedback));
        }
    }
}
