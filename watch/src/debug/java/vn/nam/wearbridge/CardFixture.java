package vn.nam.wearbridge;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;
import android.widget.LinearLayout;
import com.google.android.gms.wearable.Asset;
import com.google.android.gms.wearable.PutDataRequest;
import com.google.android.gms.wearable.Wearable;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import java.util.function.BiConsumer;
import org.json.JSONException;

/** Posts synthetic cards: adb shell am broadcast -n vn.nam.wearbridge/.CardFixture --es scene group */
public final class CardFixture extends BroadcastReceiver {
    private static final String NODE = "local_fixture", CALL_ID = "fixture-call";
    private static String latest = "";
    private static final String CHAT = "01000000-0000-4000-8000-00000000000";

    static void addControls(Activity activity, LinearLayout box, Runnable posted) {
        WatchUi.row(activity, box, "Thử ảnh trên đồng hồ", "", () -> {
            post(activity.getApplicationContext(), "photo");
            posted.run();
        });
        WatchUi.row(activity, box, "Mẫu giao diện", "", () -> {
            for (String scene : new String[]{"direct", "photos", "call"}) post(activity.getApplicationContext(), scene);
            posted.run();
        });
    }

    @Override public void onReceive(Context context, Intent intent) {
        String style = intent.getStringExtra("style");
        // The files of a look are put into files/fixture before.
        if ("sync".equals(intent.getStringExtra("scene"))) {
            sync(context.getApplicationContext(), style);
            return;
        }
        if (style != null) Log.i("CardFixture", "installed " + CapStore.install(context, style.getBytes(StandardCharsets.UTF_8),
                name -> new FileInputStream(new File(context.getFilesDir(), "fixture/" + name))));
        String scene = intent.getStringExtra("scene");
        if (scene != null) post(context.getApplicationContext(), scene);
    }

    /** The way of the phone's choice, as far as one device can go: Play services gives it to WatchReceiver. */
    private static void sync(Context context, String style) {
        PutDataRequest item = PutDataRequest.create(CapStyle.PATH).setData(style.getBytes(StandardCharsets.UTF_8)).setUrgent();
        for (String name : new String[]{CapStyle.IMAGE, CapStyle.TYPE}) {
            File file = new File(context.getFilesDir(), "fixture/" + name);
            if (style.contains("\"" + name + "\"") && file.exists()) {
                try {
                    item.putAsset(name, Asset.createFromBytes(Files.readAllBytes(file.toPath())));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        long start = SystemClock.elapsedRealtime();
        BiConsumer<Context, byte[]> confirm = WatchReceiver.confirm;
        WatchReceiver.confirm = (app, data) -> {
            WatchReceiver.confirm = confirm;
            Log.i("CardFixture", "installed after " + (SystemClock.elapsedRealtime() - start) + " ms");
            confirm.accept(app, data);
        };
        Wearable.getDataClient(context).putDataItem(item).addOnCompleteListener(done -> Log.i("CardFixture", "put " + done.isSuccessful()));
    }

    private static void post(Context context, String scene) {
        try {
            draw(context, scene);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void draw(Context context, String scene) throws JSONException {
        long now = System.currentTimeMillis() - 100;
        String reply = UUID.randomUUID().toString();
        CapStyle style = CapStore.current(context).style();
        switch (scene) {
            case "direct" -> {
                show(context, message("d1", "Messenger", "Minh Anh", "Mình tới rồi", now, null, 1, 1, "", true, ""));
                show(context, message("d2", "Messenger", "Minh Anh", "Anh xuống cổng sau nhé, cổng trước đang sửa đường", now + 1, null, 1, 1, "", true, reply));
            }
            case "group" -> {
                show(context, message("g1", "Zalo", "Lan", "Tối nay ăn gì mọi người?", now, null, 2, 2, "Nhóm nấu ăn cuối tuần", false, ""));
                show(context, message("g2", "Zalo", "Lan", "Mình mua bún rồi", now + 1, null, 2, 2, "Nhóm nấu ăn cuối tuần", false, ""));
                show(context, message("g3", "Zalo", "Nguyễn Hoàng Phương Uyên", "Để mình ghé chợ mua thêm rau thơm với chanh", now + 2, null, 2, 3, "Nhóm nấu ăn cuối tuần", false, reply));
            }
            case "multi" -> {
                show(context, message("m1", "WhatsApp", "Minh Anh", "Họp lúc 3 giờ nhé", now, null, 3, 1, "", true, UUID.randomUUID().toString()));
                show(context, message("m2", "WhatsApp", "Lan", "Đã đặt bàn", now + 1, null, 4, 2, "Nhóm nấu ăn", false, reply));
            }
            // A chat whose source notification was removed and posted again keeps its scope.
            case "again" -> show(context, message("d3-" + now, "Messenger", "Minh Anh", "Mình đang ở cổng sau", now, null, 1, 1, "", true, reply));
            case "two", "chats" -> {
                for (int i = 1; i <= ("two".equals(scene) ? 2 : 5); i++) {
                    show(context, message("c" + i, "Messenger", "Bạn mẫu " + i, "Tin thử " + i, now + i, null, 10 + i, 10 + i, "", true,
                            CHAT.replaceFirst("01", "02") + i));
                }
            }
            case "long" -> show(context, message("l" + now, "WhatsApp", "Nguyễn Hoàng Phương Uyên Trần Thị Thanh",
                    "Chiều nay họp lúc 3 giờ nhé", now, null, 7, 7, "", true, reply));
            // Stands in for the phone's receipt, which needs a paired phone.
            case "accepted" -> MessageInbox.settle(context, NODE, latest, "Mình xuống ngay", Packet.ACCEPTED);
            case "photo" -> show(context, message("p1", "Viber", "Quỳnh", "", now, DemoImage.jpeg(), 5, 4, "", true, reply));
            case "photos" -> {
                show(context, message("q1", "Telegram", "Quỳnh", "", now, DemoImage.jpeg(), 6, 4, "", true, ""));
                show(context, message("q2", "Telegram", "Quỳnh", "Ảnh này nữa", now + 1, DemoImage.jpeg(), 6, 4, "", true, reply));
            }
            case "call" -> show(context, new Packet("call", CALL_ID, "Messenger", "Nguyễn Thị Minh Anh", "", now, null, "", "", reply).withAvatar(face()).withRequestResponse());
            case "call-long" -> show(context, new Packet("call", CALL_ID, "WhatsApp Business", "Nguyễn Hoàng Phương Uyên Trần Thị Thanh Thảo", "", now, null, "", "", reply).withAvatar(face()).withRequestResponse());
            case "call-short" -> show(context, new Packet("call", CALL_ID, "Zalo", "Lan", "", now, null, "", "", reply).withAvatar(face()).withRequestResponse());
            case "clear" -> show(context, new Packet("clear", CALL_ID, "", "", "", now, null));
            case "try" -> Log.i("CardFixture", CallBanner.tryOut(context, style));
            default -> throw new IllegalArgumentException(scene);
        }
    }

    private static byte[] face() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        CapDemo.picture().compress(Bitmap.CompressFormat.JPEG, 70, bytes);
        return bytes.toByteArray();
    }

    private static void show(Context context, Packet packet) throws JSONException {
        if (!packet.replyToken.isEmpty()) latest = packet.replyToken;
        WatchReceiver.show(context, NODE, packet.encode());
    }

    private static Packet message(String id, String app, String sender, String text, long at, byte[] jpeg,
            int thread, int person, String conversation, boolean direct, String reply) {
        return new Packet("msg", id, app, sender, text, at, jpeg, reply, CHAT + Integer.toHexString(thread))
                .withConversation(CHAT + Integer.toHexString(person), conversation, direct);
    }
}
