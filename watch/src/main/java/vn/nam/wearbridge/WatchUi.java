package vn.nam.wearbridge;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

final class WatchUi {
    static final int MINT = 0xff8af3cf;
    static final int CORAL = 0xffffa494;
    /** Accent of the cards that Wear OS draws. */
    static final int CARD = 0xff92e8cb;
    private static final int BACKGROUND = 0xff0a1d19;
    static final int SURFACE = 0xff173831;
    static final int TEXT = 0xfffff4e3;
    static final int MUTED = 0xffc4d6ce;

    static LinearLayout screen(Activity activity) {
        activity.getWindow().getDecorView().setBackgroundColor(BACKGROUND);
        LinearLayout box = Ui.column(activity, 26);
        box.setPadding(Ui.px(activity, 26), Ui.px(activity, 24),
                Ui.px(activity, 26), Ui.px(activity, 36));
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        return box;
    }

    static void heading(Activity activity, LinearLayout box, String title) {
        TextView view = label(activity, box, title, 22, false);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setAccessibilityHeading(true);
    }

    static TextView label(Activity activity, LinearLayout box, String text, int size, boolean secondary) {
        TextView view = Ui.text(activity, box, text, size);
        view.setTextColor(secondary ? MUTED : TEXT);
        view.setPadding(0, Ui.px(activity, 2), 0, Ui.px(activity, 2));
        return view;
    }

    static void caption(Activity activity, LinearLayout box, String text) {
        label(activity, box, text, 14, true).setGravity(Gravity.CENTER);
    }

    static void bubble(Activity activity, LinearLayout box, String text) {
        TextView view = label(activity, box, text, 16, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.gravity = Gravity.START;
        params.bottomMargin = Ui.px(activity, 4);
        view.setLayoutParams(params);
        view.setPadding(Ui.px(activity, 12), Ui.px(activity, 7), Ui.px(activity, 12), Ui.px(activity, 7));
        view.setBackground(rounded(activity, SURFACE));
    }

    static Button action(Activity activity, LinearLayout box, String text, int color, Runnable click) {
        Button button = Ui.button(activity, box, text, click);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = Ui.px(activity, 5);
        if (color != SURFACE) {
            params.leftMargin = Ui.px(activity, 22);
            params.rightMargin = Ui.px(activity, 22);
        }
        button.setLayoutParams(params);
        button.setMinHeight(Ui.px(activity, 48));
        button.setMinimumHeight(Ui.px(activity, 48));
        button.setTextSize(16);
        button.setTextColor(color == SURFACE ? TEXT : BACKGROUND);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setPadding(Ui.px(activity, 12), Ui.px(activity, 6), Ui.px(activity, 12), Ui.px(activity, 6));
        button.setBackgroundTintList(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x42658179), rounded(activity, color), null));
        return button;
    }

    static Button row(Activity activity, LinearLayout box, String title, String detail, Runnable click) {
        Button button = action(activity, box, title, SURFACE, click);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        if (!detail.isEmpty()) {
            SpannableString text = new SpannableString(title + "\n" + detail);
            int start = title.length() + 1;
            text.setSpan(new StyleSpan(Typeface.BOLD), 0, title.length(), 0);
            text.setSpan(new RelativeSizeSpan(0.84f), start, text.length(), 0);
            text.setSpan(new ForegroundColorSpan(MUTED), start, text.length(), 0);
            button.setTypeface(Typeface.DEFAULT);
            button.setText(text);
        }
        return button;
    }

    private static GradientDrawable rounded(Activity activity, int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(Ui.px(activity, 20));
        return background;
    }
}
