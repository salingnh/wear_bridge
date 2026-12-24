package vn.nam.wearbridge;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

final class WatchUi {
    static final int MINT = 0xff8af3cf;
    static final int CORAL = 0xffffa494;
    /** Accent of the cards that Wear OS draws. */
    static final int CARD = 0xff92e8cb;
    private static final int BACKGROUND = 0xff000000;
    private static final int OUTLINE = 0xff7d938b;
    static final int SURFACE = 0xff173831;
    static final int TEXT = 0xfffff4e3;
    static final int MUTED = 0xffc4d6ce;

    /** A scrolling column whose first and last items stay clear of the round edge. */
    static LinearLayout screen(Activity activity) {
        activity.getWindow().getDecorView().setBackgroundColor(BACKGROUND);
        LinearLayout box = Ui.column(activity);
        int width = activity.getResources().getDisplayMetrics().widthPixels;
        box.setPadding(Math.round(width * .115f), Math.round(width * .12f), Math.round(width * .115f), Math.round(width * .2f));
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        return box;
    }

    static void heading(Activity activity, LinearLayout box, String title) {
        TextView view = label(activity, box, title, 20, false);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setPadding(Ui.px(activity, 8), 0, Ui.px(activity, 8), Ui.px(activity, 2));
        view.setAccessibilityHeading(true);
    }

    static TextView label(Activity activity, LinearLayout box, String text, int size, boolean secondary) {
        TextView view = Ui.text(activity, box, text, size);
        view.setTextColor(secondary ? MUTED : TEXT);
        // The Wear OS default for plain text is a thin, narrow font.
        view.setTypeface(Typeface.DEFAULT);
        view.setPadding(0, Ui.px(activity, 2), 0, Ui.px(activity, 2));
        return view;
    }

    static void caption(Activity activity, LinearLayout box, String text) {
        TextView view = label(activity, box, text, 14, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, 0, 0, Ui.px(activity, 4));
    }

    static void section(Activity activity, LinearLayout box, String title) {
        TextView view = label(activity, box, title, 15, false);
        view.setTextColor(MINT);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setPadding(0, Ui.px(activity, 12), 0, 0);
        view.setAccessibilityHeading(true);
    }

    /** Reading text. A part between two pairs of asterisks is bold. */
    static void paragraph(Activity activity, LinearLayout box, String text) {
        label(activity, box, "", 15, false).setText(Ui.bold(text));
    }

    static void expired(Activity activity, LinearLayout box) {
        caption(activity, box, "Tin nhắn đã hết hạn sau 5 phút. Xem tin trên điện thoại.");
    }

    /** Small text above a bubble or below a control. */
    static void note(Activity activity, LinearLayout box, String text) {
        label(activity, box, text, 14, true).setPadding(Ui.px(activity, 12), Ui.px(activity, 6), Ui.px(activity, 12), Ui.px(activity, 2));
    }

    static void bubble(Activity activity, LinearLayout box, String text) {
        TextView view = label(activity, box, text, 16, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.gravity = Gravity.START;
        params.topMargin = Ui.px(activity, 6);
        view.setLayoutParams(params);
        view.setPadding(Ui.px(activity, 12), Ui.px(activity, 7), Ui.px(activity, 12), Ui.px(activity, 7));
        view.setBackground(rounded(activity, SURFACE));
    }

    static Button action(Activity activity, LinearLayout box, String text, int color, Runnable click) {
        Button button = button(activity, box, text, color, click);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) button.getLayoutParams();
        params.topMargin = Ui.px(activity, 8);
        params.leftMargin = params.rightMargin = Ui.px(activity, 22);
        return button;
    }

    /** Two equal choices next to each other, so both are visible without scrolling. */
    static void choice(Activity activity, LinearLayout box, String first, Runnable onFirst, String second, Runnable onSecond) {
        LinearLayout row = new LinearLayout(activity);
        row.setBaselineAligned(false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = Ui.px(activity, 8);
        box.addView(row, params);
        Button left = button(activity, row, first, MINT, onFirst), right = button(activity, row, second, CORAL, onSecond);
        for (Button button : new Button[]{left, right}) {
            LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, -1, 1);
            half.leftMargin = button == right ? Ui.px(activity, 6) : 0;
            button.setLayoutParams(half);
            button.setPadding(Ui.px(activity, 4), Ui.px(activity, 6), Ui.px(activity, 4), Ui.px(activity, 6));
        }
    }

    static Button row(Activity activity, LinearLayout box, String title, String detail, Runnable click) {
        Button button = button(activity, box, title, SURFACE, click);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        if (!detail.isEmpty()) {
            button.setTypeface(Typeface.DEFAULT);
            button.setText(titled(title, detail));
        }
        return button;
    }

    /** One conversation of the history: who, what and when, with the sender's picture. */
    static void message(Activity activity, LinearLayout box, byte[] avatar, String sender, String body, String meta,
            Runnable click) {
        Button row = row(activity, box, brief(sender, 24), body.isEmpty() ? meta : brief(body, 30) + "\n" + meta, click);
        row.setContentDescription(sender + "\n" + body + "\n" + meta);
        BitmapDrawable picture = new BitmapDrawable(activity.getResources(), Avatar.bitmap(avatar, sender));
        int size = Ui.px(activity, 32);
        picture.setBounds(0, 0, size, size);
        row.setCompoundDrawablesRelative(picture, null, null, null);
        row.setCompoundDrawablePadding(Ui.px(activity, 10));
        row.setPadding(Ui.px(activity, 10), Ui.px(activity, 7), Ui.px(activity, 8), Ui.px(activity, 7));
    }

    /** At most about two lines of a row, so that more than one conversation fits on the screen. */
    private static String brief(String text, int limit) {
        String line = text.replace('\n', ' ');
        return line.length() <= limit ? line : Packet.crop(line, limit - 1).trim() + "…";
    }

    /** A ringing call, outlined and with a handset so that it stands out from the messages below. */
    static void call(Activity activity, LinearLayout box, String caller, String detail, Runnable click) {
        Button row = row(activity, box, caller, detail, click);
        GradientDrawable shape = rounded(activity, SURFACE);
        shape.setStroke(Ui.px(activity, 2), MINT);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x42658179), shape, null));
        Drawable handset = activity.getDrawable(R.drawable.ic_call);
        int size = Ui.px(activity, 24);
        handset.setBounds(0, 0, size, size);
        row.setCompoundDrawablesRelative(handset, null, null, null);
        row.setCompoundDrawablePadding(Ui.px(activity, 12));
    }

    /** The way to the settings. A line and a round outlined icon keep it apart from the filled history rows. */
    static void settingsButton(Activity activity, LinearLayout box, Runnable click) {
        View line = new View(activity);
        line.setBackgroundColor(OUTLINE);
        LinearLayout.LayoutParams rule = new LinearLayout.LayoutParams(Ui.px(activity, 64), Ui.px(activity, 1));
        rule.topMargin = Ui.px(activity, 16);
        rule.bottomMargin = Ui.px(activity, 12);
        box.addView(line, rule);
        ImageButton button = new ImageButton(activity);
        button.setImageResource(R.drawable.ic_settings);
        button.setContentDescription("Cài đặt");
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(BACKGROUND);
        circle.setStroke(Ui.px(activity, 2), OUTLINE);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x42658179), circle, null));
        button.setOnClickListener(view -> click.run());
        box.addView(button, new LinearLayout.LayoutParams(Ui.px(activity, 48), Ui.px(activity, 48)));
        TextView label = label(activity, box, "Cài đặt", 13, true);
        label.setGravity(Gravity.CENTER);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Looks like a row but only states something. */
    static void info(Activity activity, LinearLayout box, String title, String detail) {
        surface(activity, label(activity, box, "", 16, false)).setText(titled(title, detail));
    }

    static Switch toggle(Activity activity, LinearLayout box, String title, boolean on,
            CompoundButton.OnCheckedChangeListener changed) {
        Switch toggle = new Switch(activity);
        box.addView(toggle);
        toggle.setTextSize(16);
        toggle.setTextColor(TEXT);
        toggle.setText(title);
        toggle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        toggle.setChecked(on);
        toggle.setOnCheckedChangeListener(changed);
        surface(activity, toggle);
        return toggle;
    }

    private static Button button(Activity activity, LinearLayout box, String text, int color, Runnable click) {
        Button button = Ui.button(activity, box, text, click);
        button.setTextSize(16);
        button.setTextColor(color == SURFACE ? TEXT : BACKGROUND);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setStateListAnimator(null);
        surface(activity, button);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x42658179), rounded(activity, color), null));
        return button;
    }

    private static TextView surface(Activity activity, TextView view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = Ui.px(activity, 6);
        view.setLayoutParams(params);
        view.setGravity(view instanceof Button && !(view instanceof Switch) ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
        view.setMinHeight(Ui.px(activity, 48));
        view.setMinimumHeight(Ui.px(activity, 48));
        view.setPadding(Ui.px(activity, 14), Ui.px(activity, 7), Ui.px(activity, 14), Ui.px(activity, 7));
        view.setBackground(rounded(activity, SURFACE));
        return view;
    }

    private static CharSequence titled(String title, String detail) {
        SpannableString text = new SpannableString(title + "\n" + detail);
        int start = title.length() + 1;
        text.setSpan(new StyleSpan(Typeface.BOLD), 0, title.length(), 0);
        text.setSpan(new RelativeSizeSpan(0.875f), start, text.length(), 0);
        text.setSpan(new ForegroundColorSpan(MUTED), start, text.length(), 0);
        return text;
    }

    private static GradientDrawable rounded(Activity activity, int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(Ui.px(activity, 20));
        return background;
    }
}
