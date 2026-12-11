package com.example.studentcareerhub.ui.adapter;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Conversation;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.util.AvatarLoader;
import com.example.studentcareerhub.util.DateUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ConversationAdapter extends RecyclerView.Adapter<ConversationAdapter.ViewHolder> {

    public interface OnConversationClickListener {
        void onConversationClick(Conversation conversation);
    }

    private List<Conversation> conversations = new ArrayList<>();
    private String currentUid;
    private final OnConversationClickListener listener;
    private static final Map<String, String[]> avatarCache = new HashMap<>();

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
        ImageView ivAvatar;
        TextView tvOtherPartyName;
        TextView tvJobTitle;
        TextView tvLastMessage;
        TextView tvTimestamp;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivAvatar = itemView.findViewById(R.id.ivAvatar);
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

            String otherUid = null;
            if (conv.participants != null) {
                for (String p : conv.participants) {
                    if (uid == null || !uid.equals(p)) {
                        otherUid = p;
                        break;
                    }
                }
            }
            if (ivAvatar != null) {
                ivAvatar.setImageResource(R.drawable.ic_person);
                if (otherUid != null) {
                    String[] cached = avatarCache.get(otherUid);
                    if (cached != null) {
                        AvatarLoader.load(ivAvatar, cached[0], cached[1]);
                    } else {
                        String targetUid = otherUid;
                        FirestoreHelper.getInstance().userDoc(targetUid).get()
                                .addOnSuccessListener(doc -> {
                                    String base64 = doc.getString("photoBase64");
                                    String photoUrl = doc.getString("photoUrl");
                                    String role = doc.getString("role");
                                    if (TextUtils.isEmpty(base64) && TextUtils.isEmpty(photoUrl)
                                            && AppConstants.ROLE_EMPLOYER.equals(role)) {
                                        FirestoreHelper.getInstance().employerDoc(targetUid).get()
                                                .addOnSuccessListener(empDoc -> {
                                                    String empBase64 = empDoc.getString("photoBase64");
                                                    String logoUrl = empDoc.getString("logoUrl");
                                                    avatarCache.put(targetUid, new String[]{empBase64, logoUrl});
                                                    AvatarLoader.load(ivAvatar, empBase64, logoUrl);
                                                });
                                    } else {
                                        avatarCache.put(targetUid, new String[]{base64, photoUrl});
                                        AvatarLoader.load(ivAvatar, base64, photoUrl);
                                    }
                                });
                    }
                }
            }

            itemView.setOnClickListener(v -> {
                if (listener != null) listener.onConversationClick(conv);
            });
        }
    }
}
