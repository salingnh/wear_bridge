package vn.nam.wearbridge;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.LinearLayout;
import org.json.JSONException;

public final class MessageActivity extends Activity {
    private static final String EXPIRES = "expires", SOURCE = "source", SENDER = "sender";
    private static final String TEXT = "text", PREVIEW = "preview";
    private Thread previewWorker;

    static void putDetails(Intent intent, Packet packet) {
        intent.putExtra(EXPIRES, packet.expires()).putExtra(SOURCE, packet.app).putExtra(SENDER, packet.sender)
                .putExtra(TEXT, packet.text).putExtra(PREVIEW, packet.jpeg);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = Ui.column(this, 25);
        Intent intent = getIntent();
        MessageGroups.removeIfEmpty(this, intent.getStringExtra(MessageGroups.GROUP));
        long now = System.currentTimeMillis();
        // Already-posted notifications from earlier versions can still contain the encoded packet.
        if (!intent.hasExtra(EXPIRES)) {
            try {
                Packet packet = Packet.decode(intent.getByteArrayExtra("packet"), now);
                if (packet != null && "msg".equals(packet.kind)) putDetails(intent, packet);
            } catch (JSONException ignored) {
                // The normal expired-preview message covers malformed older packets.
            }
        }
        long expires = intent.getLongExtra(EXPIRES, 0);
        if (expires <= now) {
            Ui.text(this, box, "Tin nhắn đã hết hạn.", 16);
            return;
        }
        Ui.text(this, box, intent.getStringExtra(SOURCE), 13);
        String sender = intent.getStringExtra(SENDER);
        String text = intent.getStringExtra(TEXT);
        if (sender != null && !sender.isEmpty()) Ui.text(this, box, sender, 19);
        if (text != null && !text.isEmpty()) Ui.text(this, box, text, 16);

        byte[] jpeg = intent.getByteArrayExtra(PREVIEW);
        if (jpeg != null) loadPreview(box, jpeg, expires);
    }

    private void loadPreview(LinearLayout box, byte[] jpeg, long expires) {
        previewWorker = new Thread(() -> {
            Bitmap bitmap = WatchReceiver.decodePreview(jpeg);
            if (bitmap == null) return;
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
                box.addView(image, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
            });
        }, "wear-message-preview");
        previewWorker.start();
    }

    @Override protected void onDestroy() {
        if (previewWorker != null) previewWorker.interrupt();
        super.onDestroy();
    }
}
