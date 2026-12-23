package vn.nam.wearbridge;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;

public final class CallActivity extends Activity {
    static final String CALL_TIME = "call_time";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable checkCall = this::checkCall;
    private LinearLayout box;
    private String tag;
    private long callTime;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        tag = getIntent().getData() == null ? null : getIntent().getData().getSchemeSpecificPart();
        callTime = getIntent().getLongExtra(CALL_TIME, 0);
        render(findCall());
    }

    private void render(Notification call) {
        box = WatchUi.screen(this);
        if (call == null) {
            WatchUi.heading(this, box, "Cuộc gọi đã kết thúc");
            return;
        }
        WatchUi.caption(this, box, CallCard.app(call));
        WatchUi.heading(this, box, call.extras.getCharSequence(Notification.EXTRA_TITLE, "Cuộc gọi đến").toString());
        WatchUi.caption(this, box, "Cuộc gọi đến");
        if (!hasControls(call)) {
            WatchUi.caption(this, box, "Nghe hoặc từ chối trên điện thoại.");
            return;
        }
        WatchUi.choice(this, box, "Nhận", () -> send(0), "Từ chối", () -> send(1));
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
            WatchUi.caption(this, box, "Nghe hoặc từ chối trên điện thoại.");
        }
    }

    private Notification findCall() {
        return activeCall(getSystemService(NotificationManager.class), tag, callTime, System.currentTimeMillis());
    }

    static Notification activeCall(NotificationManager manager, String tag, long callTime, long now) {
        if (tag == null || callTime <= 0 || now >= callTime + Packet.RING_TTL) return null;
        for (CallCard.Active call : CallCard.active(manager, now)) {
            if (tag.equals(call.tag()) && call.card().when == callTime) return call.card();
        }
        return null;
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
