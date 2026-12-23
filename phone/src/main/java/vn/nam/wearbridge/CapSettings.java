package vn.nam.wearbridge;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntConsumer;

/** The part of the main screen that sets how the caller's name looks on the watch. */
final class CapSettings {
    /** The finer settings. At most one is open, so that the preview stays on the screen. */
    enum Panel {
        COLORS("Màu"), LETTERS("Kiểu chữ"), OPACITY("Độ mờ"), HEIGHT("Độ cao");

        final String label;
        Panel(String label) { this.label = label; }
    }

    /** Colours for the owner's own background: dark ones for white letters, then light ones for dark letters. */
    private static final Object[][] PALETTE = {
            {0x0b3d91, "Xanh dương đậm"}, {0x0369a1, "Xanh biển"}, {0x0f766e, "Xanh cổ vịt"}, {0x166534, "Xanh lá đậm"},
            {0x78350f, "Nâu"}, {0xb45309, "Cam đất"}, {0xb91c1c, "Đỏ"}, {0xbe185d, "Hồng đậm"}, {0x7a1fa0, "Tím"}, {0x4338ca, "Chàm"},
            {0x334155, "Xám đá"}, {0x000000, "Đen"}, {0xffffff, "Trắng"}, {0xfde68a, "Vàng nhạt"}, {0xfed7aa, "Cam nhạt"},
            {0xfbcfe8, "Hồng nhạt"}, {0xe9d5ff, "Tím nhạt"}, {0xbae6fd, "Xanh trời nhạt"}, {0xbbf7d0, "Xanh lá nhạt"}};
    /** Several quick choices go to the watch as one. A finger on a slider counts as choosing until it lifts. */
    static final long SETTLE = 500;
    /** A veil that changes the background visibly. */
    private static final long PATIENCE = 30_000;
    private static final float VISIBLE_VEIL = .08f;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable send = this::sendNow;
    private final Activity activity;
    private final LinearLayout card;
    private final WatchFace face;
    private final TextView height, caution, opacity, hint, arrival, status, oneColor, secondLabel;
    private final SeekBar heights, opacities;
    private final LinearLayout second;
    private final Map<CapTheme, TextView> themes = new EnumMap<>(CapTheme.class);
    private final Map<Panel, TextView> tabs = new EnumMap<>(Panel.class);
    private final Map<Panel, LinearLayout> panels = new EnumMap<>(Panel.class);
    private final Map<Object, View> parts = new HashMap<>();
    private final Map<Integer, View> firstColors = new HashMap<>(), secondColors = new HashMap<>();
    private Panel open;
    private CapStyle style;
    private CapArt.Blend blend;
    private CapKit kit;
    /** The last look that a watch said it has installed. */
    private String confirmed;
    private long chosen;
    private boolean unsent, sliding, lost;

    CapSettings(Activity activity, LinearLayout box) {
        this.activity = activity;
        style = CapStyle.load(PhoneState.config(activity)).withFiles("", "");
        blend = CapKit.blend(PhoneState.config(activity));
        kit = CapKit.of(activity, style, blend);
        chosen = SystemClock.elapsedRealtime();
        // An earlier attempt may have failed.
        unsent = CapStyle.saved(PhoneState.config(activity));

        PhoneUi.section(activity, box, "Băng tên người gọi").setPadding(0, Ui.px(activity, 12), 0, Ui.px(activity, 6));
        card = PhoneUi.card(activity, box);
        int side = Ui.px(activity, 16);
        card.setPadding(side, Ui.px(activity, 12), side, side);
        face = new WatchFace(activity);
        LinearLayout.LayoutParams middle = new LinearLayout.LayoutParams(face.side, face.side);
        middle.gravity = Gravity.CENTER_HORIZONTAL;
        middle.bottomMargin = Ui.px(activity, 8);
        card.addView(face, middle);

        LinearLayout row = PhoneUi.strip(activity, card);
        for (CapTheme theme : CapTheme.values()) themes.put(theme, swatch(row, theme));
        hint = PhoneUi.text(activity, card, "", 14, R.color.text_muted);
        hint.setPadding(0, Ui.px(activity, 6), 0, 0);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        LinearLayout bar = new LinearLayout(activity);
        bar.setPadding(0, Ui.px(activity, 8), 0, 0);
        card.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        for (Panel panel : Panel.values()) {
            TextView tab = PhoneUi.choice(activity, bar, panel.label, () -> open(open == panel ? null : panel));
            tab.setTextSize(14);
            tab.setMaxLines(1);
            tab.setPadding(Ui.px(activity, 4), 0, Ui.px(activity, 4), 0);
            LinearLayout.LayoutParams share = new LinearLayout.LayoutParams(-2, -2, 1);
            if (panel != Panel.HEIGHT) share.rightMargin = Ui.px(activity, 6);
            tab.setLayoutParams(share);
            tabs.put(panel, tab);
            LinearLayout inside = new LinearLayout(activity);
            inside.setOrientation(LinearLayout.VERTICAL);
            inside.setPadding(0, Ui.px(activity, 8), 0, 0);
            inside.setVisibility(View.GONE);
            card.addView(inside, new LinearLayout.LayoutParams(-1, -2));
            panels.put(panel, inside);
        }

        LinearLayout colors = panels.get(Panel.COLORS);
        label(colors, "Màu thứ nhất");
        palette(PhoneUi.strip(activity, colors), firstColors, this::chooseFrom);
        secondLabel = label(colors, "Màu thứ hai");
        second = PhoneUi.strip(activity, colors);
        palette(second, secondColors, this::chooseTo);
        label(colors, "Hướng chuyển màu");
        row = PhoneUi.strip(activity, colors);
        oneColor = PhoneUi.choice(activity, row, "Một màu", () -> chooseTo(blend.from()));
        for (CapArt.Direction way : CapArt.Direction.values()) {
            parts.put(way, PhoneUi.choice(activity, row, CapNames.of(way), () -> chooseWay(way)));
        }

        LinearLayout letters = panels.get(Panel.LETTERS);
        row = PhoneUi.strip(activity, letters);
        for (CapLetters.Font font : CapLetters.Font.values()) {
            TextView view = PhoneUi.choice(activity, row, CapNames.of(font), () -> choose(style.withLetters(style.letters().with(font))));
            view.setTypeface(CapKit.sample(activity, font));
            view.setTextSize(17);
            parts.put(font, view);
        }
        label(letters, "Độ đậm và cỡ chữ");
        row = PhoneUi.strip(activity, letters);
        for (CapLetters.Weight weight : CapLetters.Weight.values()) {
            parts.put(weight, PhoneUi.choice(activity, row, CapNames.of(weight), () -> choose(style.withLetters(style.letters().with(weight)))));
        }
        ((LinearLayout.LayoutParams) parts.get(CapLetters.Weight.BOLD).getLayoutParams()).rightMargin = Ui.px(activity, 24);
        for (CapLetters.Size size : CapLetters.Size.values()) {
            parts.put(size, PhoneUi.choice(activity, row, CapNames.of(size), () -> choose(style.withLetters(style.letters().with(size)))));
        }
        label(letters, "Màu chữ");
        row = PhoneUi.strip(activity, letters);
        for (CapLetters.Ink ink : CapLetters.Ink.values()) {
            Runnable click = () -> choose(style.withLetters(style.letters().with(ink)));
            parts.put(ink, ink == CapLetters.Ink.AUTO ? PhoneUi.choice(activity, row, CapNames.of(ink), click) : dot(row, ink.color, CapNames.of(ink), click));
        }

        LinearLayout thin = panels.get(Panel.OPACITY);
        opacity = PhoneUi.paragraph(activity, thin, "");
        opacities = slider(thin, "Độ đậm của nền", CapStyle.THINNEST, CapStyle.OPAQUE, CapStyle.THINNER, value -> choose(style.withOpacity(value)));
        PhoneUi.text(activity, thin, "Dưới 100%, số gọi đến hiện mờ sau nền. Chữ luôn đậm và nền được phủ thêm một lớp để tên vẫn dễ đọc.",
                14, R.color.text_muted);

        LinearLayout tall = panels.get(Panel.HEIGHT);
        height = PhoneUi.paragraph(activity, tall, "");
        heights = slider(tall, "Độ cao băng tên", CapStyle.LOWEST, CapStyle.HIGHEST, CapStyle.STEP, value -> choose(style.withCover(value)));
        caution = PhoneUi.text(activity, tall, "Trên " + CapStyle.STANDARD + "% chưa được thử với cuộc gọi thật. "
                + "Nếu băng tên che nút trên đồng hồ, hãy giảm độ cao.", 14, R.color.text_muted);

        PhoneUi.primary(activity, card, "Xem thử trên đồng hồ", this::tryOnWatch);
        arrival = PhoneUi.text(activity, card, "", 14, R.color.text_muted);
        arrival.setPadding(0, Ui.px(activity, 8), 0, 0);
        arrival.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        arrival.setVisibility(View.GONE);
        status = PhoneUi.text(activity, card, "", 15, R.color.text);
        status.setPadding(0, Ui.px(activity, 10), 0, 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setVisibility(View.GONE);
        PhoneUi.link(activity, card, "Về mặc định", () -> {
            open(null);
            choose(CapStyle.DEFAULT);
            show(themes.get(style.theme()));
        }).setCompoundDrawablesRelative(null, null, null, null);
        TextView note = PhoneUi.text(activity, card, "Tên và màn hình cuộc gọi trong hình chỉ để minh họa.", 13, R.color.text_muted);
        note.setPadding(0, Ui.px(activity, 4), 0, 0);
        render();
        show(themes.get(style.theme()));
        sendNow();
    }

    Panel open() {
        return open;
    }

    /** Opens one part of the finer settings, or closes all with null. */
    void open(Panel panel) {
        open = panel == Panel.COLORS && style.theme() != CapTheme.CUSTOM ? null : panel;
        panels.forEach((each, view) -> view.setVisibility(each == open ? View.VISIBLE : View.GONE));
        tabs.forEach((each, view) -> {
            view.setSelected(each == open);
            view.setStateDescription(each == open ? "đang mở" : "đang đóng");
        });
        if (open == null) return;
        // The preview shows what the settings below it do, so both come into view.
        card.post(() -> card.requestRectangleOnScreen(new Rect(0, 0, 1, panels.get(panel).getBottom())));
        show(parts.get(style.letters().font()));
    }

    private void choose(CapStyle next) {
        choose(next, blend);
    }

    private void choose(CapStyle next, CapArt.Blend colors) {
        CapKit made = CapKit.of(activity, next, colors);
        String corrected = "";
        if (!made.readable()) {
            corrected = "Chữ màu " + CapNames.of(next.letters().ink()) + " khó đọc trên nền này. Wear Bridge dùng màu chữ tự động.";
            next = next.withLetters(next.letters().with(CapLetters.Ink.AUTO));
            made = CapKit.of(activity, next, colors);
        }
        if (!next.equals(style) || !colors.equals(blend)) {
            style = next;
            blend = colors;
            kit = made;
            kit.save(activity, blend);
            chosen = SystemClock.elapsedRealtime();
            sendSoon();
            lost = false;
            PhoneUi.set(status, "");
            render();
            say(PhoneStatus.Watch.CHECKING, false);
        }
        if (!corrected.isEmpty()) PhoneUi.set(hint, corrected);
    }

    private void chooseFrom(int color) {
        // One colour stays one colour.
        choose(style, new CapArt.Blend(color, blend.from() == blend.to() ? color : blend.to(), blend.direction()));
    }

    private void chooseTo(int color) {
        choose(style, new CapArt.Blend(blend.from(), color, blend.direction()));
    }

    private void chooseWay(CapArt.Direction way) {
        int to = blend.to();
        if (to == blend.from()) to = to == CapArt.Blend.DEFAULT.to() ? CapArt.Blend.DEFAULT.from() : CapArt.Blend.DEFAULT.to();
        choose(style, new CapArt.Blend(blend.from(), to, way));
    }

    /** Called again and again while the screen is open, until the watch has confirmed the look. */
    void refresh(PhoneStatus.Watch watch) {
        if (!CapStyle.saved(PhoneState.config(activity)) || kit.style().text().equals(confirmed)) return;
        CapKit asked = kit;
        say(watch, false);
        CapSync.installed(activity, asked, yes -> {
            if (!yes || asked != kit) return;
            confirmed = asked.style().text();
            say(watch, true);
        });
    }

    private void say(PhoneStatus.Watch watch, boolean installed) {
        String text = installed ? "Đã cài trên đồng hồ."
                : lost ? "Chưa chuyển được lựa chọn cho đồng hồ. Mở lại màn này để thử lại." : watch == PhoneStatus.Watch.NONE ? "Sẽ cài khi đồng hồ kết nối lại."
                : SystemClock.elapsedRealtime() - chosen < PATIENCE ? "Đang gửi xuống đồng hồ…"
                : "Đồng hồ chưa báo đã cài. Kiểm tra kết nối và bản Wear Bridge trên đồng hồ (cần rc.32 trở lên).";
        if (!text.contentEquals(arrival.getText())) PhoneUi.set(arrival, text);
    }

    private void sendSoon() {
        handler.removeCallbacks(send);
        unsent = true;
        if (!sliding) handler.postDelayed(send, SETTLE);
    }

    void sendNow() {
        handler.removeCallbacks(send);
        if (!unsent) return;
        unsent = lost = false;
        CapSync.send(activity, kit, () -> {
            unsent = lost = true;
            PhoneUi.set(status, "");
            say(PhoneStatus.Watch.CHECKING, false);
        });
    }

    private void tryOnWatch() {
        // The default may never have been sent, and the watch only shows what it has installed.
        unsent = true;
        if (!CapStyle.saved(PhoneState.config(activity))) kit.save(activity, blend);
        sendNow();
        PhoneUi.set(status, "Đang chờ đồng hồ…");
        CapKit shown = kit;
        // An answer about an earlier choice says nothing about the present one.
        CapSync.tryOnWatch(activity, kit, text -> { if (shown == kit) PhoneUi.set(status, text); });
    }

    private void render() {
        face.show(kit);
        height.setText(Ui.bold("**Độ cao:** " + style.cover() + "%"
                + (style.cover() == CapStyle.STANDARD ? " (mặc định)" : "")));
        heights.setProgress((style.cover() - CapStyle.LOWEST) / CapStyle.STEP);
        heights.setStateDescription(style.cover() + "%");
        caution.setVisibility(style.cover() > CapStyle.STANDARD ? View.VISIBLE : View.GONE);
        opacity.setText(Ui.bold("**Nền đậm:** " + style.opacity() + "%" + (style.opacity() == CapStyle.OPAQUE ? " (không nhìn xuyên)" : "")));
        opacities.setProgress((style.opacity() - CapStyle.THINNEST) / CapStyle.THINNER);
        opacities.setStateDescription(style.opacity() + "%");
        PhoneUi.set(hint, switch (style.theme()) {
            case APP -> "Màu theo ứng dụng gọi đến. Ứng dụng chưa có màu riêng dùng nền " + CapNames.of(CapTheme.EMERALD) + ".";
            case PICTURE -> "Ảnh đi kèm cuộc gọi được làm mờ và tối đi. Cuộc gọi không có ảnh dùng nền " + CapNames.of(CapTheme.EMERALD) + ".";
            default -> face.veil() > VISIBLE_VEIL && style.opacity() == CapStyle.OPAQUE
                    ? "Nền được làm " + (face.lightLetters() ? "tối" : "sáng") + " thêm để tên dễ đọc." : "";
        });
        themes.forEach((theme, view) -> view.setSelected(theme == style.theme()));
        CapLetters letters = style.letters();
                boolean one = blend.from() == blend.to();
        parts.forEach((part, view) -> view.setSelected(part == letters.font() || part == letters.weight() || part == letters.size()
                || part == letters.ink() || !one && part == blend.direction()));
        oneColor.setSelected(one);
        firstColors.forEach((color, view) -> view.setSelected(color == blend.from()));
        secondColors.forEach((color, view) -> view.setSelected(color == blend.to()));
        secondLabel.setVisibility(one ? View.GONE : View.VISIBLE);
        ((View) second.getParent()).setVisibility(one ? View.GONE : View.VISIBLE);
        tabs.get(Panel.COLORS).setVisibility(style.theme() == CapTheme.CUSTOM ? View.VISIBLE : View.GONE);
        if (style.theme() != CapTheme.CUSTOM && open == Panel.COLORS) open(null);
    }

    /** Scrolls a row sideways to the given choice. */
    private void show(View choice) {
        choice.post(() -> {
            View scroller = (View) choice.getParent().getParent();
            scroller.scrollTo(choice.getLeft() - (scroller.getWidth() - choice.getWidth()) / 2, 0);
        });
    }

    private TextView label(LinearLayout box, String text) {
        TextView view = PhoneUi.text(activity, box, text, 14, R.color.text_muted);
        view.setPadding(0, Ui.px(activity, 8), 0, Ui.px(activity, 4));
        return view;
    }

    private SeekBar slider(LinearLayout box, String name, int least, int most, int step, IntConsumer chosen) {
        SeekBar slider = new SeekBar(activity);
        slider.setMax((most - least) / step);
        slider.setMinimumHeight(Ui.px(activity, 48));
        slider.setContentDescription(name);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean byOwner) {
                if (byOwner) chosen.accept(least + progress * step);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {
                sliding = true;
                handler.removeCallbacks(send);
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                sliding = false;
                sendSoon();
            }
        });
        box.addView(slider, new LinearLayout.LayoutParams(-1, -2));
        return slider;
    }

    private void palette(LinearLayout row, Map<Integer, View> views, IntConsumer chosen) {
        for (Object[] entry : PALETTE) {
            int color = (Integer) entry[0];
            views.put(color, dot(row, 0xff000000 | color, (String) entry[1], () -> chosen.accept(color)));
        }
    }

    /** A round sample of a colour. Its name is only spoken. */
    private View dot(LinearLayout row, int color, String name, Runnable click) {
        TextView view = PhoneUi.choice(activity, row, "", click);
        view.setContentDescription(name);
        int size = Ui.px(activity, 28), around = Ui.px(activity, 10);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(color);
        circle.setStroke(Ui.px(activity, 1), Color.GRAY);
        circle.setBounds(0, 0, size, size);
        view.setCompoundDrawables(circle, null, null, null);
        view.setPadding(around, 0, around, 0);
        return view;
    }

    private TextView swatch(LinearLayout row, CapTheme theme) {
        int width = Ui.px(activity, 60), tall = Ui.px(activity, 42), around = Ui.px(activity, 6);
        TextView view = PhoneUi.choice(activity, row, CapNames.of(theme), () -> {
            choose(style.withTheme(theme));
            if (theme == CapTheme.CUSTOM) open(Panel.COLORS);
        });
        BitmapDrawable sample = new BitmapDrawable(activity.getResources(), rounded(CapArt.draw(theme, width, tall,
                theme == CapTheme.CUSTOM ? new CapArt.Blend(0xf59e0b, 0x7c3aed, CapArt.Direction.SLOPE) : CapArt.Blend.DEFAULT),
                Ui.px(activity, 8)));
        sample.setBounds(0, 0, width, tall);
        view.setCompoundDrawables(null, sample, null, null);
        view.setCompoundDrawablePadding(Ui.px(activity, 2));
        view.setTextSize(12);
        view.setMinWidth(Ui.px(activity, 66));
        view.setPadding(around, around, around, Ui.px(activity, 4));
        ((LinearLayout.LayoutParams) view.getLayoutParams()).rightMargin = Ui.px(activity, 6);
        return view;
    }

    private static Bitmap rounded(Bitmap picture, int corner) {
        Bitmap result = Bitmap.createBitmap(picture.getWidth(), picture.getHeight(), Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(result).drawRoundRect(0, 0, picture.getWidth(), picture.getHeight(), corner, corner, paint);
        return result;
    }
}
