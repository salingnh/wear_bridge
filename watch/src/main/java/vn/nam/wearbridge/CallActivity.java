package vn.nam.wearbridge;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import android.widget.LinearLayout;

public final class CallActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable checkCall = this::checkCall;
    private LinearLayout box;
    private String tag;
    private long callTime;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        tag = getIntent().getData() == null ? null : getIntent().getData().getSchemeSpecificPart();
        callTime = getIntent().getLongExtra("call_time", 0);
        render(findCall());
    }

    private void render(Notification call) {
        box = WatchUi.screen(this);
        if (call == null) {
            WatchUi.heading(this, box, "Cuộc gọi đã kết thúc");
            return;
        }
        WatchUi.caption(this, box, call.extras.getCharSequence(Notification.EXTRA_SUB_TEXT, "Wear Bridge").toString());
        WatchUi.heading(this, box, call.extras.getCharSequence(Notification.EXTRA_TITLE, "Cuộc gọi đến").toString());
        WatchUi.caption(this, box, "Cuộc gọi đến");
        if (!hasControls(call)) {
            WatchUi.caption(this, box, "Thao tác trên điện thoại");
            return;
        }
        WatchUi.action(this, box, "Nhận", WatchUi.MINT, () -> send(0));
        WatchUi.action(this, box, "Từ chối", WatchUi.CORAL, () -> send(1));
    }

    private static boolean hasControls(Notification call) {
        return call.actions != null && call.actions.length == 2;
    }

    private void send(int index) {
        Notification call = findCall();
        if (call == null || !hasControls(call)) {
            render(call);
            return;
        }
        try {
            call.actions[index].actionIntent.send();
            finish();
        } catch (PendingIntent.CanceledException ignored) {
            box.removeAllViews();
            WatchUi.heading(this, box, "Nút đã hết hiệu lực");
            WatchUi.caption(this, box, "Thao tác trên điện thoại");
        }
    }

    private Notification findCall() {
        return activeCall(getSystemService(NotificationManager.class), tag, callTime, System.currentTimeMillis());
    }

    static Notification activeCall(NotificationManager manager, String tag, long callTime, long now) {
        if (tag == null || callTime <= 0 || now >= callTime + Packet.CALL_TTL) return null;
        for (StatusBarNotification entry : manager.getActiveNotifications()) {
            Notification notification = entry.getNotification();
            if (tag.equals(entry.getTag()) && notification.when == callTime && isRinging(entry, now)) {
                return notification;
            }
        }
        return null;
    }

    static boolean isRinging(StatusBarNotification entry, long now) {
        Notification call = entry.getNotification();
        return entry.getId() == 1 && Notification.CATEGORY_CALL.equals(call.category)
                && call.when > 0 && now < call.when + Packet.CALL_TTL;
    }

    private void checkCall() {
        if (findCall() == null) render(null);
        else handler.postDelayed(checkCall, 1_000);
    }

    @Override protected void onStart() {
        super.onStart();
        checkCall();
    }

    @Override protected void onStop() {
        handler.removeCallbacks(checkCall);
        super.onStop();
    }
}
