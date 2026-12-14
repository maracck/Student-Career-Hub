package com.example.studentcareerhub.ui.support;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.databinding.ItemProblemMessageBinding;
import com.example.studentcareerhub.util.DateUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Adapter rendering messages inside {@link ProblemThreadActivity}, including sender role badges
 * and clickable supporting evidence attachments.
 */
public class ProblemMessageAdapter extends RecyclerView.Adapter<ProblemMessageAdapter.MessageViewHolder> {

    public interface OnAttachmentClickListener {
        void onAttachmentClick(@NonNull ProblemMessageItem message);
    }

    private final List<ProblemMessageItem> messages = new ArrayList<>();
    private final String currentUserId;
    private final OnAttachmentClickListener attachmentClickListener;

    public ProblemMessageAdapter(
            @NonNull String currentUserId,
            @NonNull OnAttachmentClickListener attachmentClickListener) {
        this.currentUserId = currentUserId;
        this.attachmentClickListener = attachmentClickListener;
    }

    public void setMessages(@NonNull List<ProblemMessageItem> newMessages) {
        messages.clear();
        messages.addAll(newMessages);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public MessageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemProblemMessageBinding binding = ItemProblemMessageBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new MessageViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull MessageViewHolder holder, int position) {
        holder.bind(messages.get(position));
    }

    @Override
    public int getItemCount() {
        return messages.size();
    }

    class MessageViewHolder extends RecyclerView.ViewHolder {

        private final ItemProblemMessageBinding binding;

        MessageViewHolder(@NonNull ItemProblemMessageBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(@NonNull ProblemMessageItem message) {
            boolean isAdminMessage = AppConstants.ROLE_ADMIN.equals(message.senderRole);
            boolean isOwnMessage = currentUserId.equals(message.senderId);

            int cardBgColor = isAdminMessage
                    ? ContextCompat.getColor(binding.getRoot().getContext(), R.color.primary_light)
                    : ContextCompat.getColor(binding.getRoot().getContext(), R.color.surface);
            int strokeColor = isOwnMessage
                    ? ContextCompat.getColor(binding.getRoot().getContext(), R.color.primary)
                    : ContextCompat.getColor(binding.getRoot().getContext(), R.color.border);
            binding.cardMessage.setCardBackgroundColor(cardBgColor);
            binding.cardMessage.setStrokeColor(strokeColor);

            String displayRole = !TextUtils.isEmpty(message.senderRole) ? message.senderRole : "USER";
            String displayName = !TextUtils.isEmpty(message.senderName)
                    ? message.senderName
                    : (isAdminMessage ? "Administrator" : displayRole);
            String timeLabel = message.createdAt != null
                    ? " · " + DateUtil.getRelativeTime(message.createdAt)
                    : "";
            binding.tvSenderHeader.setText(displayName + " (" + displayRole + ")" + timeLabel);
            binding.tvSenderHeader.setTextColor(ContextCompat.getColor(
                    binding.getRoot().getContext(),
                    isAdminMessage ? R.color.primary_dark : R.color.text_secondary));

            binding.tvMessageBody.setText(!TextUtils.isEmpty(message.text) ? message.text : "");
            binding.tvMessageBody.setVisibility(TextUtils.isEmpty(message.text) ? View.GONE : View.VISIBLE);

            if (!TextUtils.isEmpty(message.attachmentRef)) {
                String attachmentLabel = !TextUtils.isEmpty(message.attachmentName)
                        ? "View Evidence: " + message.attachmentName
                        : "View Attached Evidence";
                binding.btnOpenAttachment.setText(attachmentLabel);
                binding.btnOpenAttachment.setVisibility(View.VISIBLE);
                binding.btnOpenAttachment.setOnClickListener(v -> attachmentClickListener.onAttachmentClick(message));
            } else {
                binding.btnOpenAttachment.setVisibility(View.GONE);
            }
        }
    }
}
