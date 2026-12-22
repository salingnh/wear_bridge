package vn.nam.wearbridge;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;

public final class InboxActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String app = getIntent().getData() == null ? "" : getIntent().getData().getSchemeSpecificPart();
        List<MessageInbox.Entry> recent = MessageInbox.messages(app, System.currentTimeMillis());
        if (recent.isEmpty() && showCardHistory(app)) return;
        if (recent.isEmpty()) {
            startActivity(new Intent(getIntent()).setClass(this, MessageActivity.class));
            finish();
            return;
        }

        LinearLayout box = Ui.column(this, 22);
        Ui.text(this, box, app.isEmpty() ? "Tin nhắn" : app, 19);
        var threads = new LinkedHashMap<String, List<MessageInbox.Entry>>();
        for (var entry : recent) threads.computeIfAbsent(entry.thread(), key -> new ArrayList<>()).add(entry);
        for (var thread : threads.values()) {
            Packet newest = thread.get(0).packet();
            Ui.text(this, box, newest.sender.isEmpty() ? "Cuộc trò chuyện" : newest.sender, 16);
            for (int i = thread.size() - 1; i >= 0; i--) {
                Packet packet = thread.get(i).packet();
                if (!packet.text.isEmpty()) Ui.text(this, box, packet.text, 14);
                if (packet.jpeg != null) Ui.button(this, box, "Mở ảnh", () -> showMessage(packet));
            }
            Notification.Action reply = thread.get(0).reply();
            if (reply != null) Ui.button(this, box, "Trả lời", () -> promptReply(reply));
        }
    }

    private boolean showCardHistory(String app) {
        List<Bundle> history = MessageInbox.cardHistory(getIntent(), System.currentTimeMillis());
        if (history.isEmpty()) return false;
        LinearLayout box = Ui.column(this, 22);
        Ui.text(this, box, app.isEmpty() ? "Tin nhắn" : app, 19);
        var threads = new LinkedHashMap<String, List<Bundle>>();
        for (Bundle item : history) {
            threads.computeIfAbsent(item.getString("thread"), key -> new ArrayList<>()).add(item);
        }
        for (var thread : threads.values()) {
            String sender = thread.get(0).getString("sender", "");
            Ui.text(this, box, sender.isEmpty() ? "Cuộc trò chuyện" : sender, 16);
            for (int i = thread.size() - 1; i >= 0; i--) {
                String text = thread.get(i).getString("text", "");
                if (!text.isEmpty()) Ui.text(this, box, text, 14);
            }
        }
        if (getIntent().getByteArrayExtra("preview") != null) {
            Ui.button(this, box, "Mở ảnh mới nhất", () ->
                    startActivity(new Intent(getIntent()).setClass(this, MessageActivity.class)));
        }
        return true;
    }

    private void promptReply(Notification.Action reply) {
        EditText input = new EditText(this);
        input.setHint("Tin nhắn");
        new AlertDialog.Builder(this).setTitle("Trả lời").setView(input)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Gửi", (dialog, button) -> {
                    String text = input.getText().toString().trim();
                    if (text.isEmpty()) return;
                    RemoteInput[] inputs = reply.getRemoteInputs();
                    Bundle result = new Bundle();
                    result.putCharSequence(inputs[0].getResultKey(), text);
                    Intent fill = new Intent();
                    RemoteInput.addResultsToIntent(inputs, fill, result);
                    try {
                        reply.actionIntent.send(this, 0, fill);
                    } catch (PendingIntent.CanceledException ignored) {
                        Toast.makeText(this, "Nút trả lời đã hết hiệu lực", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    private void showMessage(Packet packet) {
        Intent detail = new Intent(this, MessageActivity.class);
        MessageActivity.putDetails(detail, packet);
        startActivity(detail);
    }
}
