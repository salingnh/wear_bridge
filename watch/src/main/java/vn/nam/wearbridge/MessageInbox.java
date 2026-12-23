package vn.nam.wearbridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

final class MessageInbox {
    private static final int CARD_ID = 4;
    private static final int LIMIT = 40;
    static final int CARD_HISTORY = 8;
    private static final String TAG = "chat:", APP = "wearbridge.app", OPEN = "wearbridge.open";
    private static final String HISTORY = "recent_messages";
    private static final LinkedHashMap<String, Entry> RECENT = new LinkedHashMap<>();

    /** The reply sent to this message from the watch is kept in {@code sent}. */
    record Entry(String node, Packet packet, Notification.Action reply, String sent) {
        String thread() {
            return node + ":" + (packet.scope.isEmpty() ? "message:" + packet.id : packet.scope);
        }
    }

    static synchronized List<Entry> messages(String app, long now) {
        return recent(now).stream().filter(entry -> app.equals(entry.packet().app)).collect(Collectors.toList());
    }

    static synchronized byte[] photo(String node, String id, long now) {
        Entry entry = RECENT.get(node + ":" + id);
        return entry == null || entry.packet().expires() <= now ? null : entry.packet().jpeg;
    }

    /** The newest message of each conversation, newest first. */
    static synchronized Collection<Entry> conversations(long now) {
        Map<String, Entry> latest = new LinkedHashMap<>();
        for (Entry entry : recent(now)) latest.putIfAbsent(entry.thread(), entry);
        return latest.values();
    }

    private static List<Entry> recent(long now) {
        RECENT.values().removeIf(entry -> entry.packet().expires() <= now);
        var entries = new ArrayList<>(RECENT.values());
        // At equal times the last delivery was also the last reply decision.
        Collections.reverse(entries);
        entries.sort(Comparator.comparingLong((Entry entry) -> entry.packet().time).reversed());
        return entries;
    }

    /** Each chat needs its own link, or a newer chat would replace the messages of an older one. */
    static Intent open(Context context, String app, String thread) {
        return new Intent(context, InboxActivity.class).setData(Uri.fromParts("wearbridge-inbox", app, thread));
    }

    static synchronized void post(Context context, NotificationManager manager, String node, Packet packet,
            Notification.Action reply) {
        long now = System.currentTimeMillis();
        String key = node + ":" + packet.id;
        Entry previous = RECENT.get(key);
        String sent = previous == null ? "" : previous.sent();
        // The token of an answered message sends nothing more, for example when its photo arrives later.
        if (!sent.isEmpty() && packet.replyToken.equals(previous.packet().replyToken)) reply = null;
        Entry incoming = new Entry(node, packet, reply, sent);
        RECENT.put(key, incoming);
        while (RECENT.size() > LIMIT) RECENT.remove(RECENT.keySet().iterator().next());
        clearOldLayouts(manager);
        List<Entry> thread = thread(incoming.thread(), now);
        if (thread.isEmpty()) return;
        Notification active = active(manager, incoming.thread());
        boolean repeated = previous != null && previous.packet().text.equals(packet.text);
        if (active == null && (repeated || thread.get(0) != incoming)) return;
        notify(context, manager, thread, active, previous != null || thread.get(0) != incoming, now);
    }

    /**
     * Ends a reply attempt on its card. An accepted reply is shown there and takes the reply box away until the
     * next message, because the phone sends at most one reply to each message. Returns false if the card is gone.
     */
    static synchronized boolean settle(Context context, String node, String token, String text, String result) {
        long now = System.currentTimeMillis();
        for (var item : RECENT.entrySet()) {
            Entry entry = item.getValue();
            if (!entry.node().equals(node) || !entry.packet().replyToken.equals(token)) continue;
            boolean accepted = Packet.ACCEPTED.equals(result);
            if (accepted || Packet.UNAVAILABLE.equals(result)) {
                item.setValue(new Entry(node, entry.packet(), null, accepted ? text : entry.sent()));
            }
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            List<Entry> thread = thread(entry.thread(), now);
            Notification active = active(manager, entry.thread());
            if (active == null || thread.isEmpty()) return false;
            notify(context, manager, thread, active, true, now);
            return true;
        }
        return false;
    }

    private static List<Entry> thread(String thread, long now) {
        return recent(now).stream().filter(entry -> thread.equals(entry.thread())).collect(Collectors.toList());
    }

    private static Notification active(NotificationManager manager, String thread) {
        for (var entry : manager.getActiveNotifications()) {
            if (entry.getId() == CARD_ID && tag(thread).equals(entry.getTag())) return entry.getNotification();
        }
        return null;
    }

    /** Removes cards that earlier versions posted per message group or per app. */
    private static void clearOldLayouts(NotificationManager manager) {
        for (var entry : manager.getActiveNotifications()) {
            String group = entry.getNotification().getGroup(), tag = entry.getTag();
            if (group != null && group.startsWith("messages:")
                    || entry.getId() == CARD_ID && tag != null && tag.startsWith("inbox:")) {
                manager.cancel(tag, entry.getId());
            }
        }
    }

    private static void notify(Context context, NotificationManager manager, List<Entry> thread, Notification active,
            boolean quiet, long now) {
        Entry latest = thread.get(0);
        Packet visible = latest.packet();
        String channel = active != null ? active.getChannelId()
                : WatchReceiver.priorityMessages(context) ? WatchReceiver.MSG_HIGH : WatchReceiver.MSG;
        Intent detail = open(context, visible.app, latest.thread());
        MessageActivity.putDetails(detail, visible);
        putHistory(detail, thread);
        Notification hidden = new Notification.Builder(context, channel).setSmallIcon(R.drawable.ic_bridge)
                .setContentTitle("Wear Bridge").setContentText("Có tin nhắn mới").build();
        // No content intent: Wear OS would add a button that leaves the card for this app.
        Notification.Builder card = new Notification.Builder(context, channel).setSmallIcon(R.drawable.ic_bridge)
                .setColor(WatchUi.CARD).setWhen(visible.time).setShowWhen(true).setPublicVersion(hidden)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setCategory(Notification.CATEGORY_MESSAGE)
                .setLocalOnly(true).setOnlyAlertOnce(quiet)
                .setTimeoutAfter(visible.expires() - now)
                .setStyle(MessageCard.style(context, thread));
        card.getExtras().putString(APP, visible.app);
        card.getExtras().putParcelable(OPEN, PendingIntent.getActivity(context, 0, detail,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        if (latest.reply() != null) card.addAction(latest.reply());
        manager.notify(tag(latest.thread()), CARD_ID, card.build());
    }

    static boolean isCard(StatusBarNotification entry) {
        return entry.getId() == CARD_ID && entry.getTag() != null && entry.getTag().startsWith(TAG);
    }

    static String app(Notification card) {
        return card.extras.getString(APP, "");
    }

    /** Opens the messages of a card from the list in the app. */
    static PendingIntent open(Notification card) {
        return card.extras.getParcelable(OPEN);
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
            item.putString("sent", entry.sent());
            item.putLong("expires", packet.expires());
            item.putBoolean("latest", history.isEmpty());
            history.add(item);
        }
        detail.putParcelableArrayListExtra(HISTORY, history);
    }

    static List<Bundle> cardHistory(Intent detail, long now) {
        ArrayList<Bundle> history;
        if (Build.VERSION.SDK_INT >= 33) {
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
        return item.getBoolean("latest") && detail.getByteArrayExtra(MessageActivity.PREVIEW) != null
                && item.getLong("expires") == detail.getLongExtra(MessageActivity.EXPIRES, 0);
    }

    static String tag(String thread) {
        return TAG + thread;
    }
}
