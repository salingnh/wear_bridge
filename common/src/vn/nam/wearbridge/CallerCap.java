package vn.nam.wearbridge;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.Normalizer;

/**
 * The caller's name on the top of the screen, from rim to rim. A round screen cuts it to its own shape.
 * The phone uses the same view for its preview.
 */
final class CallerCap extends LinearLayout {
    private static final int APP_SIZE = 13, SMALLEST_APP = 10, SMALLEST_NAME = 16;
    final int height;
    private final Rect screen;
    private final boolean round;
    private final CapStyle style;
    private final Bitmap image;
    private final TextView app, name;
    private CapGround ground;

    CallerCap(Context context, Rect screen, boolean round, CapStyle style, CapParts parts) {
        super(context);
        this.screen = screen;
        this.round = round;
        this.style = style;
        image = parts.image();
        CapLetters letters = style.letters();
        height = Math.round(screen.height() * style.cover() / 100f);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        int top = Math.round(screen.height() * .055f), bottom = Math.round(screen.height() * .025f);
        setPadding(0, top, 0, bottom);
        // The app stands above the name because the circle leaves more width further down.
        app = line(context, APP_SIZE, SMALLEST_APP, parts.line() == null ? Typeface.DEFAULT : parts.line(), 1);
        name = line(context, letters.size().sp, SMALLEST_NAME, parts.name() == null ? CapParts.system(letters.weight()) : parts.name(), 2);
        // In a low cap the app gets smaller first, so that the name keeps room for two lines.
        TextPaint smallest = new TextPaint(name.getPaint());
        smallest.setTextSize(Ui.px(context, SMALLEST_NAME));
        int left = height - top - bottom - 2 * smallest.getFontMetricsInt(null) - 2;
        int appHeight = Math.min(app.getLineHeight(), left);
        addView(app, new LayoutParams(width(screen, round, top + appHeight / 4), appHeight));
        addView(name, new LayoutParams(width(screen, round, top + appHeight), 0, 1));
    }

    /** The width that is visible at this distance from the top, less a small margin. */
    static int width(Rect screen, boolean round, int y) {
        double visible = round ? 2 * Math.sqrt((double) y * (screen.width() - y)) : screen.width();
        return (int) Math.round(visible - screen.width() * .04);
    }

    void set(String caller, String source, Bitmap picture) {
        // The bundled fonts have the finished letters. Some apps send a letter and its marks one by one.
        name.setText(Normalizer.normalize(caller, Normalizer.Form.NFC));
        app.setText(source);
        app.setVisibility(source.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        // A call repeats while it rings. The background stays as it is.
        CapGround next = CapGround.once(style, image, screen.width(), height, round, source, picture);
        if (next == ground) return;
        ground = next;
        name.setTextColor(ground.name());
        app.setTextColor(ground.detail());
        if (style.opacity() < CapStyle.OPAQUE) {
            // Keeps what shines through away from the strokes of the letters.
            name.setShadowLayer(Ui.px(getContext(), 3), 0, 0, ground.halo());
            app.setShadowLayer(Ui.px(getContext(), 2), 0, 0, ground.halo());
        }
        setBackground(new BitmapDrawable(getResources(), ground.bitmap()));
    }

    CapGround ground() {
        return ground;
    }

    /** The space is fixed, so a long text or a large system font gets smaller letters before it loses words. */
    private static TextView line(Context context, int size, int smallest, Typeface letters, int lines) {
        TextView line = new TextView(context);
        line.setTextSize(size);
        line.setTypeface(letters);
        line.setGravity(Gravity.CENTER);
        line.setIncludeFontPadding(false);
        line.setMaxLines(lines);
        line.setEllipsize(TextUtils.TruncateAt.END);
        line.setAutoSizeTextTypeUniformWithConfiguration(Ui.px(context, smallest), Math.round(line.getTextSize()), 1,
                TypedValue.COMPLEX_UNIT_PX);
        return line;
    }
}
