package vn.nam.wearbridge;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The caller's name on the top of the screen, from rim to rim. A round screen cuts it to its own shape. */
final class CallerCap extends LinearLayout {
    /** Part of the screen height it covers. Must stay below one half, where the call controls are. */
    static final float COVER = .42f;
    private static final int APP_SIZE = 13, NAME_SIZE = 24, SMALLEST_APP = 10, SMALLEST_NAME = 16;
    final int height;
    private final TextView app, name;

    CallerCap(Context context, Rect screen) {
        super(context);
        height = Math.round(screen.height() * COVER);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setBackgroundColor(WatchUi.SURFACE);
        int top = Math.round(screen.height() * .055f), bottom = Math.round(screen.height() * .025f);
        setPadding(0, top, 0, bottom);
        boolean round = context.getResources().getConfiguration().isScreenRound();
        // The app stands above the name because the circle leaves more width further down.
        app = line(context, APP_SIZE, SMALLEST_APP, WatchUi.MUTED, Typeface.NORMAL, 1);
        int appHeight = app.getLineHeight();
        addView(app, new LayoutParams(width(screen, round, top + appHeight / 4), appHeight));
        name = line(context, NAME_SIZE, SMALLEST_NAME, WatchUi.TEXT, Typeface.BOLD, 2);
        addView(name, new LayoutParams(width(screen, round, top + appHeight), 0, 1));
    }

    /** The width that is visible at this distance from the top, less a small margin. */
    static int width(Rect screen, boolean round, int y) {
        double visible = round ? 2 * Math.sqrt((double) y * (screen.width() - y)) : screen.width();
        return (int) Math.round(visible - screen.width() * .04);
    }

    void set(String caller, String source) {
        name.setText(caller);
        app.setText(source);
        app.setVisibility(source.isEmpty() ? View.INVISIBLE : View.VISIBLE);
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
