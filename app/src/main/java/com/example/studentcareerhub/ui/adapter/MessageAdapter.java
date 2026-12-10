package com.example.studentcareerhub.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Message;
import com.example.studentcareerhub.util.DateUtil;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MessageAdapter extends RecyclerView.Adapter<MessageAdapter.ViewHolder> {

    private static final int VIEW_TYPE_SENT = 0;
    private static final int VIEW_TYPE_RECEIVED = 1;

    private List<Message> messages = new ArrayList<>();
    private String currentUid;

    public void setMessages(List<Message> messages, String currentUid) {
        this.messages = messages != null ? messages : new ArrayList<>();
        this.currentUid = currentUid;
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        Message msg = messages.get(position);
        return (currentUid != null && currentUid.equals(msg.senderId))
                ? VIEW_TYPE_SENT : VIEW_TYPE_RECEIVED;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        int layout = viewType == VIEW_TYPE_SENT
                ? R.layout.item_message_sent
                : R.layout.item_message_received;
        View view = LayoutInflater.from(parent.getContext()).inflate(layout, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Message msg = messages.get(position);
        boolean isSent = currentUid != null && currentUid.equals(msg.senderId);
        Date prevDate = position > 0 ? messages.get(position - 1).timestamp : null;
        holder.bind(msg, isSent, prevDate);
    }

    @Override
    public int getItemCount() {
        return messages.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvDateSeparator;
        TextView tvMessageText;
        TextView tvTimestamp;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvDateSeparator = itemView.findViewById(R.id.tvDateSeparator);
            tvMessageText = itemView.findViewById(R.id.tvMessageText);
            tvTimestamp = itemView.findViewById(R.id.tvTimestamp);
        }

        void bind(Message message, boolean isSent, Date prevDate) {
            if (tvDateSeparator != null) {
                if (message.timestamp != null && (prevDate == null || !isSameDay(prevDate, message.timestamp))) {
                    tvDateSeparator.setText(formatDayHeader(message.timestamp));
                    tvDateSeparator.setVisibility(View.VISIBLE);
                } else {
                    tvDateSeparator.setVisibility(View.GONE);
                }
            }

            tvMessageText.setText(message.text != null ? message.text : "");
            if (tvTimestamp != null && message.timestamp != null) {
                String time = DateUtil.getShortTime(message.timestamp);
                if (isSent) {
                    tvTimestamp.setText(time + (message.read ? "  ✓✓" : "  ✓"));
                } else {
                    tvTimestamp.setText(time);
                }
            }
        }

        private static boolean isSameDay(Date d1, Date d2) {
            Calendar c1 = Calendar.getInstance();
            Calendar c2 = Calendar.getInstance();
            c1.setTime(d1);
            c2.setTime(d2);
            return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR)
                    && c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR);
        }

        private static String formatDayHeader(Date date) {
            Calendar today = Calendar.getInstance();
            Calendar target = Calendar.getInstance();
            target.setTime(date);
            if (today.get(Calendar.YEAR) == target.get(Calendar.YEAR)
                    && today.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)) {
                return "Today";
            }
            today.add(Calendar.DAY_OF_YEAR, -1);
            if (today.get(Calendar.YEAR) == target.get(Calendar.YEAR)
                    && today.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)) {
                return "Yesterday";
            }
            return new SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(date);
        }
    }
}
