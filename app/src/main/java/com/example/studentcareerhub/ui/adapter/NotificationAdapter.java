package com.example.studentcareerhub.ui.adapter;

import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Notification;
import com.example.studentcareerhub.util.DateUtil;

import java.util.ArrayList;
import java.util.List;

public class NotificationAdapter extends RecyclerView.Adapter<NotificationAdapter.ViewHolder> {

    public interface OnNotificationClickListener {
        void onNotificationClick(Notification notification, int position);
    }

    private List<Notification> notifications = new ArrayList<>();
    private final OnNotificationClickListener listener;

    public NotificationAdapter(OnNotificationClickListener listener) {
        this.listener = listener;
    }

    public void setNotifications(List<Notification> notifications) {
        this.notifications = notifications != null ? notifications : new ArrayList<>();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_notification, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(notifications.get(position), position, listener);
    }

    @Override
    public int getItemCount() {
        return notifications.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        View unreadIndicator;
        TextView tvTitle;
        TextView tvBody;
        TextView tvTime;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            unreadIndicator = itemView.findViewById(R.id.viewUnreadIndicator);
            tvTitle = itemView.findViewById(R.id.tvNotifTitle);
            tvBody = itemView.findViewById(R.id.tvNotifBody);
            tvTime = itemView.findViewById(R.id.tvNotifTime);
        }

        void bind(Notification notif, int position, OnNotificationClickListener listener) {
            tvTitle.setText(notif.title != null ? notif.title : "");

            String jobTitle = notif.getDataString("jobTitle");
            String businessName = notif.getDataString("businessName");
            String stage = notif.getDataString("stage");
            if (TextUtils.isEmpty(stage)) {
                stage = notif.getDataString("status");
            }
            if (!TextUtils.isEmpty(jobTitle) && !TextUtils.isEmpty(businessName) && !TextUtils.isEmpty(stage)) {
                tvBody.setText("Your application to " + jobTitle + " at " + businessName + " is now " + stage);
            } else {
                tvBody.setText(notif.body != null ? notif.body : "");
            }

            tvTime.setText(notif.createdAt != null ? DateUtil.getRelativeTime(notif.createdAt) : "");

            if (unreadIndicator != null) {
                unreadIndicator.setVisibility(notif.read ? View.INVISIBLE : View.VISIBLE);
            }

            int textColor = notif.read
                    ? ContextCompat.getColor(itemView.getContext(), R.color.text_secondary)
                    : ContextCompat.getColor(itemView.getContext(), R.color.text_primary);
            tvTitle.setTextColor(textColor);
            tvTitle.setTypeface(null, notif.read ? Typeface.NORMAL : Typeface.BOLD);
            tvBody.setTypeface(null, notif.read ? Typeface.NORMAL : Typeface.BOLD);

            itemView.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onNotificationClick(notif, position);
                }
            });
        }
    }
}
