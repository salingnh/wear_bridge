package vn.nam.wearbridge;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.UUID;

public final class ShareActivity extends Activity {
    private Button send;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = Ui.column(this, 24);
        Ui.text(this, box, "Chia sẻ ảnh sang đồng hồ", 24);
        Object stream = getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
        if (!Intent.ACTION_SEND.equals(getIntent().getAction()) || !(stream instanceof Uri)) {
            Ui.text(this, box, "Không nhận được ảnh.", 16);
            Ui.button(this, box, "Đóng", this::finish);
            return;
        }
        Uri uri = (Uri) stream;
        Ui.text(this, box, "Chỉ gửi ảnh thu nhỏ tới một đồng hồ gần đã cài Wear Bridge. Ảnh trên thông báo sẽ hết hạn sau 5 phút.", 16);
        TextView status = Ui.text(this, box, "", 15);
        send = Ui.button(this, box, "Gửi ảnh", () -> {
            send.setEnabled(false);
            status.setText("Đang đọc ảnh…");
            new Thread(() -> {
                byte[] image = Preview.read(getApplicationContext(), uri);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    send.setEnabled(true);
                    if (image == null) status.setText("Không đọc được ảnh được chia sẻ.");
                    else {
                        PhoneState.send(getApplicationContext(), new Packet("msg", UUID.randomUUID().toString(),
                                "Ảnh chia sẻ", "", "Đã chia sẻ từ điện thoại", System.currentTimeMillis(), image), () -> true);
                        status.setText("Đã yêu cầu gửi. Kiểm tra thông báo trên đồng hồ.");
                    }
                });
            }, "wear-share").start();
        });
        Ui.button(this, box, "Đóng", this::finish);
    }
}
