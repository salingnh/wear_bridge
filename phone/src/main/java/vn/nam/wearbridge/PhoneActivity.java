package vn.nam.wearbridge;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class PhoneActivity extends Activity {
    private static final long REFRESH = 1_000, WATCH_CHECK = 10_000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick;
    private TextView headline, detail, reading, forwarding, watchLine;
    private Button fix;
    private PhoneStatus shown;
    private PhoneStatus.Watch watch = PhoneStatus.Watch.CHECKING;
    private long nextWatchCheck;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = PhoneUi.screen(this, "Wear Bridge");
        ((LinearLayout.LayoutParams) box.getChildAt(0).getLayoutParams()).bottomMargin = Ui.px(this, 16);
        LinearLayout card = PhoneUi.card(this, box);
        PhoneUi.padded(this, card);
        headline = PhoneUi.text(this, card, "", 20, R.color.text);
        headline.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        headline.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        detail = PhoneUi.text(this, card, "", 15, R.color.text);
        detail.setPadding(0, Ui.px(this, 4), 0, 0);
        reading = PhoneUi.text(this, card, "", 14, R.color.text_muted);
        reading.setPadding(0, Ui.px(this, 12), 0, 0);
        forwarding = PhoneUi.text(this, card, "", 14, R.color.text_muted);
        watchLine = PhoneUi.text(this, card, "", 14, R.color.text_muted);
        fix = PhoneUi.primary(this, card, "", this::applyFix);

        PhoneUi.section(this, box, "Ứng dụng chuyển sang đồng hồ");
        LinearLayout sources = PhoneUi.card(this, box);
        for (PhoneState.Source source : PhoneState.Source.values()) {
            if (source == PhoneState.Source.FIXTURE) continue;
            PhoneUi.toggle(this, sources, name(source), PhoneState.enabled(this, source), (button, checked) -> {
                PhoneState.setEnabled(this, source, checked);
                refresh();
            });
        }
        TextView hint = PhoneUi.text(this, box, "Nếu ảnh không hiện trên đồng hồ, mở ảnh trên điện thoại rồi chọn Chia sẻ → Wear Bridge.",
                14, R.color.text_muted);
        hint.setPadding(0, Ui.px(this, 16), 0, 0);
        PhoneUi.link(this, box, "Tên người gọi trên đồng hồ", () -> startActivity(new Intent(this, CallerGuideActivity.class)));
        PhoneUi.link(this, box, "Quyền riêng tư", () -> startActivity(new Intent(this, PrivacyActivity.class)));
        PhoneUi.link(this, box, "Kiểm tra và chẩn đoán", () -> startActivity(new Intent(this, TestActivity.class)));
    }

    /** The label itself also names the source on the watch, so it stays as it is. */
    private static String name(PhoneState.Source source) {
        return switch (source) {
            case PHONE -> "Cuộc gọi điện thoại";
            case SMS -> "Tin nhắn SMS";
            default -> source.label;
        };
    }

    @Override protected void onResume() {
        super.onResume();
        watch = PhoneStatus.Watch.CHECKING;
        nextWatchCheck = 0;
        tick();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(tick);
        super.onPause();
    }

    /** Keeps the screen true while it is open: the listener can connect and the watch can leave at any time. */
    private void tick() {
        handler.removeCallbacks(tick);
        long now = System.currentTimeMillis();
        if (now >= nextWatchCheck) {
            nextWatchCheck = now + WATCH_CHECK;
            PhoneState.checkWatch(this, found -> {
                watch = found;
                if (!isDestroyed()) refresh();
            });
        }
        refresh();
        handler.postDelayed(tick, REFRESH);
    }

    private void refresh() {
        boolean access = PhoneState.canRead(this);
        boolean anySource = false;
        for (PhoneState.Source source : PhoneState.Source.values()) anySource |= PhoneState.enabled(this, source);
        PhoneStatus status = PhoneStatus.of(access, BridgeListener.isListening(), PhoneState.probeOnly(this), anySource, watch);
        update(reading, "Quyền đọc thông báo: " + (access ? "đã cấp" : "chưa cấp"));
        update(forwarding, "Chuyển thông báo: " + (PhoneState.probeOnly(this) ? "đang tạm dừng" : "đang bật"));
        update(watchLine, "Đồng hồ: " + watch.label);
        if (status.equals(shown)) return;
        shown = status;
        headline.setText(status.headline());
        headline.setTextColor(getColor(status.working() ? R.color.accent
                : status.fix() == PhoneStatus.Fix.NONE ? R.color.text : R.color.warning));
        PhoneUi.set(detail, status.detail());
        PhoneUi.set(fix, status.fix().label);
    }

    private static void update(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
    }

    private void applyFix() {
        switch (shown.fix()) {
            case ALLOW_READING, OPEN_ACCESS -> PhoneState.askForAccess(this);
            case RESUME -> PhoneState.setProbeOnly(this, false);
            case CHECK_WATCH -> {
                watch = PhoneStatus.Watch.CHECKING;
                nextWatchCheck = 0;
                tick();
            }
            case NONE -> { }
        }
        refresh();
    }
}
