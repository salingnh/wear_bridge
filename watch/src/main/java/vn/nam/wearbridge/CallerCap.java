package vn.nam.wearbridge;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The caller's name and the app, the same for both ways to draw it. */
final class CallerCap extends LinearLayout {
    private final TextView name, app;

    CallerCap(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setPadding(Ui.px(context, 14), Ui.px(context, 6), Ui.px(context, 14), Ui.px(context, 6));
        GradientDrawable background = new GradientDrawable();
        background.setColor(WatchUi.SURFACE);
        background.setCornerRadius(Ui.px(context, 18));
        setBackground(background);
        addView(name = line(context, 18, WatchUi.TEXT, Typeface.BOLD, 2));
        addView(app = line(context, 13, WatchUi.MUTED, Typeface.NORMAL, 1));
    }

    void set(String caller, String source) {
        name.setText(caller);
        app.setText(source);
    }

    private static TextView line(Context context, int size, int color, int style, int lines) {
        TextView line = new TextView(context);
        line.setTextSize(size);
        line.setTextColor(color);
        line.setTypeface(Typeface.DEFAULT, style);
        line.setGravity(Gravity.CENTER);
        line.setMaxLines(lines);
        line.setEllipsize(TextUtils.TruncateAt.END);
        return line;
    }
}
