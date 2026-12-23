package vn.nam.wearbridge;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import com.google.android.gms.wearable.*;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;

final class PhoneState {
    enum Source {
        PHONE("Điện thoại", "com.samsung.android.dialer", "com.samsung.android.incallui",
                "com.android.server.telecom", "com.google.android.dialer", "com.android.dialer"),
        SMS("SMS / Tin nhắn", "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms"),
        ZALO("Zalo", "com.zing.zalo"),
        MESSENGER("Messenger", "com.facebook.orca", "com.facebook.mlite"),
        FACEBOOK("Facebook", "com.facebook.katana", "com.facebook.lite"),
        VIBER("Viber", "com.viber.voip"),
        KAKAOTALK("KakaoTalk", "com.kakao.talk"),
        WHATSAPP("WhatsApp", "com.whatsapp"),
        WHATSAPP_BUSINESS("WhatsApp Business", "com.whatsapp.w4b"),
        TELEGRAM("Telegram", "org.telegram.messenger", "org.telegram.messenger.web"),
        FIXTURE("Kiểm thử Android", "vn.nam.wearbridge");

        final String label;
        final String[] packages;
        Source(String label, String... packages) { this.label = label; this.packages = packages; }

        boolean requiresExplicitIncomingCall() {
            return switch (this) {
                case VIBER, KAKAOTALK, WHATSAPP, WHATSAPP_BUSINESS, TELEGRAM -> true;
                default -> false;
            };
        }

        static Source from(String pkg) {
            for (Source source : values()) {
                for (String candidate : source.packages) if (candidate.equals(pkg)) return source;
            }
            return null;
        }
    }
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    static volatile String lastProbe = "Chưa đọc sự kiện nào.";
    static volatile String lastRoute = "Chưa gửi.";
    static volatile String lastCallCheck = "Nút gọi Watch8: chưa kiểm tra.";
    static volatile String lastWatchAction = "Chưa nhận thao tác từ đồng hồ.";
    static SharedPreferences config(Context c) { return c.getSharedPreferences("settings", Context.MODE_PRIVATE); }
    static boolean enabled(Context c, Source source) {
        return source != null && source != Source.FIXTURE && config(c).getBoolean(source.packages[0], false);
    }
    static void setEnabled(Context c, Source source, boolean enabled) {
        config(c).edit().putBoolean(source.packages[0], enabled).apply();
    }
    /** The ten apps that the owner can switch. */
    static List<Source> choices() {
        return Arrays.stream(Source.values()).filter(source -> source != Source.FIXTURE).collect(Collectors.toList());
    }
    /** All at once, so that the relay never sees half of a change. */
    static void setEnabled(Context c, Set<Source> on) {
        SharedPreferences.Editor editor = config(c).edit();
        for (Source source : choices()) editor.putBoolean(source.packages[0], on.contains(source));
        editor.apply();
    }
    static Set<Source> enabled(Context c) {
        Set<Source> on = EnumSet.noneOf(Source.class);
        for (Source source : choices()) if (enabled(c, source)) on.add(source);
        return on;
    }
    static boolean probeOnly(Context c) { return config(c).getBoolean("probe_only", true); }
    static void setProbeOnly(Context c, boolean only) { config(c).edit().putBoolean("probe_only", only).apply(); }
    static boolean canRead(Context c) {
        return c.getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(new ComponentName(c, BridgeListener.class));
    }
    /** Explains the access first, unless the owner already gave it. */
    static void askForAccess(Activity activity) {
        if (canRead(activity)) openAccessSettings(activity);
        else activity.startActivity(new Intent(activity, ConsentActivity.class));
    }
    static void openAccessSettings(Activity activity) {
        activity.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
    }
    /** Answers once on the main thread, with UNKNOWN when the system gives no answer in time. */
    static void checkWatch(Context c, Consumer<PhoneStatus.Watch> answer) {
        AtomicBoolean answered = new AtomicBoolean();
        Consumer<PhoneStatus.Watch> first = watch -> { if (answered.compareAndSet(false, true)) answer.accept(watch); };
        MAIN.postDelayed(() -> first.accept(PhoneStatus.Watch.UNKNOWN), 5_000);
        nodes(c, nodes -> first.accept(PhoneStatus.Watch.nearby(nodes.stream().filter(Node::isNearby).count())),
                () -> first.accept(PhoneStatus.Watch.UNKNOWN));
    }
    static void nodes(Context c, Consumer<Set<Node>> ok, Runnable failure) {
        Wearable.getCapabilityClient(c).getCapability(Packet.CAPABILITY, CapabilityClient.FILTER_REACHABLE)
            .addOnSuccessListener(info -> ok.accept(info.getNodes())).addOnFailureListener(e -> failure.run());
    }
    static void send(Context c, Packet event, BooleanSupplier enabled) {
        Runnable retry = () -> {
            // Without its "clear" the watch keeps showing an ended call.
            if ("clear".equals(event.kind) && event.expires() > System.currentTimeMillis())
                MAIN.postDelayed(() -> send(c, event, enabled), 5_000);
        };
        final byte[] bytes;
        try { bytes = event.encode(); } catch (Exception e) { lastRoute = "Không thể đóng gói sự kiện."; return; }
        nodes(c, nodes -> {
            if (event.expires() <= System.currentTimeMillis()) return;
            Node target = null;
            for (Node node : nodes) {
                if (!node.isNearby()) continue;
                if (target != null) { lastRoute = "Có nhiều đồng hồ gần. Chỉ kết nối một đồng hồ để thử."; return; }
                target = node;
            }
            if (target == null) { lastRoute = "Không tìm thấy đồng hồ ở gần có cài Wear Bridge."; retry.run(); return; }
            if (!enabled.getAsBoolean()) return;
            Wearable.getMessageClient(c).sendMessage(target.getId(), Packet.PATH, bytes)
                .addOnSuccessListener(id -> lastRoute = "Đã gửi cho Data Layer; chưa có xác nhận đã hiển thị.")
                .addOnFailureListener(e -> { lastRoute = "Chưa gửi được qua Data Layer."; retry.run(); });
        }, () -> { lastRoute = "Không truy cập được Data Layer."; retry.run(); });
    }
}
