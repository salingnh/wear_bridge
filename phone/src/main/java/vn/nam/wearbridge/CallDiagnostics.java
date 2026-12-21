package vn.nam.wearbridge;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.os.Build;

final class CallDiagnostics {
    enum Outcome {
        RECEIVED(Packet.UNAVAILABLE, "Đang kiểm tra yêu cầu"),
        LISTENER_UNAVAILABLE(Packet.UNAVAILABLE, "Trình đọc thông báo chưa sẵn sàng"),
        EXPIRED(Packet.UNAVAILABLE, "Hết hạn theo thời gian trên S24"),
        SOURCE_DISABLED(Packet.UNAVAILABLE, "Nguồn đã tắt"),
        PROBE_ONLY(Packet.UNAVAILABLE, "Đang bật chế độ chỉ chẩn đoán thông báo nguồn"),
        SOURCE_CHANGED(Packet.UNAVAILABLE, "Thông báo nguồn đã đổi"),
        SOURCE_GONE(Packet.UNAVAILABLE, "Thông báo nguồn không còn trong danh sách đang hoạt động"),
        CONTROL_UNAVAILABLE(Packet.UNAVAILABLE, "Mã thao tác không còn khớp hoặc thông báo nguồn đã mất"),
        CANCELED(Packet.FAILED, "PendingIntent đã bị hủy"),
        SEND_FAILED(Packet.FAILED, "Lỗi khi gửi PendingIntent"),
        READ_FAILED(Packet.FAILED, "Lỗi khi kiểm tra thông báo nguồn"),
        SENT(Packet.ACCEPTED, "Đã gửi PendingIntent, chưa xác nhận kết nối");

        final String receipt;
        final String label;

        Outcome(String receipt, String label) {
            this.receipt = receipt;
            this.label = label;
        }
    }

    record ActionInfo(String type, String authentication) {
        static final ActionInfo UNKNOWN = new ActionInfo("chưa rõ", "chưa rõ");

        static ActionInfo read(Notification notification, PendingIntent target) {
            if (Build.VERSION.SDK_INT < 31) return UNKNOWN;
            try {
                String type = "chưa rõ";
                if (target.isActivity()) type = "Activity";
                else if (target.isBroadcast()) type = "broadcast";
                else if (target.isService() || target.isForegroundService()) type = "service";
                return new ActionInfo(type, authentication(notification, target));
            } catch (RuntimeException ignored) {
                return UNKNOWN;
            }
        }

        private static String authentication(Notification notification, PendingIntent target) {
            if (Build.VERSION.SDK_INT < 31 || notification.actions == null) return "chưa rõ";
            Notification.Action match = null;
            for (Notification.Action candidate : notification.actions) {
                if (candidate == null || !target.equals(candidate.actionIntent)) continue;
                if (match != null) return "chưa rõ";
                match = candidate;
            }
            if (match == null) return "chưa rõ";
            return match.isAuthenticationRequired() ? "có" : "không";
        }
    }

    record Result(Outcome outcome, ActionInfo action) {}

    static final class Attempt {
        final String button;
        final String lockAtReceipt;
        volatile Result result = new Result(Outcome.RECEIVED, ActionInfo.UNKNOWN);

        Attempt(Context context, String command) {
            button = Packet.ANSWER.equals(command) ? "Nhận" : "Từ chối";
            lockAtReceipt = lockState(context);
        }

        String finish(Outcome outcome, ActionInfo action) {
            result = new Result(outcome, action);
            return outcome.receipt;
        }

        String finish(Outcome outcome) {
            return finish(outcome, ActionInfo.UNKNOWN);
        }

        String label() {
            Result snapshot = result;
            String label = "Đã nhận nút " + button + " · S24 lúc nhận: " + lockAtReceipt
                    + "\n" + snapshot.outcome.label
                    + "\nLoại: " + snapshot.action.type + " · Action nguồn yêu cầu xác thực: "
                    + snapshot.action.authentication;
            if (snapshot.outcome == Outcome.SENT && "Activity".equals(snapshot.action.type)) {
                label += "\nAndroid có mở Activity hay không: chưa xác định";
            }
            return label;
        }
    }

    private static volatile Attempt latest;

    static Attempt receive(Context context, String command) {
        Attempt attempt = new Attempt(context, command);
        latest = attempt;
        return attempt;
    }

    static String latestLabel() {
        Attempt attempt = latest;
        return attempt == null ? "Chưa nhận thao tác cuộc gọi." : attempt.label();
    }

    private static String lockState(Context context) {
        try {
            KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
            if (keyguard != null) return keyguard.isKeyguardLocked() ? "đang khóa" : "đã mở";
        } catch (RuntimeException ignored) {
            // The lock sample is diagnostic only.
        }
        return "chưa rõ";
    }
}
