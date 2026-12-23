package vn.nam.wearbridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.List;

/**
 * The ringing-call card: caller first, then the source app, then the two buttons. CallBanner posts it only when it
 * cannot show the name itself. Until then the card stays in memory and still feeds the row on the home screen.
 */
final class CallCard {
    /** A ringing call, from its posted card or from memory. */
    record Active(String tag, Notification card) {}

    static final int CARD_ID = 1;
    private static final String APP = "wearbridge.app";

    static List<Active> active(NotificationManager manager, long now) {
        List<Active> calls = new ArrayList<>();
        for (StatusBarNotification entry : manager.getActiveNotifications()) {
            if (entry.getId() == CARD_ID && isRinging(entry.getNotification(), now)) {
                calls.add(new Active(entry.getTag(), entry.getNotification()));
            }
        }
        Active held = CallBanner.held();
        if (held != null && isRinging(held.card(), now) && calls.stream().noneMatch(call -> call.tag().equals(held.tag()))) {
            calls.add(held);
        }
        return calls;
    }

    private static boolean isRinging(Notification card, long now) {
        return Notification.CATEGORY_CALL.equals(card.category) && card.when > 0 && now < card.when + Packet.RING_TTL;
    }

    /** A silent card neither pops up nor vibrates. */
    static Notification build(Context context, String tag, String node, Packet call, boolean silent) {
        String name = call.sender.isEmpty() ? "Cuộc gọi đến" : call.sender;
        Intent screen = new Intent(context, CallActivity.class).setData(Uri.fromParts("wearbridge", tag, null))
                .putExtra(CallActivity.CALL_TIME, call.time);
        PendingIntent open = PendingIntent.getActivity(context, 0, screen,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification hidden = new Notification.Builder(context, WatchReceiver.CALL).setSmallIcon(R.drawable.ic_bridge)
                .setContentTitle("Wear Bridge").setContentText("Có cuộc gọi đến").build();
        // Watch8 opens a full-screen intent, but the system call screen still covers it. CallStyle is refused
        // without one, so this stays an ordinary card.
        Notification.Builder card = new Notification.Builder(context, WatchReceiver.CALL)
                .setSmallIcon(R.drawable.ic_bridge).setContentTitle(name).setContentText(call.app)
                .setWhen(call.time).setShowWhen(false).setContentIntent(open).setColor(WatchUi.CARD)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(hidden)
                .setCategory(Notification.CATEGORY_CALL).setLocalOnly(true)
                .setOnlyAlertOnce(true).setTimeoutAfter(Math.max(1, call.ringsUntil() - System.currentTimeMillis()));
        if (silent) card.setGroup("silent").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY);
        if (!call.sender.isEmpty()) card.setLargeIcon(Avatar.icon(call.avatar, name));
        card.getExtras().putString(APP, call.app);
        if (!call.callToken.isEmpty()) {
            card.addAction(action(context, android.R.drawable.sym_action_call, "Nhận",
                    WatchReplyReceiver.callAction(context, node, call, Packet.ANSWER)));
            card.addAction(action(context, android.R.drawable.ic_menu_close_clear_cancel, "Từ chối",
                    WatchReplyReceiver.callAction(context, node, call, Packet.DECLINE)));
        }
        return card.build();
    }

    private static Notification.Action action(Context context, int icon, String label, PendingIntent intent) {
        return new Notification.Action.Builder(Icon.createWithResource(context, icon), label, intent).build();
    }

    static String app(Notification card) {
        return card.extras.getString(APP, "");
    }
}
