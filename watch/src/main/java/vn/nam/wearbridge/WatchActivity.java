package vn.nam.wearbridge;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.format.DateFormat;
import android.widget.LinearLayout;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public final class WatchActivity extends Activity {
    private static final String WEAR_SETTINGS = "com.google.android.apps.wearable.settings";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable updateCalls = this::renderCalls;
    private LinearLayout calls;
    private boolean settings;
    private boolean refused;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        WatchReceiver.channels(this);
        settings = state != null && state.getBoolean("settings");
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("settings", settings);
    }

    private void showSettings() {
        handler.removeCallbacks(updateCalls);
        settings = true;
        LinearLayout box = WatchUi.screen(this);
        WatchUi.heading(this, box, "Cài đặt");
        notificationPermission(box);
        WatchUi.toggle(this, box, "Ưu tiên tin nhắn", WatchReceiver.priorityMessages(this),
                (button, checked) -> WatchReceiver.setPriorityMessages(this, checked));
        callerBanner(box);
        WatchUi.row(this, box, "Kiểm tra và chẩn đoán", "", () -> startActivity(new Intent(this, TestActivity.class)));
        WatchUi.row(this, box, "Về danh sách tin", "", this::showNotifications);
    }

    private void notificationPermission(LinearLayout box) {
        if (manager().areNotificationsEnabled()) {
            WatchUi.info(this, box, "Hiện thông báo", "Đang bật.");
        } else if (Build.VERSION.SDK_INT >= 33 && !refused
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            WatchUi.row(this, box, "Hiện thông báo", "Đang tắt nên không có tin nào hiện. Chạm để bật.",
                    () -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 3));
        } else {
            WatchUi.info(this, box, "Hiện thông báo", "Đang tắt. Bật cho Wear Bridge trong phần cài đặt ứng dụng của đồng hồ.");
        }
    }

    private void callerBanner(LinearLayout box) {
        boolean on = Settings.canDrawOverlays(this);
        Intent page = overlayPage();
        String state = on ? "Đang bật. Tên chỉ hiện khi đồng hồ đã mở khóa."
                : page == null ? "Đang tắt. Đồng hồ này không có trang cài đặt để bật."
                : "Đang tắt. Chạm để mở trang cấp quyền.";
        if (page == null) WatchUi.info(this, box, "Tên trên màn gọi", state);
        else WatchUi.row(this, box, "Tên trên màn gọi", state, () -> startActivity(page));
    }

    /** The system page that grants the caller banner, or null when this watch has none. */
    private Intent overlayPage() {
        Intent page = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", getPackageName(), null));
        ComponentName target = page.resolveActivity(getPackageManager());
        // The Wear OS settings app accepts this intent only to say that the permission is not available.
        return target == null || WEAR_SETTINGS.equals(target.getPackageName()) ? null : page;
    }

    private void showNotifications() {
        settings = false;
        LinearLayout box = WatchUi.screen(this);
        calls = new LinearLayout(this);
        calls.setOrientation(LinearLayout.VERTICAL);
        box.addView(calls, new LinearLayout.LayoutParams(-1, -2));
        WatchUi.heading(this, box, "Tin gần đây");
        if (!manager().areNotificationsEnabled()) notificationPermission(box);
        Set<String> shown = new HashSet<>();
        for (MessageInbox.Entry entry : MessageInbox.conversations(System.currentTimeMillis())) {
            shown.add(MessageInbox.tag(entry.thread()));
            Packet latest = entry.packet();
            boolean group = !latest.direct && !latest.conversation.isEmpty();
            String body = latest.text.isEmpty() ? "Ảnh xem trước" : latest.text;
            message(box, latest.avatar, group ? latest.conversation : latest.sender,
                    group && !latest.sender.isEmpty() ? latest.sender + ": " + body : body, latest.app, latest.time,
                    () -> startActivity(MessageInbox.open(this, latest.app, entry.thread())));
        }
        for (StatusBarNotification active : manager().getActiveNotifications()) {
            // Cards can outlive the messages in memory when Wear OS stops this process.
            if (!MessageInbox.isCard(active) || !shown.add(active.getTag())) continue;
            Notification card = active.getNotification();
            String app = MessageInbox.app(card), suffix = " · " + app;
            String title = card.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE, "").toString();
            message(box, null, title.endsWith(suffix) ? title.substring(0, title.length() - suffix.length()) : title,
                    card.extras.getCharSequence(Notification.EXTRA_TEXT, "").toString(), app, card.when,
                    () -> open(MessageInbox.open(card)));
        }
        if (shown.isEmpty() && manager().areNotificationsEnabled()) {
            WatchUi.caption(this, box, "Chưa có tin nào. Tin mới từ điện thoại sẽ hiện ở đây trong 5 phút.");
        }
        WatchUi.settingsButton(this, box, this::showSettings);
        renderCalls();
    }

    private void message(LinearLayout box, byte[] avatar, String sender, String body, String app, long time, Runnable open) {
        String source = app.isEmpty() ? "Tin nhắn" : app, at = DateFormat.format("HH:mm", time).toString();
        WatchUi.message(this, box, avatar, sender.isEmpty() ? source : sender, body,
                sender.isEmpty() ? at : source + " · " + at, open);
    }

    private NotificationManager manager() {
        return getSystemService(NotificationManager.class);
    }

    private void renderCalls() {
        if (settings) return;
        handler.removeCallbacks(updateCalls);
        long now = System.currentTimeMillis();
        var active = Arrays.stream(manager().getActiveNotifications())
                .filter(entry -> CallActivity.isRinging(entry, now))
                .sorted(Comparator.comparingLong((StatusBarNotification entry) -> entry.getNotification().when).reversed())
                .collect(Collectors.toList());
        List<String> keys = active.stream()
                .map(entry -> entry.getTag() + ":" + entry.getNotification().when).collect(Collectors.toList());
        if (!keys.equals(calls.getTag())) {
            calls.removeAllViews();
            if (!active.isEmpty()) WatchUi.heading(this, calls, "Cuộc gọi đến");
            for (StatusBarNotification entry : active) {
                Notification call = entry.getNotification();
                String name = call.extras.getCharSequence(Notification.EXTRA_TITLE, "Cuộc gọi đến").toString();
                String app = CallCard.app(call);
                WatchUi.call(this, calls, name.equals("Cuộc gọi đến") ? app : name,
                        name.equals("Cuộc gọi đến") ? "Đang gọi" : app + " · Đang gọi", () -> open(call.contentIntent));
            }
            calls.setTag(keys);
        }
        handler.postDelayed(updateCalls, 1_000);
    }

    private void open(PendingIntent intent) {
        try {
            intent.send();
        } catch (PendingIntent.CanceledException ignored) {
            showNotifications();
        }
    }

    @Override public void onBackPressed() {
        if (settings) showNotifications();
        else super.onBackPressed();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(updateCalls);
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (settings) showSettings();
        else showNotifications();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        // Android stops asking after a second refusal, so another tap would do nothing.
        refused = results.length > 0 && results[0] != PackageManager.PERMISSION_GRANTED
                && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS);
        if (settings) showSettings();
        else showNotifications();
    }
}
