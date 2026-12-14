package com.example.studentcareerhub.ui.adapter;

import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Notification;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.NotificationHelper;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * Notification list adapter with chronological section headers (Today / Yesterday / Earlier)
 * and unread styling (Track A).
 */
public class NotificationAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnNotificationClickListener {
        void onNotificationClick(Notification notification, int adapterPosition);
    }

    public static final int VIEW_TYPE_HEADER = 0;
    public static final int VIEW_TYPE_ITEM = 1;

    public static final class ListRow {
        public final boolean isHeader;
        @Nullable public final String headerTitle;
        public final int sectionCount;
        @Nullable public final Notification notification;

        private ListRow(@NonNull String headerTitle, int sectionCount) {
            this.isHeader = true;
            this.headerTitle = headerTitle;
            this.sectionCount = sectionCount;
            this.notification = null;
        }

        private ListRow(@NonNull Notification notification) {
            this.isHeader = false;
            this.headerTitle = null;
            this.sectionCount = 0;
            this.notification = notification;
        }
    }

    private List<ListRow> rows = new ArrayList<>();
    private final OnNotificationClickListener listener;

    public NotificationAdapter(OnNotificationClickListener listener) {
        this.listener = listener;
    }

    public void setNotifications(List<Notification> notifications) {
        this.rows = buildGroupedItems(notifications, new Date());
        notifyDataSetChanged();
    }

    @NonNull
    public static List<ListRow> buildGroupedItems(
            @Nullable List<Notification> notifications,
            @Nullable Date referenceDate) {
        List<ListRow> result = new ArrayList<>();
        if (notifications == null || notifications.isEmpty()) {
            return result;
        }

        Date now = referenceDate != null ? referenceDate : new Date();
        long todayStartMs = startOfDayMillis(now, 0);
        long yesterdayStartMs = startOfDayMillis(now, -1);

        List<Notification> todayList = new ArrayList<>();
        List<Notification> yesterdayList = new ArrayList<>();
        List<Notification> earlierList = new ArrayList<>();

        for (Notification notification : notifications) {
            if (notification == null) continue;
            long timeMs = notification.createdAt != null ? notification.createdAt.getTime() : 0L;
            if (timeMs >= todayStartMs) {
                todayList.add(notification);
            } else if (timeMs >= yesterdayStartMs) {
                yesterdayList.add(notification);
            } else {
                earlierList.add(notification);
            }
        }

        appendGroup(result, "Today", todayList);
        appendGroup(result, "Yesterday", yesterdayList);
        appendGroup(result, "Earlier", earlierList);
        return result;
    }

    private static void appendGroup(
            @NonNull List<ListRow> target,
            @NonNull String title,
            @NonNull List<Notification> groupItems) {
        if (groupItems.isEmpty()) return;
        target.add(new ListRow(title, groupItems.size()));
        for (Notification notification : groupItems) {
            target.add(new ListRow(notification));
        }
    }

    private static long startOfDayMillis(@NonNull Date referenceDate, int dayOffset) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(referenceDate);
        calendar.add(Calendar.DAY_OF_YEAR, dayOffset);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).isHeader ? VIEW_TYPE_HEADER : VIEW_TYPE_ITEM;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_TYPE_HEADER) {
            View headerView = inflater.inflate(R.layout.item_notification_header, parent, false);
            return new HeaderViewHolder(headerView);
        }
        View itemView = inflater.inflate(R.layout.item_notification, parent, false);
        return new ItemViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        ListRow row = rows.get(position);
        if (holder instanceof HeaderViewHolder) {
            ((HeaderViewHolder) holder).bind(row.headerTitle, row.sectionCount);
        } else if (holder instanceof ItemViewHolder && row.notification != null) {
            ((ItemViewHolder) holder).bind(row.notification, position, listener);
        }
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class HeaderViewHolder extends RecyclerView.ViewHolder {
        final TextView tvSectionTitle;
        final TextView tvSectionCount;

        HeaderViewHolder(@NonNull View itemView) {
            super(itemView);
            tvSectionTitle = itemView.findViewById(R.id.tvSectionTitle);
            tvSectionCount = itemView.findViewById(R.id.tvSectionCount);
        }

        void bind(@Nullable String title, int count) {
            tvSectionTitle.setText(title != null ? title : "");
            tvSectionCount.setText(String.valueOf(count));
        }
    }

    static class ItemViewHolder extends RecyclerView.ViewHolder {
        final View unreadIndicator;
        final TextView tvTitle;
        final TextView tvBody;
        final TextView tvTime;
        final TextView tvCategory;

        ItemViewHolder(@NonNull View itemView) {
            super(itemView);
            unreadIndicator = itemView.findViewById(R.id.viewUnreadIndicator);
            tvTitle = itemView.findViewById(R.id.tvNotifTitle);
            tvBody = itemView.findViewById(R.id.tvNotifBody);
            tvTime = itemView.findViewById(R.id.tvNotifTime);
            tvCategory = itemView.findViewById(R.id.tvNotifCategory);
        }

        void bind(
                @NonNull Notification notification,
                int position,
                @Nullable OnNotificationClickListener listener) {
            tvTitle.setText(notification.title != null ? notification.title : "");

            if (notification.body != null && !notification.body.trim().isEmpty()) {
                tvBody.setText(notification.body);
            } else {
                String jobTitle = notification.getDataString("jobTitle");
                String businessName = notification.getDataString("businessName");
                String stage = notification.getDataString("stage");
                if (stage.isEmpty()) stage = notification.getDataString("status");
                if (!jobTitle.isEmpty() && !stage.isEmpty()) {
                    String label = AppConstants.getStudentStatusLabel(stage);
                    tvBody.setText(!businessName.isEmpty()
                            ? "Your application to " + jobTitle + " at " + businessName + " is now " + label + "."
                            : "Your application to " + jobTitle + " is now " + label + ".");
                } else {
                    tvBody.setText("");
                }
            }

            tvTime.setText(notification.createdAt != null
                    ? DateUtil.getRelativeTime(notification.createdAt)
                    : "");

            if (tvCategory != null) {
                tvCategory.setText(categoryLabel(notification.type));
            }

            if (unreadIndicator != null) {
                unreadIndicator.setVisibility(notification.read ? View.INVISIBLE : View.VISIBLE);
            }

            int textColor = notification.read
                    ? ContextCompat.getColor(itemView.getContext(), R.color.text_secondary)
                    : ContextCompat.getColor(itemView.getContext(), R.color.text_primary);
            tvTitle.setTextColor(textColor);
            tvTitle.setTypeface(null, notification.read ? Typeface.NORMAL : Typeface.BOLD);
            tvBody.setTypeface(null, notification.read ? Typeface.NORMAL : Typeface.BOLD);

            itemView.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onNotificationClick(notification, position);
                }
            });
        }

        @NonNull
        private String categoryLabel(@Nullable String type) {
            if (type == null) return "Update";
            switch (type) {
                case NotificationHelper.TYPE_STATUS_CHANGE:
                    return "Status Update";
                case NotificationHelper.TYPE_NEW_APPLICATION:
                    return "New Applicant";
                case NotificationHelper.TYPE_UPDATE_REQUEST:
                    return "Update Request";
                case NotificationHelper.TYPE_NEW_MESSAGE:
                    return "Message";
                case NotificationHelper.TYPE_NEW_JOB:
                    return "Job Match";
                case NotificationHelper.TYPE_JOB_NOTICE:
                    return "Job Notice";
                default:
                    return "Alert";
            }
        }
    }
}
