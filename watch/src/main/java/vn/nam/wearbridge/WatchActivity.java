package vn.nam.wearbridge;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.json.JSONException;

public final class WatchActivity extends Activity {
    private static final String WEAR_SETTINGS = "com.google.android.apps.wearable.settings";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable updateCalls = this::renderCalls;
    private LinearLayout calls;
    private TextView status;
    private boolean settings;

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
        status = Ui.text(this, box, "", 14);
        Ui.button(this, box, "Cho phép thông báo", () -> {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 3);
            else refresh();
        });
        Switch priority = new Switch(this);
        priority.setText("Ưu tiên tin nhắn");
        priority.setMinHeight(Ui.px(this, 48));
        priority.setChecked(WatchReceiver.priorityMessages(this));
        priority.setOnCheckedChangeListener((button, checked) -> WatchReceiver.setPriorityMessages(this, checked));
        box.addView(priority);
        callerBanner(box);
        Ui.button(this, box, "Làm mới", this::refresh);
        Ui.text(this, box, "Gửi một tin giả từ Wear Bridge trên điện thoại để thử.", 13);
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            Ui.button(this, box, "Thử ảnh trên đồng hồ", this::showLocalPreview);
            Ui.button(this, box, "Mẫu giao diện", this::showDemo);
        }
        Ui.button(this, box, "Về thông báo", this::showNotifications);
        refresh();
    }

    private void callerBanner(LinearLayout box) {
        boolean on = Settings.canDrawOverlays(this);
        Intent page = overlayPage();
        String state = on ? "Đang bật. Tên chỉ hiện khi đồng hồ đã mở khóa."
                : page == null ? "Đang tắt. Đồng hồ này không có trang cài đặt để bật."
                : "Đang tắt. Chạm để mở trang cấp quyền.";
        if (page == null) Ui.text(this, box, "Tên trên màn gọi\n" + state, 14);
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
        WatchUi.heading(this, box, "Thông báo");
        calls = new LinearLayout(this);
        calls.setOrientation(LinearLayout.VERTICAL);
        box.addView(calls, new LinearLayout.LayoutParams(-1, -2));
        var sources = MessageInbox.sources(System.currentTimeMillis());
        for (var source : sources.entrySet()) {
            Packet latest = source.getValue().packet();
            String body = latest.text.isEmpty() ? "Ảnh xem trước" : latest.text;
            if (!latest.sender.isEmpty()) body = latest.sender + ": " + body;
            WatchUi.row(this, box, source.getKey().isEmpty() ? "Tin nhắn" : source.getKey(),
                    Packet.crop(body, 64), () -> startActivity(MessageInbox.open(this, source.getKey())));
        }
        for (StatusBarNotification active : manager().getActiveNotifications()) {
            // Cards can outlive the messages in memory when Wear OS stops this process.
            if (!MessageInbox.isCard(active)) continue;
            Notification notification = active.getNotification();
            String app = MessageInbox.app(notification);
            if (sources.containsKey(app)) continue;
            String text = notification.extras.getCharSequence(Notification.EXTRA_TEXT, "").toString();
            WatchUi.row(this, box, app, text.isEmpty() ? "Ảnh xem trước" : text,
                    () -> open(MessageInbox.open(notification)));
        }
        WatchUi.row(this, box, "Cài đặt", "", this::showSettings);
        renderCalls();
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
            for (StatusBarNotification entry : active) {
                Notification call = entry.getNotification();
                String name = call.extras.getCharSequence(Notification.EXTRA_TITLE, "Cuộc gọi đến").toString();
                String app = CallCard.app(call);
                String title = name.equals("Cuộc gọi đến") ? name : name + " đang gọi";
                WatchUi.row(this, calls, title, app,
                        () -> open(call.contentIntent));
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

    private void showDemo() {
        long now = System.currentTimeMillis() - 10;
        String chat = "01000000-0000-4000-8000-000000000001";
        String photos = "01000000-0000-4000-8000-000000000002";
        String person = "01000000-0000-4000-8000-000000000003";
        byte[] image = DemoImage.jpeg();
        try {
            for (Packet sample : new Packet[]{
                    demoMessage("text1", "Messenger mẫu", "Minh", "Mình tới rồi", now + 2, null, chat, person, ""),
                    demoMessage("text2", "Messenger mẫu", "Minh", "Anh xuống nhé", now + 3, null, chat, person,
                            UUID.randomUUID().toString()),
                    demoMessage("photo1", "WhatsApp mẫu", "Lan", "Ảnh thử số 1", now, image, photos, person, ""),
                    demoMessage("photo2", "WhatsApp mẫu", "Lan", "Ảnh thử số 2", now + 1, image, photos, person, ""),
                    new Packet("call", "demo-call", "Messenger mẫu", "Minh", "", now, null,
                            "", "", UUID.randomUUID().toString())}) {
                WatchReceiver.show(this, "local_ui_demo", sample.encode());
            }
            showNotifications();
        } catch (JSONException e) {
            status.setText("Không thể tạo mẫu giao diện.");
        }
    }

    private static Packet demoMessage(String id, String app, String sender, String text, long time, byte[] image,
            String thread, String person, String reply) {
        return new Packet("msg", id, app, sender, text, time, image, reply, thread)
                .withConversation(person, "", true);
    }

    @Override public void onBackPressed() {
        if (settings) showNotifications();
        else super.onBackPressed();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(updateCalls);
        super.onPause();
    }
    private void showLocalPreview() {
        Packet sample = new Packet("msg", UUID.randomUUID().toString(), "Kiểm thử đồng hồ",
                "Minh · Liên hệ thử", "Ảnh kiểm thử trên đồng hồ", System.currentTimeMillis(), DemoImage.jpeg());
        try {
            WatchReceiver.show(this, "local_test", sample.encode());
            refresh();
        } catch (JSONException e) {
            status.setText("Không thể đóng gói ảnh thử.");
        }
    }
    @Override protected void onResume() {
        super.onResume();
        if (settings) showSettings();
        else showNotifications();
    }
    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) {
        super.onRequestPermissionsResult(r,p,g);
        refresh();
    }
    private void refresh() {
        if (status == null) return;
        boolean allowed = getSystemService(NotificationManager.class).areNotificationsEnabled();
        status.setText((allowed ? "Thông báo: đã bật" : "Thông báo: chưa bật") + "\n" + WatchReceiver.last);
    }
}
