package vn.nam.wearbridge;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public final class PhoneActivity extends Activity {
    private static final long REFRESH = 1_000, WATCH_CHECK = 10_000;
    /** The listener connects a moment after the app starts. That is no problem to report yet. */
    private static final long PATIENCE = 5_000;
    private static final String UNDO = "undo", PANEL = "panel";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick;
    private final Map<PhoneState.Source, Switch> switches = new EnumMap<>(PhoneState.Source.class);
    CapSettings look;
    private LinearLayout strip, undoRow;
    private TextView headline, state, count, undone, apps;
    private Button fix;
    private PhoneStatus status;
    private PhoneStatus.Watch watch = PhoneStatus.Watch.CHECKING;
    private long nextWatchCheck, waitingSince;
    /** What was on before all were switched at once. */
    private ArrayList<String> before;
    private boolean atOnce;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = PhoneUi.screen(this, "Wear Bridge");
        box.setPadding(box.getPaddingLeft(), Ui.px(this, 8), box.getPaddingRight(), box.getPaddingBottom());
        ((TextView) box.getChildAt(0)).setTextSize(22);

        strip = row(PhoneUi.card(this, box));
        strip.setPadding(Ui.px(this, 16), Ui.px(this, 4), Ui.px(this, 4), Ui.px(this, 4));
        headline = PhoneUi.text(this, strip, "", 16, R.color.warning);
        headline.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        headline.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        headline.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        fix = PhoneUi.small(this, strip, "", true, this::applyFix);
        ((LinearLayout.LayoutParams) ((View) strip.getParent()).getLayoutParams()).topMargin = Ui.px(this, 8);

        look = new CapSettings(this, box);

        state = PhoneUi.text(this, box, "", 14, R.color.text_muted);
        state.setPadding(0, Ui.px(this, 16), 0, 0);

        apps = PhoneUi.section(this, box, "Ứng dụng chuyển sang đồng hồ");
        LinearLayout sources = PhoneUi.card(this, box);
        count = PhoneUi.text(this, sources, "", 15, R.color.text_muted);
        count.setPadding(Ui.px(this, 16), Ui.px(this, 14), Ui.px(this, 16), Ui.px(this, 4));
        LinearLayout all = row(sources);
        all.setPadding(Ui.px(this, 8), 0, Ui.px(this, 8), 0);
        for (boolean on : new boolean[]{true, false}) {
            Button button = PhoneUi.small(this, all, on ? "Bật tất cả" : "Tắt tất cả", false, () -> switchAll(on));
            button.setTextColor(getColor(R.color.accent));
            button.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        }
        undoRow = row(sources);
        undoRow.setPadding(Ui.px(this, 16), 0, Ui.px(this, 8), 0);
        undone = PhoneUi.text(this, undoRow, "", 15, R.color.text);
        undone.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        undone.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        PhoneUi.small(this, undoRow, "Hoàn tác", false, this::undo).setTextColor(getColor(R.color.accent));
        for (PhoneState.Source source : PhoneState.choices()) {
            switches.put(source, PhoneUi.toggle(this, sources, name(source), PhoneState.enabled(this, source), (button, checked) -> {
                if (atOnce) return;
                PhoneState.setEnabled(this, source, checked);
                // Going back now would also take away this later choice.
                offerUndo(null);
                refresh();
            }));
        }
        offerUndo(saved == null ? null : saved.getStringArrayList(UNDO));
        if (saved != null && saved.getString(PANEL) != null) look.open(CapSettings.Panel.valueOf(saved.getString(PANEL)));

        TextView hint = PhoneUi.text(this, box, "Nếu ảnh không hiện trên đồng hồ, mở ảnh trên điện thoại rồi chọn Chia sẻ → Wear Bridge.",
                14, R.color.text_muted);
        hint.setPadding(0, Ui.px(this, 16), 0, 0);
        PhoneUi.link(this, box, "Cách bật tên trên màn gọi", () -> startActivity(new Intent(this, CallerGuideActivity.class)));
        PhoneUi.link(this, box, "Quyền riêng tư", () -> startActivity(new Intent(this, PrivacyActivity.class)));
        PhoneUi.link(this, box, "Kiểm tra và chẩn đoán", () -> startActivity(new Intent(this, TestActivity.class)));
    }

    private LinearLayout row(LinearLayout box) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putStringArrayList(UNDO, before);
        if (look.open() != null) state.putString(PANEL, look.open().name());
    }

    @Override protected void onStop() {
        look.sendNow();
        super.onStop();
    }

    private void switchAll(boolean on) {
        Set<PhoneState.Source> now = PhoneState.enabled(this), next = on ? EnumSet.copyOf(PhoneState.choices()) : EnumSet.noneOf(PhoneState.Source.class);
        // A second tap keeps the way back to the choice before the first.
        if (now.equals(next)) return;
        ArrayList<String> names = new ArrayList<>();
        for (PhoneState.Source source : now) names.add(source.name());
        store(next);
        offerUndo(names);
    }

    private void undo() {
        Set<PhoneState.Source> earlier = EnumSet.noneOf(PhoneState.Source.class);
        for (String name : before) earlier.add(PhoneState.Source.valueOf(name));
        store(earlier);
        offerUndo(null);
    }

    private void store(Set<PhoneState.Source> on) {
        PhoneState.setEnabled(this, on);
        atOnce = true;
        switches.forEach((source, view) -> view.setChecked(on.contains(source)));
        atOnce = false;
        refresh();
    }

    private void offerUndo(ArrayList<String> earlier) {
        before = earlier;
        undoRow.setVisibility(earlier == null ? View.GONE : View.VISIBLE);
        if (earlier != null) undone.setText(PhoneState.enabled(this).isEmpty() ? "Đã tắt tất cả." : "Đã bật tất cả.");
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
        nextWatchCheck = 0;
        waitingSince = System.currentTimeMillis();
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
        look.refresh(watch);
        handler.postDelayed(tick, REFRESH);
    }

    private void refresh() {
        Set<PhoneState.Source> on = PhoneState.enabled(this);
        update(count, on.size() + "/" + PhoneState.choices().size() + " đang bật");
        boolean listening = BridgeListener.isListening();
        status = PhoneStatus.of(PhoneState.canRead(this), listening, PhoneState.probeOnly(this), !on.isEmpty(), watch);
        boolean early = status.fix() == PhoneStatus.Fix.OPEN_ACCESS && System.currentTimeMillis() - waitingSince < PATIENCE;
        ((View) strip.getParent()).setVisibility(status.fix() == PhoneStatus.Fix.NONE || early ? View.GONE : View.VISIBLE);
        update(headline, status.headline());
        update(fix, status.fix().label);
        update(state, early ? status.headline() : status.detail());
    }

    private static void update(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
    }

    private void applyFix() {
        switch (status.fix()) {
            case ALLOW_READING, OPEN_ACCESS -> PhoneState.askForAccess(this);
            case RESUME -> PhoneState.setProbeOnly(this, false);
            case CHOOSE_APPS -> {
                ScrollView page = (ScrollView) apps.getParent().getParent();
                page.smoothScrollTo(0, apps.getTop());
            }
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
