package vn.nam.wearbridge;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class CallActivity extends Activity {
    private static final int MINT = 0xff92e8cb;
    private static final int RED = 0xffffb5b0;
    private static final int INK = 0xff11211d;
    private static final int BACKGROUND = 0xff101816;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable checkCall = this::checkCall;
    private LinearLayout box;
    private String tag;
    private long callTime;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        tag = getIntent().getData() == null ? null : getIntent().getData().getSchemeSpecificPart();
        callTime = getIntent().getLongExtra("call_time", 0);
        getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        box = Ui.column(this, 22);
        box.setBackgroundColor(BACKGROUND);
        Notification call = findCall();
        if (call == null) {
            centered("Cuộc gọi đã kết thúc", 16, 0xffffffff);
            return;
        }
        centered(call.extras.getCharSequence(Notification.EXTRA_SUB_TEXT, "Wear Bridge").toString(), 12, MINT);
        centered(call.extras.getCharSequence(Notification.EXTRA_TITLE, "Cuộc gọi đến").toString(), 22, 0xffffffff);
        if (call.actions == null || call.actions.length != 2) {
            centered("Thao tác trên điện thoại", 14, 0xffc6d5ce);
            return;
        }
        control("Nhận", MINT, 0);
        control("Từ chối", RED, 1);
    }

    private void centered(String text, int size, int color) {
        TextView view = Ui.text(this, box, text, size);
        view.setGravity(Gravity.CENTER);
        view.setTextColor(color);
    }

    private void control(String title, int color, int index) {
        Button button = Ui.button(this, box, title, () -> send(index));
        button.setMinimumHeight(Ui.px(this, 48));
        button.setBackgroundTintList(ColorStateList.valueOf(color));
        button.setTextColor(INK);
    }

    private void send(int index) {
        String action = index == 0 ? Packet.ANSWER : Packet.DECLINE;
        Notification call = findCall();
        if (call != null && call.actions != null && call.actions.length == 2) {
            try {
                call.actions[index].actionIntent.send();
            } catch (PendingIntent.CanceledException ignored) {
                WatchReplyReceiver.callTapFailed(this, action, "Nút trên Watch đã bị hủy, chưa gửi.");
            }
        } else {
            String reason = System.currentTimeMillis() >= callTime + Packet.CALL_TTL
                    ? "Đã hết hạn trên Watch trước khi gửi." : "Thẻ cuộc gọi đã đổi hoặc mất, chưa gửi.";
            WatchReplyReceiver.callTapFailed(this, action, reason);
        }
        finish();
    }

    private Notification findCall() {
        return activeCall(getSystemService(NotificationManager.class), tag, callTime, System.currentTimeMillis());
    }

    static Notification activeCall(NotificationManager manager, String tag, long callTime, long now) {
        if (tag == null || callTime <= 0 || now >= callTime + Packet.CALL_TTL) return null;
        for (StatusBarNotification entry : manager.getActiveNotifications()) {
            Notification notification = entry.getNotification();
            if (entry.getId() == 1 && tag.equals(entry.getTag()) && notification.when == callTime
                    && Notification.CATEGORY_CALL.equals(notification.category)) return notification;
        }
        return null;
    }

    private void checkCall() {
        if (findCall() == null) finish();
        else handler.postDelayed(checkCall, 1_000);
    }

    @Override protected void onStart() {
        super.onStart();
        if (findCall() != null) handler.postDelayed(checkCall, 1_000);
    }

    @Override protected void onStop() {
        handler.removeCallbacks(checkCall);
        super.onStop();
    }
}
