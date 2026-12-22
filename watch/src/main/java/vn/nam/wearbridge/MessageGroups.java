package vn.nam.wearbridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

public final class MessageGroups extends BroadcastReceiver {
    static final String GROUP = "message_group";
    private static final int SUMMARY_ID = 3;

    static String key(String source) {
        return "messages:" + source;
    }

    static PendingIntent onDismiss(Context context, String group) {
        Intent intent = new Intent(context, MessageGroups.class)
                .setData(Uri.fromParts("wearbridge-group", group, null));
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }

    static void postSummary(Context context, NotificationManager manager, String channel,
            String group, String source, long messageTime) {
        long latest = messageTime;
        for (var entry : manager.getActiveNotifications()) {
            Notification notification = entry.getNotification();
            if (entry.getId() == 1 && group.equals(notification.getGroup())) {
                latest = Math.max(latest, notification.when);
            }
        }
        long remaining = latest + Packet.MESSAGE_TTL - System.currentTimeMillis();
        if (remaining <= 0) return;
        Notification summary = new Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_bridge)
                .setContentTitle(source.isEmpty() ? "Tin nhắn" : source)
                .setColor(0xff92e8cb)
                .setGroup(group)
                .setGroupSummary(true)
                .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
                .setOnlyAlertOnce(true)
                .setLocalOnly(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setWhen(latest)
                .setShowWhen(false)
                .setTimeoutAfter(remaining)
                .build();
        manager.notify(group, SUMMARY_ID, summary);
    }

    @Override public void onReceive(Context context, Intent intent) {
        Uri identity = intent.getData();
        if (identity != null) removeIfEmpty(context, identity.getSchemeSpecificPart());
    }

    static void removeIfEmpty(Context context, String group) {
        if (group == null) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        for (var entry : manager.getActiveNotifications()) {
            if (entry.getId() == 1 && group.equals(entry.getNotification().getGroup())) return;
        }
        manager.cancel(group, SUMMARY_ID);
    }
}
