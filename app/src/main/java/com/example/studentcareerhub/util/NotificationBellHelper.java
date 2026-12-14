package com.example.studentcareerhub.util;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.ui.common.NotificationsActivity;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.firebase.firestore.ListenerRegistration;

/**
 * Attaches the notification bell click handler and real-time unread count badge
 * to a MaterialToolbar inflated with R.menu.toolbar_menu.
 */
public final class NotificationBellHelper {

    private NotificationBellHelper() {}

    public static ListenerRegistration attach(Context context, MaterialToolbar toolbar) {
        MenuItem item = toolbar.getMenu().findItem(R.id.action_notifications);
        if (item == null) return null;

        View actionView = item.getActionView();
        if (actionView == null) return null;

        actionView.setOnClickListener(v ->
                context.startActivity(new Intent(context, NotificationsActivity.class)));

        TextView tvBadge = actionView.findViewById(R.id.tvUnreadBadge);
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid == null || tvBadge == null) return null;

        return FirestoreHelper.getInstance().notificationsCol()
                .whereEqualTo("userId", uid)
                .whereEqualTo("read", false)
                .addSnapshotListener((snapshots, e) -> {
                    if (context instanceof Activity) {
                        Activity activity = (Activity) context;
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                    }
                    if (e != null || snapshots == null) return;
                    int count = snapshots.size();
                    if (count > 0) {
                        tvBadge.setText(count > 99 ? "99+" : String.valueOf(count));
                        tvBadge.setVisibility(View.VISIBLE);
                    } else {
                        tvBadge.setVisibility(View.GONE);
                    }
                });
    }
}
