package com.example.studentcareerhub.ui.adapter;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Conversation;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.util.AvatarLoader;
import com.example.studentcareerhub.util.DateUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Adapter for conversation threads. Supports flat display (students) and grouping by job posting
 * with section headers (employers).
 */
public class ConversationAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public static final int VIEW_TYPE_HEADER = 0;
    public static final int VIEW_TYPE_CONVERSATION = 1;

    private static final String UNGROUPED_JOB_KEY = "__GENERAL__";

    public interface OnConversationClickListener {
        void onConversationClick(Conversation conversation);
    }

    public static final class ListItem {
        public final int type;
        @Nullable public final String jobId;
        @Nullable public final String jobTitle;
        public final int threadCount;
        @Nullable public final Conversation conversation;

        private ListItem(
                int type,
                @Nullable String jobId,
                @Nullable String jobTitle,
                int threadCount,
                @Nullable Conversation conversation) {
            this.type = type;
            this.jobId = jobId;
            this.jobTitle = jobTitle;
            this.threadCount = threadCount;
            this.conversation = conversation;
        }

        @NonNull
        public static ListItem forHeader(
                @NonNull String jobId,
                @NonNull String jobTitle,
                int threadCount) {
            return new ListItem(VIEW_TYPE_HEADER, jobId, jobTitle, threadCount, null);
        }

        @NonNull
        public static ListItem forConversation(@NonNull Conversation conversation) {
            return new ListItem(VIEW_TYPE_CONVERSATION, conversation.jobId,
                    conversation.jobTitle, 0, conversation);
        }
    }

    private List<ListItem> items = new ArrayList<>();
    private String currentUid;
    private final OnConversationClickListener listener;
    private static final Map<String, String[]> avatarCache = new HashMap<>();

    public ConversationAdapter(OnConversationClickListener listener) {
        this.listener = listener;
    }

    public void setConversations(List<Conversation> conversations, String currentUid) {
        setConversations(conversations, currentUid, false);
    }

    public void setConversations(
            @Nullable List<Conversation> conversations,
            @Nullable String currentUid,
            boolean groupByJob) {
        this.items = buildGroupedItems(
                conversations != null ? conversations : new ArrayList<>(),
                groupByJob);
        this.currentUid = currentUid;
        notifyDataSetChanged();
    }

    /**
     * Converts a list of conversations (typically ordered newest-first) into flat or job-grouped
     * adapter items.
     */
    @NonNull
    public static List<ListItem> buildGroupedItems(
            @NonNull List<Conversation> conversations,
            boolean groupByJob) {
        List<ListItem> result = new ArrayList<>();
        if (!groupByJob) {
            for (Conversation conversation : conversations) {
                if (conversation != null) {
                    result.add(ListItem.forConversation(conversation));
                }
            }
            return result;
        }

        Map<String, List<Conversation>> groupedByJobId = new LinkedHashMap<>();
        Map<String, String> jobTitles = new HashMap<>();
        for (Conversation conversation : conversations) {
            if (conversation == null) continue;
            String key = (conversation.jobId != null && !conversation.jobId.trim().isEmpty())
                    ? conversation.jobId.trim()
                    : UNGROUPED_JOB_KEY;
            groupedByJobId.computeIfAbsent(key, ignored -> new ArrayList<>()).add(conversation);
            if (!jobTitles.containsKey(key)) {
                String title = (conversation.jobTitle != null && !conversation.jobTitle.trim().isEmpty())
                        ? conversation.jobTitle.trim()
                        : (UNGROUPED_JOB_KEY.equals(key) ? "General Messages" : "Job Posting");
                jobTitles.put(key, title);
            }
        }

        for (Map.Entry<String, List<Conversation>> entry : groupedByJobId.entrySet()) {
            List<Conversation> groupConversations = entry.getValue();
            String title = jobTitles.get(entry.getKey());
            result.add(ListItem.forHeader(
                    entry.getKey(),
                    title != null ? title : "Job Posting",
                    groupConversations.size()));
            for (Conversation conversation : groupConversations) {
                result.add(ListItem.forConversation(conversation));
            }
        }
        return result;
    }

    @Override
    public int getItemViewType(int position) {
        return items.get(position).type;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_TYPE_HEADER) {
            View headerView = inflater.inflate(R.layout.item_conversation_job_header, parent, false);
            return new HeaderViewHolder(headerView);
        }
        View view = inflater.inflate(R.layout.item_conversation, parent, false);
        return new ConversationViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        ListItem item = items.get(position);
        if (holder instanceof HeaderViewHolder) {
            ((HeaderViewHolder) holder).bind(item);
        } else if (holder instanceof ConversationViewHolder && item.conversation != null) {
            ((ConversationViewHolder) holder).bind(item.conversation, currentUid, listener);
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class HeaderViewHolder extends RecyclerView.ViewHolder {
        TextView tvJobGroupTitle;
        TextView tvJobGroupCount;

        HeaderViewHolder(@NonNull View itemView) {
            super(itemView);
            tvJobGroupTitle = itemView.findViewById(R.id.tvJobGroupTitle);
            tvJobGroupCount = itemView.findViewById(R.id.tvJobGroupCount);
        }

        void bind(@NonNull ListItem item) {
            tvJobGroupTitle.setText(item.jobTitle != null ? item.jobTitle : "Job Posting");
            tvJobGroupCount.setText(item.threadCount + (item.threadCount == 1 ? " thread" : " threads"));
        }
    }

    static class ConversationViewHolder extends RecyclerView.ViewHolder {
        ImageView ivAvatar;
        TextView tvOtherPartyName;
        TextView tvJobTitle;
        TextView tvLastMessage;
        TextView tvTimestamp;

        ConversationViewHolder(@NonNull View itemView) {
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
                for (String participantUid : conv.participants) {
                    if (uid == null || !uid.equals(participantUid)) {
                        otherUid = participantUid;
                        break;
                    }
                }
            }
            if (ivAvatar != null) {
                ivAvatar.setTag(otherUid);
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
                                                    if (ivAvatar.isAttachedToWindow()
                                                            && targetUid.equals(ivAvatar.getTag())) {
                                                        AvatarLoader.load(ivAvatar, empBase64, logoUrl);
                                                    }
                                                });
                                    } else {
                                        avatarCache.put(targetUid, new String[]{base64, photoUrl});
                                        if (ivAvatar.isAttachedToWindow()
                                                && targetUid.equals(ivAvatar.getTag())) {
                                            AvatarLoader.load(ivAvatar, base64, photoUrl);
                                        }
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
