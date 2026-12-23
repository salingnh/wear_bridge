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

/**
 * The caller's name on the top of the screen, from rim to rim. A round screen cuts it to its own shape.
 * The phone uses the same view for its preview.
 */
final class CallerCap extends LinearLayout {
    private static final int APP_SIZE = 13, NAME_SIZE = 24, SMALLEST_APP = 10, SMALLEST_NAME = 16;
    final int height;
    private final Rect screen;
    private final boolean round;
    private final CapTheme theme;
    private final TextView app, name;
    private String drawnApp;
    private Bitmap drawnPicture;

    CallerCap(Context context, Rect screen, boolean round, CapStyle style) {
        super(context);
        this.screen = screen;
        this.round = round;
        theme = style.theme();
        height = Math.round(screen.height() * style.cover() / 100f);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        int top = Math.round(screen.height() * .055f), bottom = Math.round(screen.height() * .025f);
        setPadding(0, top, 0, bottom);
        // The app stands above the name because the circle leaves more width further down.
        app = line(context, APP_SIZE, SMALLEST_APP, theme.detail, Typeface.NORMAL, 1);
        name = line(context, NAME_SIZE, SMALLEST_NAME, CapTheme.NAME, Typeface.BOLD, 2);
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
        name.setText(caller);
        app.setText(source);
        app.setVisibility(source.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        // A call repeats while it rings. The same background must not be drawn again.
        if (source.equals(drawnApp) && picture == drawnPicture) return;
        drawnApp = source;
        drawnPicture = picture;
        setBackground(new BitmapDrawable(getResources(),
                theme.draw(screen.width(), screen.height(), height, round, source, picture)));
    }

    /** The space is fixed, so a long text or a large system font gets smaller letters before it loses words. */
    private static TextView line(Context context, int size, int smallest, int color, int style, int lines) {
        TextView line = new TextView(context);
        line.setTextSize(size);
        line.setTextColor(color);
        line.setTypeface(Typeface.DEFAULT, style);
        line.setGravity(Gravity.CENTER);
        line.setIncludeFontPadding(false);
        line.setMaxLines(lines);
        line.setEllipsize(TextUtils.TruncateAt.END);
        line.setAutoSizeTextTypeUniformWithConfiguration(Ui.px(context, smallest), Math.round(line.getTextSize()), 1,
                TypedValue.COMPLEX_UNIT_PX);
        return line;
    }
}
