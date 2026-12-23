package vn.nam.wearbridge;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.LinearLayout;

public final class MessageActivity extends Activity {
    static final String EXPIRES = "expires", PREVIEW = "preview";
    private static final String SOURCE = "source", SENDER = "sender", TEXT = "text";
    private Thread previewWorker;

    static void putDetails(Intent intent, Packet packet) {
        intent.putExtra(EXPIRES, packet.expires()).putExtra(SOURCE, packet.app).putExtra(SENDER, packet.sender)
                .putExtra(TEXT, packet.text).putExtra(PREVIEW, packet.jpeg);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = WatchUi.screen(this);
        Intent intent = getIntent();
        long now = System.currentTimeMillis();
        long expires = intent.getLongExtra(EXPIRES, 0);
        if (expires <= now) {
            WatchUi.expired(this, box);
            return;
        }
        String sender = intent.getStringExtra(SENDER);
        String text = intent.getStringExtra(TEXT);
        WatchUi.heading(this, box, sender == null || sender.isEmpty() ? "Tin nhắn" : sender);
        String source = intent.getStringExtra(SOURCE);
        if (source != null && !source.isEmpty()) WatchUi.caption(this, box, source);
        if (text != null && !text.isEmpty()) WatchUi.bubble(this, box, text);

        byte[] jpeg = intent.getByteArrayExtra(PREVIEW);
        if (jpeg != null) loadPreview(box, jpeg, expires);
    }

    private void loadPreview(LinearLayout box, byte[] jpeg, long expires) {
        previewWorker = new Thread(() -> {
            Bitmap bitmap = WatchReceiver.decodePreview(jpeg);
            if (bitmap == null) {
                runOnUiThread(() -> {
                    if (!isDestroyed()) WatchUi.caption(this, box, "Không đọc được ảnh. Mở ảnh trên điện thoại.");
                });
                return;
            }
            if (Thread.currentThread().isInterrupted()) {
                bitmap.recycle();
                return;
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || System.currentTimeMillis() >= expires) {
                    bitmap.recycle();
                    return;
                }
                ImageView image = new ImageView(this);
                image.setContentDescription("Ảnh trong tin nhắn");
                image.setAdjustViewBounds(true);
                image.setImageBitmap(bitmap);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                params.topMargin = Ui.px(this, 6);
                box.addView(image, params);
            });
        }, "wear-message-preview");
        previewWorker.start();
    }

    @Override protected void onDestroy() {
        if (previewWorker != null) previewWorker.interrupt();
        super.onDestroy();
    }
}
