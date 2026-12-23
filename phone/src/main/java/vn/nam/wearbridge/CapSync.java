package vn.nam.wearbridge;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.PutDataRequest;
import com.google.android.gms.wearable.Wearable;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Brings the look of the caller's name to the watch. */
final class CapSync {
    /** What the phone says when the watch gives no answer, or none that this version knows. */
    static final String SILENT = "Đồng hồ không trả lời. Kiểm tra kết nối và bản Wear Bridge trên đồng hồ (cần rc.30 trở lên), rồi thử lại.";
    static final String NO_WATCH = "Không thấy đồng hồ ở gần có cài Wear Bridge. Kiểm tra kết nối rồi thử lại.";
    static final String MANY = "Có nhiều đồng hồ ở gần. Chỉ để một đồng hồ kết nối rồi thử lại.";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long PATIENCE = 8_000;

    /** The Data Layer keeps the item and delivers it when the watch is back. Sending the same choice again does nothing. */
    static PutDataRequest item(CapStyle style) {
        return PutDataRequest.create(CapStyle.PATH).setData(style.encode()).setUrgent();
    }

    static void send(Context context, CapStyle style, Runnable failed) {
        Wearable.getDataClient(context.getApplicationContext()).putDataItem(item(style)).addOnFailureListener(error -> failed.run());
    }

    /** Asks the watch to show the name for a moment. Answers once, on the main thread, with a text for the owner. */
    static void tryOnWatch(Context context, CapStyle style, Consumer<String> answer) {
        Context app = context.getApplicationContext();
        AtomicBoolean answered = new AtomicBoolean();
        Consumer<String> first = text -> MAIN.post(() -> { if (answered.compareAndSet(false, true)) answer.accept(text); });
        MAIN.postDelayed(() -> first.accept(SILENT), PATIENCE);
        PhoneState.nodes(app, nodes -> {
            List<Node> near = nodes.stream().filter(Node::isNearby).collect(Collectors.toList());
            if (near.size() != 1) {
                first.accept(near.isEmpty() ? NO_WATCH : MANY);
                return;
            }
            Wearable.getMessageClient(app).sendRequest(near.get(0).getId(), CapStyle.TRY_PATH, style.encode())
                    .addOnSuccessListener(data -> first.accept(meaning(data)))
                    .addOnFailureListener(error -> first.accept(SILENT));
        }, () -> first.accept(SILENT));
    }

    static String meaning(byte[] answer) {
        return switch (answer == null ? "" : new String(answer, StandardCharsets.UTF_8)) {
            case CapStyle.SHOWN -> "Đang hiện trên đồng hồ trong khoảng 5 giây.";
            case CapStyle.LOCKED -> "Đồng hồ đang khóa nên không hiện tên. Mở khóa đồng hồ rồi thử lại.";
            case CapStyle.ASLEEP -> "Màn hình đồng hồ đang tắt. Bật màn hình rồi thử lại.";
            case CapStyle.NO_GRANT -> "Đồng hồ chưa được cấp quyền hiện tên. Làm theo một trong hai cách bên dưới.";
            case CapStyle.MUTED -> "Thông báo của Wear Bridge trên đồng hồ đang tắt, nên cuộc gọi thật cũng không hiện tên. Bật thông báo rồi thử lại.";
            case CapStyle.RINGING -> "Đồng hồ đang có cuộc gọi. Thử lại sau.";
            case CapStyle.REFUSED -> "Đồng hồ không cho hiện tên lúc này. Kiểm tra lại quyền trên đồng hồ.";
            default -> SILENT;
        };
    }
}
