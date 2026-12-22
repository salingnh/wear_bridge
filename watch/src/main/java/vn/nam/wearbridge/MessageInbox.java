package vn.nam.wearbridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

final class MessageInbox {
    private static final int CARD_ID = 4;
    private static final int LIMIT = 40;
    private static final int CARD_HISTORY = 8;
    private static final String HISTORY = "recent_messages";
    private static final LinkedHashMap<String, Entry> RECENT = new LinkedHashMap<>();

    record Entry(String node, Packet packet, Notification.Action reply) {
        String thread() {
            return node + ":" + (packet.scope.isEmpty() ? "message:" + packet.id : packet.scope);
        }
    }

    static synchronized List<Entry> messages(String app, long now) {
        return recent(now).stream().filter(entry -> app.equals(entry.packet().app)).collect(Collectors.toList());
    }

    static synchronized Map<String, Entry> sources(long now) {
        Map<String, Entry> latest = new LinkedHashMap<>();
        for (Entry entry : recent(now)) latest.putIfAbsent(entry.packet().app, entry);
        return latest;
    }

    private static List<Entry> recent(long now) {
        RECENT.values().removeIf(entry -> entry.packet().expires() <= now);
        var entries = new ArrayList<>(RECENT.values());
        // At equal times the last delivery was also the last reply decision.
        java.util.Collections.reverse(entries);
        entries.sort(Comparator.comparingLong((Entry entry) -> entry.packet().time).reversed());
        return entries;
    }

    static Intent open(Context context, String app) {
        return new Intent(context, InboxActivity.class).setData(Uri.fromParts("wearbridge-inbox", app, null));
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
        Intent detail = open(context, visible.app);
        MessageActivity.putDetails(detail, visible);
        putHistory(detail, source);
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
        Bitmap image = source.size() == 1 ? WatchReceiver.decodePreview(visible.jpeg) : null;
        String expanded = expandedText(source);
        if (image != null) {
            card.setStyle(new Notification.BigPictureStyle().bigPicture(image).setSummaryText(text));
        } else {
            card.setStyle(new Notification.BigTextStyle().bigText(expanded));
        }
        boolean singleThread = source.stream().allMatch(entry -> entry.thread().equals(latest.thread()));
        if (singleThread && latest.reply() != null) card.addAction(latest.reply());
        card.addAction(new Notification.Action.Builder(null, "Mở các tin", open).build());
        manager.notify(tag, CARD_ID, card.build());
    }

    private static String expandedText(List<Entry> entries) {
        StringBuilder text = new StringBuilder();
        for (int i = Math.min(entries.size(), 4) - 1; i >= 0; i--) {
            Packet packet = entries.get(i).packet();
            if (text.length() != 0) text.append('\n');
            if (!packet.sender.isEmpty()) text.append(packet.sender).append(": ");
            text.append(packet.text.isEmpty() ? "Ảnh xem trước" : Packet.crop(packet.text, 160));
        }
        return text.toString();
    }

    private static void putHistory(Intent detail, List<Entry> entries) {
        ArrayList<Bundle> history = new ArrayList<>();
        for (Entry entry : entries.subList(0, Math.min(entries.size(), CARD_HISTORY))) {
            Packet packet = entry.packet();
            Bundle item = new Bundle();
            item.putString("thread", entry.thread());
            item.putString("id", packet.id);
            item.putString("sender", packet.sender);
            item.putString("identity", packet.senderIdentity);
            item.putString("conversation", packet.conversation);
            item.putBoolean("direct", packet.direct);
            item.putString("text", packet.text.isEmpty() && packet.jpeg != null ? "Ảnh xem trước" : packet.text);
            item.putLong("expires", packet.expires());
            item.putBoolean("latest", history.isEmpty());
            history.add(item);
        }
        detail.putParcelableArrayListExtra(HISTORY, history);
    }

    static List<Bundle> cardHistory(Intent detail, long now) {
        ArrayList<Bundle> history;
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            history = detail.getParcelableArrayListExtra(HISTORY, Bundle.class);
        } else {
            history = detail.getParcelableArrayListExtra(HISTORY);
        }
        if (history == null) return List.of();
        // RC15 only stored an image for the first entry in the app snapshot.
        if (!history.isEmpty() && !history.get(0).containsKey("latest")) history.get(0).putBoolean("latest", true);
        history.removeIf(item -> item.getLong("expires") <= now);
        return history;
    }

    static boolean isSnapshotPreview(Intent detail, Bundle item) {
        return item.getBoolean("latest") && detail.getByteArrayExtra("preview") != null
                && item.getLong("expires") == detail.getLongExtra("expires", 0);
    }

    static String tag(String app) {
        return "inbox:" + app;
    }
}
