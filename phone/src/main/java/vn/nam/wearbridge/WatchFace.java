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

/** A round watch with an invented call screen and the caller's name on it, as large as on a real watch. */
final class WatchFace extends FrameLayout {
    /** Width of the screen in dp, close to Watch8. */
    static final int SIZE = 227;
    private final Context watch;
    private CallerCap cap;

    WatchFace(Context context) {
        super(context);
        // The watch has its own font scale.
        Configuration plain = new Configuration(context.getResources().getConfiguration());
        plain.fontScale = 1;
        watch = context.createConfigurationContext(plain);
        setBackgroundColor(Color.BLACK);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        setClipToOutline(true);
        text("Cuộc gọi đến", .50f);
        button("✕", 0xffb3382c, Gravity.START);
        button("✓", 0xff1e7a45, Gravity.END);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(Ui.px(context, 1), 0xff7d938b);
        setForeground(ring);
    }

    void show(CapStyle style) {
        if (cap != null) removeView(cap);
        int size = Ui.px(watch, SIZE);
        cap = new CallerCap(watch, new Rect(0, 0, size, size), true, style);
        cap.set(CapDemo.NAME, CapDemo.APP, CapDemo.picture());
        addView(cap, new LayoutParams(-1, cap.height, Gravity.TOP));
        setContentDescription("Xem trước băng tên: " + CapDemo.NAME + ", nền " + style.theme().label + ", cao " + style.cover() + "%");
    }

    private void text(String label, float top) {
        LayoutParams params = new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        params.topMargin = Math.round(Ui.px(watch, SIZE) * top);
        addView(label(label, 14), params);
    }

    private void button(String label, int color, int side) {
        TextView view = label(label, 22);
        view.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(color);
        view.setBackground(circle);
        int screen = Ui.px(watch, SIZE), size = Math.round(screen * .25f);
        LayoutParams params = new LayoutParams(size, size, Gravity.TOP | side);
        params.topMargin = Math.round(screen * .63f);
        params.leftMargin = params.rightMargin = Math.round(screen * .18f);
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
