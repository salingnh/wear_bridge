package vn.nam.wearbridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import com.google.android.gms.wearable.Asset;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.PutDataRequest;
import com.google.android.gms.wearable.Wearable;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Brings the look of the caller's name to the watch. */
final class CapSync {
    /** What the phone says when the watch gives no answer, or none that this version knows. */
    static final String SILENT = "Đồng hồ không trả lời. Kiểm tra kết nối và bản Wear Bridge trên đồng hồ (cần rc.32 trở lên), rồi thử lại.";
    static final String NO_WATCH = "Không thấy đồng hồ ở gần có cài Wear Bridge. Kiểm tra kết nối rồi thử lại.";
    static final String MANY = "Có nhiều đồng hồ ở gần. Chỉ để một đồng hồ kết nối rồi thử lại.";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** An older version on the watch never says that a look is installed. */
    static final String LATE = "Đồng hồ chưa cài xong giao diện này. Kiểm tra kết nối và bản Wear Bridge trên đồng hồ (cần rc.32 trở lên), rồi thử lại.";
    private static final long PATIENCE = 8_000, INSTALL_PATIENCE = 20_000;

    /** The Data Layer keeps the item with its files and delivers it when the watch is back. */
    static PutDataRequest item(CapKit kit) {
        PutDataRequest item = PutDataRequest.create(CapStyle.PATH).setData(kit.style().encode()).setUrgent();
        if (kit.image() != null) item.putAsset(CapStyle.IMAGE, Asset.createFromBytes(kit.image()));
        if (kit.type() != null) item.putAsset(CapStyle.TYPE, Asset.createFromBytes(kit.type()));
        return item;
    }

    /** The Data Layer, as far as a look needs it. */
    interface Way {
        void put(Context app, PutDataRequest item, Runnable done, Runnable failed);

        /** What the watches say that they have installed. Answers on the main thread, or never. */
        void installed(Context app, Consumer<Set<String>> answer);
    }

    static final Way DATA_LAYER = new Way() {
        @Override public void put(Context app, PutDataRequest item, Runnable done, Runnable failed) {
            Wearable.getDataClient(app).putDataItem(item).addOnSuccessListener(put -> done.run()).addOnFailureListener(error -> failed.run());
        }

        @Override public void installed(Context app, Consumer<Set<String>> answer) {
            Uri all = new Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(CapStyle.INSTALLED_PATH).build();
            Wearable.getDataClient(app).getDataItems(all).addOnSuccessListener(items -> {
                Set<String> texts = new HashSet<>();
                for (DataItem item : items) if (item.getData() != null) texts.add(new String(item.getData(), StandardCharsets.UTF_8));
                items.release();
                answer.accept(texts);
            });
        }
    };
    static Way way = DATA_LAYER;
    private static final String SENT = "cap_sent", SENT_BY = "cap_sent_by";
    /** On its way, and not yet confirmed. */
    private static String going;

    /**
     * Sends a look, unless it is what was sent last. The text has the hash of each file, so it stands for them as well.
     * Main thread only.
     */
    static void send(Context context, CapKit kit, Runnable failed) {
        SharedPreferences store = PhoneState.config(context);
        String text = kit.style().text();
        if (text.equals(going != null ? going : store.getString(SENT, null))) return;
        going = text;
        way.put(context.getApplicationContext(), item(kit), () -> {
            store.edit().putString(SENT, text).apply();
            if (text.equals(going)) going = null;
        }, () -> {
            // Nobody knows what arrived, so the next choice goes out in any case.
            store.edit().remove(SENT).apply();
            if (text.equals(going)) going = null;
            failed.run();
        });
    }

    /** Once for every version: an earlier one sent no files, or drew them in another way. */
    static void afterUpdate(Context context) {
        SharedPreferences store = PhoneState.config(context);
        if (!CapStyle.saved(store)) return;
        long version;
        try {
            version = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).getLongVersionCode();
        } catch (PackageManager.NameNotFoundException impossible) {
            return;
        }
        if (store.getLong(SENT_BY, 0) == version && store.contains(SENT)) return;
        store.edit().putLong(SENT_BY, version).apply();
        MAIN.post(() -> send(context, CapKit.load(context), () -> {}));
    }

    /** Says whether a watch has installed exactly this look. */
    static void installed(Context context, CapKit kit, Consumer<Boolean> answer) {
        way.installed(context.getApplicationContext(), texts -> answer.accept(texts.contains(kit.style().text())));
    }

    /** Asks the watch to show the name for a moment. Answers once, on the main thread, with a text for the owner. */
    static void tryOnWatch(Context context, CapKit kit, Consumer<String> answer) {
        Context app = context.getApplicationContext();
        AtomicBoolean answered = new AtomicBoolean();
        Consumer<String> first = text -> MAIN.post(() -> { if (answered.compareAndSet(false, true)) answer.accept(text); });
        AtomicBoolean ready = new AtomicBoolean();
        MAIN.postDelayed(() -> { if (!ready.get()) first.accept(LATE); }, INSTALL_PATIENCE);
        PhoneState.nodes(app, nodes -> {
            List<Node> near = nodes.stream().filter(Node::isNearby).collect(Collectors.toList());
            if (near.size() != 1) {
                first.accept(near.isEmpty() ? NO_WATCH : MANY);
                return;
            }
            whenInstalled(app, kit, answered, () -> {
                if (!ready.compareAndSet(false, true)) return;
                MAIN.postDelayed(() -> first.accept(SILENT), PATIENCE);
                Wearable.getMessageClient(app).sendRequest(near.get(0).getId(), CapStyle.TRY_PATH, kit.style().encode())
                        .addOnSuccessListener(data -> first.accept(meaning(data)))
                        .addOnFailureListener(error -> first.accept(SILENT));
            });
        }, () -> first.accept(SILENT));
    }

    /** The watch would show the look that it has, and the owner wants to see the new one. */
    private static void whenInstalled(Context app, CapKit kit, AtomicBoolean over, Runnable ready) {
        if (over.get()) return;
        installed(app, kit, yes -> {
            if (yes) ready.run();
            else MAIN.postDelayed(() -> whenInstalled(app, kit, over, ready), 500);
        });
    }

    static String meaning(byte[] answer) {
        return switch (answer == null ? "" : new String(answer, StandardCharsets.UTF_8)) {
            case CapStyle.SHOWN -> "Đang hiện trên đồng hồ trong khoảng 5 giây.";
            case CapStyle.LOCKED -> "Đồng hồ đang khóa nên không hiện tên. Mở khóa đồng hồ rồi thử lại.";
            case CapStyle.ASLEEP -> "Màn hình đồng hồ đang tắt. Bật màn hình rồi thử lại.";
            case CapStyle.NO_GRANT -> "Đồng hồ chưa được cấp quyền hiện tên. Xem mục Cách bật tên trên màn gọi ở cuối trang.";
            case CapStyle.NOT_YET -> LATE;
            case CapStyle.MUTED -> "Thông báo của Wear Bridge trên đồng hồ đang tắt, nên cuộc gọi thật cũng không hiện tên. Bật thông báo rồi thử lại.";
            case CapStyle.RINGING -> "Đồng hồ đang có cuộc gọi. Thử lại sau.";
            case CapStyle.REFUSED -> "Đồng hồ không cho hiện tên lúc này. Kiểm tra lại quyền trên đồng hồ.";
            default -> SILENT;
        };
    }
}
