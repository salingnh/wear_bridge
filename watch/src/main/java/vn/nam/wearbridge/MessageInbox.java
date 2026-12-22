package vn.nam.wearbridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

final class MessageInbox {
    private static final int CARD_ID = 4;
    private static final int LIMIT = 40;
    private static final LinkedHashMap<String, Entry> RECENT = new LinkedHashMap<>();

    record Entry(String node, Packet packet, Notification.Action reply) {
        String thread() {
            return node + ":" + (packet.scope.isEmpty() ? packet.id : packet.scope);
        }
    }

    static synchronized List<Entry> messages(String app, long now) {
        RECENT.values().removeIf(entry -> entry.packet().expires() <= now);
        return RECENT.values().stream().filter(entry -> app.equals(entry.packet().app))
                .sorted(Comparator.comparingLong((Entry entry) -> entry.packet().time).reversed()).collect(Collectors.toList());
    }

    static synchronized void post(Context context, NotificationManager manager, String node, Packet packet,
            Notification.Action reply) {
        long now = System.currentTimeMillis();
        Entry incoming = new Entry(node, packet, reply);
        Entry previous = RECENT.put(node + ":" + packet.id, incoming);
        List<Entry> source = messages(packet.app, now);
        while (RECENT.size() > LIMIT) RECENT.remove(RECENT.keySet().iterator().next());
        if (source.isEmpty()) return;

        // Clear the superseded RC13 notification layout for this source on upgrade.
        String legacyGroup = "messages:" + packet.app;
        String tag = tag(packet.app);
        String channel = WatchReceiver.priorityMessages(context) ? WatchReceiver.MSG_HIGH : WatchReceiver.MSG;
        boolean active = false;
        for (var notification : manager.getActiveNotifications()) {
            if (legacyGroup.equals(notification.getNotification().getGroup())) {
                manager.cancel(notification.getTag(), notification.getId());
            }
            if (notification.getId() == CARD_ID && tag.equals(notification.getTag())) {
                channel = notification.getNotification().getChannelId();
                active = true;
            }
        }

        Entry latest = source.get(0);
        if (!active && latest != incoming) return;
        Packet visible = latest.packet();
        String app = visible.app.isEmpty() ? "Tin nhắn" : visible.app;
        String text = visible.text.isEmpty() ? "Ảnh xem trước" : visible.text;
        Intent detail = new Intent(context, InboxActivity.class)
                .setData(Uri.fromParts("wearbridge-inbox", visible.app, null));
        MessageActivity.putDetails(detail, visible);
        PendingIntent open = PendingIntent.getActivity(context, 0, detail,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification hidden = new Notification.Builder(context, channel).setSmallIcon(R.drawable.ic_bridge)
                .setContentTitle("Wear Bridge").setContentText("Có tin nhắn mới").build();
        Notification.Builder card = new Notification.Builder(context, channel).setSmallIcon(R.drawable.ic_bridge)
                .setContentTitle(visible.sender.isEmpty() ? app : visible.sender).setSubText(app)
                .setContentText(text).setColor(0xff92e8cb).setWhen(visible.time)
                .setAutoCancel(true).setContentIntent(open).setPublicVersion(hidden)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setCategory(Notification.CATEGORY_MESSAGE)
                .setLocalOnly(true).setOnlyAlertOnce(previous != null || latest != incoming).setTimeoutAfter(visible.expires() - now);
        Bitmap image = WatchReceiver.decodePreview(visible.jpeg);
        if (image != null) card.setStyle(new Notification.BigPictureStyle().bigPicture(image).setSummaryText(text));
        else card.setStyle(new Notification.BigTextStyle().bigText(text));
        if (latest.reply() != null) card.addAction(latest.reply());
        manager.notify(tag, CARD_ID, card.build());
    }

    static String tag(String app) {
        return "inbox:" + app;
    }
}
