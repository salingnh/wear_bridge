package vn.nam.wearbridge;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class InboxActivity extends Activity {
    private record Row(String id, long expires, String sender, String identity, String conversation, boolean direct,
            String text, String sent, Intent photo, Notification.Action reply) {
        boolean sameSender(Row other) {
            return other != null && !identity.isEmpty() && identity.equals(other.identity)
                    && sender.equals(other.sender) && direct == other.direct && conversation.equals(other.conversation);
        }
    }

    private record Thumbnail(Button button, byte[] jpeg) {}

    private Thread thumbnailWorker;
    private String app;
    private String selected;
    private boolean chooser;
    private final Map<String, List<Row>> threads = new LinkedHashMap<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        app = getIntent().getData() == null ? "" : getIntent().getData().getSchemeSpecificPart();
        long now = System.currentTimeMillis();
        List<Bundle> history = MessageInbox.cardHistory(getIntent(), now);
        for (var entry : MessageInbox.messages(app, now)) {
            Packet packet = entry.packet();
            Intent photo = packet.jpeg == null ? null : new Intent(this, MessageActivity.class);
            if (photo != null) MessageActivity.putDetails(photo, packet);
            threads.computeIfAbsent(entry.thread(), key -> new ArrayList<>())
                    .add(new Row(packet.id, packet.expires(), packet.sender, packet.senderIdentity, packet.conversation, packet.direct,
                            packet.text, entry.sent(), photo, entry.reply()));
        }
        for (Bundle item : history) {
            String thread = item.getString("thread", "");
            List<Row> rows = threads.computeIfAbsent(thread, key -> new ArrayList<>());
            long expires = item.getLong("expires");
            String id = item.getString("id", "");
            if (rows.stream().anyMatch(row -> id.isEmpty() ? row.expires == expires : id.equals(row.id))) continue;
            Intent photo = MessageInbox.isSnapshotPreview(getIntent(), item)
                    ? new Intent(getIntent()).setClass(this, MessageActivity.class) : null;
            rows.add(new Row(id, expires, item.getString("sender", ""), item.getString("identity", ""),
                            item.getString("conversation", ""), item.getBoolean("direct"),
                            item.getString("text", ""), item.getString("sent", ""), photo, null));
        }
        threads.values().forEach(rows -> rows.sort(Comparator.comparingLong(Row::expires).reversed()));
        if (threads.isEmpty() && getIntent().hasExtra(MessageActivity.EXPIRES)) {
            startActivity(new Intent(getIntent()).setClass(this, MessageActivity.class));
            finish();
            return;
        }
        chooser = threads.size() > 1;
        selected = state == null ? null : state.getString("thread");
        if (selected == null && threads.size() == 1) selected = threads.keySet().iterator().next();
        render();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("thread", selected);
    }

    @Override public void onBackPressed() {
        if (chooser && selected != null) {
            selected = null;
            render();
            return;
        }
        super.onBackPressed();
    }

    private void render() {
        stopThumbnails();
        LinearLayout box = WatchUi.screen(this);
        List<Row> rows = threads.get(selected);
        if (rows == null) {
            WatchUi.heading(this, box, app.isEmpty() ? "Tin nhắn" : app);
            if (threads.isEmpty()) WatchUi.expired(this, box);
            for (var thread : threads.entrySet()) {
                Row latest = thread.getValue().get(0);
                String label = !latest.direct && latest.conversation.isEmpty() && !latest.sender.isEmpty()
                        ? latest.sender + " · " + destination(latest) : destination(latest);
                WatchUi.row(this, box, label, Packet.crop(summary(latest), 70), () -> {
                    selected = thread.getKey();
                    render();
                });
            }
            return;
        }
        Row latest = rows.get(0);
        WatchUi.heading(this, box, destination(latest));
        if (!app.isEmpty()) WatchUi.caption(this, box, app);
        boolean headerNamesSender = latest.direct && rows.stream().allMatch(latest::sameSender);
        List<Thumbnail> thumbnails = new ArrayList<>();
        Row previous = null;
        for (int i = rows.size() - 1; i >= 0; i--) {
            Row row = rows.get(i);
            if (!headerNamesSender && !row.sameSender(previous)) {
                WatchUi.note(this, box, row.sender.isEmpty() ? "Không rõ người gửi" : row.sender);
            }
            if (!row.text.isEmpty()) WatchUi.bubble(this, box, row.text);
            if (row.photo != null) {
                Button open = WatchUi.row(this, box, "Mở ảnh", "", () -> startActivity(row.photo));
                thumbnails.add(new Thumbnail(open, row.photo.getByteArrayExtra(MessageActivity.PREVIEW)));
            }
            previous = row;
            if (!row.sent.isEmpty()) {
                WatchUi.note(this, box, "Bạn");
                WatchUi.bubble(this, box, row.sent);
                previous = null;
            }
        }
        loadThumbnails(thumbnails);
        if (latest.reply != null) {
            String thread = selected;
            WatchUi.action(this, box, "Trả lời", WatchUi.MINT, () -> promptReply(thread, latest));
        }
        if (chooser) WatchUi.row(this, box, "Các cuộc trò chuyện", "", () -> {
            selected = null;
            render();
        });
    }

    private void loadThumbnails(List<Thumbnail> thumbnails) {
        if (thumbnails.isEmpty()) return;
        thumbnailWorker = new Thread(() -> {
            Thread worker = Thread.currentThread();
            for (Thumbnail item : thumbnails) {
                if (Thread.currentThread().isInterrupted()) return;
                Bitmap bitmap = WatchReceiver.decodePreview(item.jpeg, 4);
                if (bitmap == null) continue;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || thumbnailWorker != worker) {
                        bitmap.recycle();
                        return;
                    }
                    BitmapDrawable drawable = new BitmapDrawable(getResources(), bitmap);
                    int size = Ui.px(this, 40);
                    float scale = (float) size / Math.max(bitmap.getWidth(), bitmap.getHeight());
                    drawable.setBounds(0, 0, Math.round(bitmap.getWidth() * scale),
                            Math.round(bitmap.getHeight() * scale));
                    item.button.setCompoundDrawablePadding(Ui.px(this, 8));
                    item.button.setCompoundDrawablesRelative(drawable, null, null, null);
                });
            }
        }, "wear-thread-thumbnails");
        thumbnailWorker.start();
    }

    private void stopThumbnails() {
        if (thumbnailWorker != null) thumbnailWorker.interrupt();
        thumbnailWorker = null;
    }

    @Override protected void onDestroy() {
        stopThumbnails();
        super.onDestroy();
    }

    private static String destination(Row row) {
        if (!row.conversation.isEmpty()) return row.conversation;
        if (row.direct && !row.sender.isEmpty()) return row.sender;
        return "Cuộc trò chuyện";
    }

    private static String summary(Row row) {
        return row.text.isEmpty() && row.photo != null ? "Ảnh xem trước" : row.text;
    }

    private boolean canReply(String thread, Notification.Action reply) {
        return MessageInbox.messages(app, System.currentTimeMillis()).stream()
                .filter(entry -> entry.thread().equals(thread)).findFirst()
                .map(MessageInbox.Entry::reply)
                .map(current -> current.actionIntent.equals(reply.actionIntent)).orElse(false);
    }

    private void promptReply(String thread, Row latest) {
        Notification.Action reply = latest.reply;
        EditText input = new EditText(this);
        input.setHint("Tin nhắn");
        input.setSingleLine(true);
        // Keeps the field clear of the round edge.
        FrameLayout field = new FrameLayout(this);
        field.setPadding(Ui.px(this, 26), 0, Ui.px(this, 26), 0);
        field.addView(input);
        new AlertDialog.Builder(this).setTitle("Trả lời").setMessage(destination(latest)).setView(field)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Gửi", (dialog, button) -> {
                    String text = input.getText().toString().trim();
                    if (text.isEmpty()) return;
                    if (!canReply(thread, reply)) {
                        replyExpired();
                        return;
                    }
                    RemoteInput[] inputs = reply.getRemoteInputs();
                    Bundle result = new Bundle();
                    result.putCharSequence(inputs[0].getResultKey(), text);
                    Intent fill = new Intent();
                    RemoteInput.addResultsToIntent(inputs, fill, result);
                    try {
                        reply.actionIntent.send(this, 0, fill);
                    } catch (PendingIntent.CanceledException ignored) {
                        replyExpired();
                    }
                }).show();
    }

    private void replyExpired() {
        Toast.makeText(this, "Nút trả lời đã hết hiệu lực. Mở tin mới để trả lời.", Toast.LENGTH_SHORT).show();
    }
}
