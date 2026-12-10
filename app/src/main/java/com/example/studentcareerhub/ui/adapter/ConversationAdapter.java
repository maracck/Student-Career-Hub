package com.example.studentcareerhub.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Conversation;
import com.example.studentcareerhub.util.DateUtil;

import java.util.ArrayList;
import java.util.List;

public class ConversationAdapter extends RecyclerView.Adapter<ConversationAdapter.ViewHolder> {

    public interface OnConversationClickListener {
        void onConversationClick(Conversation conversation);
    }

    private List<Conversation> conversations = new ArrayList<>();
    private String currentUid;
    private final OnConversationClickListener listener;

    public ConversationAdapter(OnConversationClickListener listener) {
        this.listener = listener;
    }

    public void setConversations(List<Conversation> conversations, String currentUid) {
        this.conversations = conversations != null ? conversations : new ArrayList<>();
        this.currentUid = currentUid;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_conversation, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(conversations.get(position), currentUid, listener);
    }

    @Override
    public int getItemCount() {
        return conversations.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvOtherPartyName;
        TextView tvJobTitle;
        TextView tvLastMessage;
        TextView tvTimestamp;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvOtherPartyName = itemView.findViewById(R.id.tvOtherPartyName);
            tvJobTitle = itemView.findViewById(R.id.tvJobTitle);
            tvLastMessage = itemView.findViewById(R.id.tvLastMessage);
            tvTimestamp = itemView.findViewById(R.id.tvTimestamp);
        }

        void bind(Conversation conv, String uid, OnConversationClickListener listener) {
            String otherName = conv.getOtherPartyName(uid);
            tvOtherPartyName.setText(otherName != null ? otherName : "Chat");
            tvJobTitle.setText(conv.jobTitle != null ? conv.jobTitle : "");
            tvLastMessage.setText(conv.lastMessage != null && !conv.lastMessage.isEmpty()
                    ? conv.lastMessage : "No messages yet");
            tvTimestamp.setText(conv.lastTimestamp != null
                    ? DateUtil.getRelativeTime(conv.lastTimestamp) : "");

            itemView.setOnClickListener(v -> {
                if (listener != null) listener.onConversationClick(conv);
            });
        }
    }
}
