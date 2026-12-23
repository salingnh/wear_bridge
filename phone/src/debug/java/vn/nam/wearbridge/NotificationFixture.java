package vn.nam.wearbridge;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.widget.LinearLayout;
import java.util.UUID;

public final class NotificationFixture extends BroadcastReceiver {
    private static final String CHANNEL = "android_test_fixture", TAG = "wear_bridge_fixture";
    private static final String REPLY = "fixture_reply", END = "fixture_end";
    static final int CALL = 41;
    private static final int TEXT = 42, PHOTO = 43;

    static void addControls(Activity activity, LinearLayout box) {
        String mockCallId = UUID.randomUUID().toString();
        PhoneUi.section(activity, box, "Kiểm thử đường truyền");
        PhoneUi.secondary(activity, box, "Gửi cuộc gọi giả", () -> send(activity, "call", mockCallId, ""));
        PhoneUi.secondary(activity, box, "Kết thúc cuộc gọi giả", () -> send(activity, "clear", mockCallId, ""));
        PhoneUi.secondary(activity, box, "Gửi tin chữ giả", () ->
                send(activity, "msg", UUID.randomUUID().toString(), "Chào từ điện thoại thử nghiệm."));
        PhoneUi.secondary(activity, box, "Gửi ảnh giả", () -> PhoneState.send(activity.getApplicationContext(),
                new Packet("msg", UUID.randomUUID().toString(), "Kiểm thử", "Lan (giả)", "Ảnh kiểm thử",
                        System.currentTimeMillis(), DemoImage.jpeg()), () -> true));
        PhoneUi.section(activity, box, "Kiểm thử qua thông báo Android");
        PhoneUi.text(activity, box, "Cần quyền Truy cập thông báo và quyền đăng thông báo trên điện thoại. Có thể giữ chế độ chỉ chẩn đoán khi dùng dữ liệu giả.", 14, R.color.text_muted);
        PhoneUi.secondary(activity, box, "Đăng cuộc gọi Android thử", () -> runFixture(activity, () -> postCall(activity)));
        PhoneUi.secondary(activity, box, "Kết thúc cuộc gọi Android thử", () -> endCall(activity));
        PhoneUi.secondary(activity, box, "Đăng tin chữ có trả lời", () -> runFixture(activity, () -> postMessage(activity, false)));
        PhoneUi.secondary(activity, box, "Đăng tin ảnh có trả lời", () -> runFixture(activity, () -> postMessage(activity, true)));
    }

    private static void runFixture(Activity activity, Runnable action) {
        NotificationManager manager = activity.getSystemService(NotificationManager.class);
        if (manager.areNotificationsEnabled()) {
            action.run();
        } else if (Build.VERSION.SDK_INT >= 33
                && activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 4);
        } else {
            activity.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName()));
        }
    }

    private static void send(Activity activity, String kind, String id, String text) {
        PhoneState.send(activity.getApplicationContext(),
                new Packet(kind, id, "Kiểm thử", "Lan (giả)", text, System.currentTimeMillis(), null), () -> true);
    }
    static boolean matches(Context context, StatusBarNotification notification) {
        return context.getPackageName().equals(notification.getPackageName())
                && ((notification.getTag() == null && notification.getId() == CALL)
                || (TAG.equals(notification.getTag()) && (notification.getId() == TEXT || notification.getId() == PHOTO)));
    }

    private static Notification.Builder builder(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Thông báo Android thử nghiệm",
                NotificationManager.IMPORTANCE_LOW));
        return new Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_bridge)
                .setLocalOnly(true).setVisibility(Notification.VISIBILITY_PRIVATE);
    }

    static void postCall(Context context) {
        context.startForegroundService(new Intent(context, FixtureCallService.class));
    }

    static Notification incomingCall(Context context) {
        PendingIntent end = PendingIntent.getBroadcast(context, 0,
                new Intent(context, NotificationFixture.class).setAction(END), PendingIntent.FLAG_IMMUTABLE);
        Person caller = new Person.Builder().setName("Lan · Liên hệ thử").setImportant(true).build();
        Notification.Builder builder = builder(context).setCategory(Notification.CATEGORY_CALL)
                .setContentTitle(caller.getName()).setContentText("Cuộc gọi đến").setTimeoutAfter(Packet.CALL_TTL)
                // WhatsApp rings with an ongoing group summary.
                .setOngoing(true).setGroup("fixture_call").setGroupSummary(true);
        if (Build.VERSION.SDK_INT >= 31) builder.setStyle(Notification.CallStyle.forIncomingCall(caller, end, end));
        return builder.build();
    }

    static void endCall(Context context) {
        context.stopService(new Intent(context, FixtureCallService.class));
    }

    static void postMessage(Context context, boolean withPhoto) {
        int id = withPhoto ? PHOTO : TEXT;
        String text = withPhoto ? "Ảnh kiểm thử Android" : "Tin nhắn kiểm thử — tiếng Việt 📩";
        Person sender = new Person.Builder().setName("Minh · Liên hệ thử").build();
        Person self = new Person.Builder().setName("Điện thoại thử").build();
        Notification.Builder builder = builder(context).setCategory(Notification.CATEGORY_MESSAGE)
                .setContentTitle(sender.getName()).setContentText(text)
                .setTimeoutAfter(Packet.MESSAGE_TTL);
        if (withPhoto) {
            byte[] jpeg = DemoImage.jpeg();
            if (jpeg != null) {
                builder.setStyle(new Notification.BigPictureStyle().bigPicture(
                        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length)));
            }
        } else {
            builder.setStyle(new Notification.MessagingStyle(self).addMessage(text, System.currentTimeMillis(), sender));
        }
        PendingIntent pending = PendingIntent.getBroadcast(context, id,
                new Intent(context, NotificationFixture.class).setAction(REPLY).putExtra("fixture_id", id),
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        builder.addAction(new Notification.Action.Builder(null, "Trả lời", pending)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
                .addRemoteInput(new RemoteInput.Builder(REPLY).setLabel("Phản hồi kiểm thử").build()).build());
        context.getSystemService(NotificationManager.class).notify(TAG, id, builder.build());
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (END.equals(intent.getAction())) {
            endCall(context);
        } else if (REPLY.equals(intent.getAction())) {
            Bundle results = RemoteInput.getResultsFromIntent(intent);
            CharSequence text = results == null ? null : results.getCharSequence(REPLY);
            if (text != null && text.length() > 0) {
                int id = intent.getIntExtra("fixture_id", 0);
                String type = id == PHOTO ? "Ảnh thử" : "Tin chữ thử";
                PhoneState.lastProbe = type + " · đã nhận RemoteInput (" + text.length() + " ký tự).";
                context.getSystemService(NotificationManager.class).cancel(TAG, id);
            }
        }
    }
}
