package com.example.studentcareerhub.ui.adapter;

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

    private List<Notification> notifications = new ArrayList<>();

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
        holder.bind(notifications.get(position));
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

        void bind(Notification notif) {
            tvTitle.setText(notif.title != null ? notif.title : "");
            tvBody.setText(notif.body != null ? notif.body : "");
            tvTime.setText(notif.createdAt != null ? DateUtil.getRelativeTime(notif.createdAt) : "");

            if (unreadIndicator != null) {
                unreadIndicator.setVisibility(notif.read ? View.INVISIBLE : View.VISIBLE);
            }

            int textColor = notif.read
                    ? ContextCompat.getColor(itemView.getContext(), R.color.text_secondary)
                    : ContextCompat.getColor(itemView.getContext(), R.color.text_primary);
            tvTitle.setTextColor(textColor);
        }
    }
}
