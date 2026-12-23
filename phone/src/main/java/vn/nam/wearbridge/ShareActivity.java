package vn.nam.wearbridge;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.UUID;

public final class ShareActivity extends Activity {
    private Button send;
    private TextView status;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = PhoneUi.screen(this, "Gửi ảnh sang đồng hồ");
        Object stream = getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
        boolean valid = Intent.ACTION_SEND.equals(getIntent().getAction()) && stream instanceof Uri;
        TextView about = PhoneUi.text(this, box, valid
                ? "Đồng hồ ở gần sẽ nhận một ảnh thu nhỏ. Ảnh tự ẩn sau 5 phút."
                : "Không nhận được ảnh. Mở lại ảnh rồi chọn Chia sẻ → Wear Bridge.", 16, R.color.text);
        about.setPadding(0, Ui.px(this, 8), 0, Ui.px(this, 8));
        if (valid) {
            send = PhoneUi.primary(this, box, "Gửi ảnh", () -> {
                send.setEnabled(false);
                send.setAlpha(.5f);
                say("Đang tìm đồng hồ…");
                PhoneState.checkWatch(this, watch -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (watch == PhoneStatus.Watch.NEARBY) readAndSend((Uri) stream);
                    else done(watch.problem + ". " + watch.advice);
                });
            });
        }
        PhoneUi.secondary(this, box, "Đóng", this::finish);
        status = PhoneUi.text(this, box, "", 16, R.color.text);
        status.setPadding(0, Ui.px(this, 16), 0, 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        PhoneUi.set(status, "");
    }

    private void readAndSend(Uri uri) {
        say("Đang đọc ảnh…");
        new Thread(() -> {
            byte[] image = Preview.read(getApplicationContext(), uri);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (image == null) {
                    done("Không đọc được ảnh này. Thử lưu ảnh vào máy rồi chia sẻ lại.");
                    return;
                }
                PhoneState.send(getApplicationContext(), new Packet("msg", UUID.randomUUID().toString(),
                        "Ảnh chia sẻ", "", "Đã chia sẻ từ điện thoại", System.currentTimeMillis(), image), () -> true);
                done("Đã yêu cầu gửi. Xem thông báo trên đồng hồ.");
            });
        }, "wear-share").start();
    }

    private void done(String result) {
        send.setEnabled(true);
        send.setAlpha(1);
        say(result);
    }

    private void say(String text) {
        PhoneUi.set(status, text);
    }
}
