package vn.nam.wearbridge;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.TextView;

/** A round watch with an invented call screen and the caller's name on it, as large as the phone has room for. */
final class WatchFace extends FrameLayout {
    /** Width of the screen in dp, close to Watch8. */
    static final int SIZE = 227;
    private static final int SMALLEST = 150;
    /** Sides in pixels. */
    final int side;
    private final Context watch;
    private CallerCap cap;

    WatchFace(Context context) {
        super(context);
        // The watch has its own font scale.
        Configuration plain = new Configuration(context.getResources().getConfiguration());
        plain.fontScale = 1;
        // A smaller watch is the same picture with fewer pixels to a dp, so nothing in it moves.
        int size = Math.max(SMALLEST, Math.min(SIZE, plain.screenHeightDp / 4));
        plain.densityDpi = Math.round(plain.densityDpi * size / (float) SIZE);
        watch = context.createConfigurationContext(plain);
        side = Ui.px(watch, SIZE);
        setBackgroundColor(Color.BLACK);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        setClipToOutline(true);
        // Shows through a thinner background, as the number of a real call does.
        text("0123 456 789", 20, .27f);
        text("Cuộc gọi đến", 14, .50f);
        button("✕", 0xffb3382c, Gravity.START);
        button("✓", 0xff1e7a45, Gravity.END);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(Ui.px(context, 1), 0xff7d938b);
        setForeground(ring);
    }

    void show(CapKit kit) {
        CapStyle style = kit.style();
        if (cap != null) removeView(cap);
        cap = new CallerCap(watch, new Rect(0, 0, side, side), true, style, kit.parts());
        cap.set(CapDemo.NAME, CapDemo.APP, CapDemo.picture());
        addView(cap, new LayoutParams(-1, cap.height, Gravity.TOP));
        setContentDescription("Xem trước băng tên: " + CapDemo.NAME + ", nền " + CapNames.of(style.theme()) + ", chữ " + CapNames.of(style.letters().font())
                + ", cao " + style.cover() + "%, nền đậm " + style.opacity() + "%");
    }

    /** How much the last background had to change for the letters. */
    float veil() {
        return cap.ground().veil();
    }

    boolean lightLetters() {
        return CapGround.isLight(cap.ground().name());
    }

    private void text(String label, int size, float top) {
        LayoutParams params = new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        params.topMargin = Math.round(side * top);
        addView(label(label, size), params);
    }

    private void button(String label, int color, int edge) {
        TextView view = label(label, 22);
        view.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(color);
        view.setBackground(circle);
        int size = Math.round(side * .25f);
        LayoutParams params = new LayoutParams(size, size, Gravity.TOP | edge);
        params.topMargin = Math.round(side * .63f);
        params.leftMargin = params.rightMargin = Math.round(side * .18f);
        addView(view, params);
    }

    private TextView label(String text, int size) {
        TextView view = new TextView(watch);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(Color.WHITE);
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }
}
