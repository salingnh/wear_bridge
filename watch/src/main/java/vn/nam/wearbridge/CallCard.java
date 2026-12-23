package vn.nam.wearbridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.net.Uri;

/** The ringing-call card: caller first, then the source app, then the two buttons. */
final class CallCard {
    static final int CARD_ID = 1;
    private static final String APP = "wearbridge.app";

    static void post(Context context, NotificationManager manager, String tag, String node, Packet call, long remaining) {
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
                .setOnlyAlertOnce(true).setTimeoutAfter(remaining);
        if (!call.sender.isEmpty()) card.setLargeIcon(Avatar.icon(call.avatar, name));
        card.getExtras().putString(APP, call.app);
        if (!call.callToken.isEmpty()) {
            card.addAction(action(context, android.R.drawable.sym_action_call, "Nhận",
                    WatchReplyReceiver.callAction(context, node, call, Packet.ANSWER)));
            card.addAction(action(context, android.R.drawable.ic_menu_close_clear_cancel, "Từ chối",
                    WatchReplyReceiver.callAction(context, node, call, Packet.DECLINE)));
        }
        manager.notify(tag, CARD_ID, card.build());
    }

    private static Notification.Action action(Context context, int icon, String label, PendingIntent intent) {
        return new Notification.Action.Builder(Icon.createWithResource(context, icon), label, intent).build();
    }

    static String app(Notification card) {
        return card.extras.getString(APP, "");
    }
}
