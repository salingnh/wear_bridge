package vn.nam.wearbridge;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.Switch;
import android.widget.TextView;

/** The few pieces every phone screen is made of. Colours come from resources, so they follow the system theme. */
final class PhoneUi {
    private static final int SIDE = 20, INSIDE = 16, TARGET = 48;

    static LinearLayout screen(Activity a, String title) {
        LinearLayout box = Ui.column(a);
        box.setPadding(Ui.px(a, SIDE), Ui.px(a, 16), Ui.px(a, SIDE), Ui.px(a, 24));
        TextView view = text(a, box, title, 26, R.color.text);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setAccessibilityHeading(true);
        return box;
    }

    static TextView text(Activity a, LinearLayout box, String text, int size, int color) {
        TextView view = Ui.text(a, box, text, size);
        view.setTextColor(a.getColor(color));
        view.setLineSpacing(0, 1.1f);
        return view;
    }

    /** Reading text. A part between two pairs of asterisks is bold. */
    static TextView paragraph(Activity a, LinearLayout box, String text) {
        TextView view = text(a, box, "", 16, R.color.text);
        view.setText(Ui.bold(text));
        view.setPadding(0, Ui.px(a, 4), 0, Ui.px(a, 4));
        return view;
    }

    static TextView section(Activity a, LinearLayout box, String title) {
        TextView view = text(a, box, title, 15, R.color.accent);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setAccessibilityHeading(true);
        view.setPadding(0, Ui.px(a, 24), 0, Ui.px(a, 8));
        return view;
    }

    static LinearLayout card(Activity a, LinearLayout box) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(a, R.color.surface));
        card.setClipToOutline(true);
        box.addView(card, new LinearLayout.LayoutParams(-1, -2));
        return card;
    }

    static void padded(Activity a, LinearLayout card) {
        card.setPadding(Ui.px(a, INSIDE), Ui.px(a, INSIDE), Ui.px(a, INSIDE), Ui.px(a, INSIDE));
    }

    static Switch toggle(Activity a, LinearLayout card, String label, boolean on, CompoundButton.OnCheckedChangeListener changed) {
        Switch toggle = new Switch(a);
        toggle.setText(label);
        toggle.setTextSize(16);
        toggle.setTextColor(a.getColor(R.color.text));
        toggle.setMinHeight(Ui.px(a, 52));
        toggle.setPadding(Ui.px(a, INSIDE), Ui.px(a, 6), Ui.px(a, INSIDE), Ui.px(a, 6));
        toggle.setSwitchPadding(Ui.px(a, 12));
        toggle.setBackground(ripple(a, null));
        // The default white thumb hardly shows on a white card.
        toggle.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{a.getColor(R.color.accent), a.getColor(R.color.switch_off)}));
        toggle.setChecked(on);
        toggle.setOnCheckedChangeListener(changed);
        card.addView(toggle, new LinearLayout.LayoutParams(-1, -2));
        return toggle;
    }

    /** The one main action of a screen or card. */
    static Button primary(Activity a, LinearLayout box, String label, Runnable click) {
        return button(a, box, label, R.color.accent, R.color.on_accent, click);
    }

    static Button secondary(Activity a, LinearLayout box, String label, Runnable click) {
        return button(a, box, label, R.color.surface, R.color.text, click);
    }

    private static Button button(Activity a, LinearLayout box, String label, int fill, int text, Runnable click) {
        Button button = Ui.button(a, box, label, click);
        button.setTextSize(16);
        button.setTextColor(a.getColor(text));
        button.setMinHeight(Ui.px(a, TARGET));
        button.setMinimumHeight(Ui.px(a, TARGET));
        button.setPadding(Ui.px(a, INSIDE), Ui.px(a, 10), Ui.px(a, INSIDE), Ui.px(a, 10));
        button.setStateListAnimator(null);
        button.setBackground(ripple(a, rounded(a, fill)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = Ui.px(a, 12);
        button.setLayoutParams(params);
        return button;
    }

    /** As wide as its label, for a row with other things. */
    static Button small(Activity a, LinearLayout row, String label, boolean main, Runnable click) {
        Button button = main ? primary(a, row, label, click) : secondary(a, row, label, click);
        button.setTextSize(15);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        return button;
    }

    /** One of several choices, of which one is selected. */
    static TextView choice(Activity a, LinearLayout row, String label, Runnable click) {
        TextView view = new TextView(a) {
            @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName(RadioButton.class.getName());
                info.setCheckable(true);
                info.setChecked(isSelected());
            }

            @Override public void setSelected(boolean selected) {
                super.setSelected(selected);
                setTextColor(a.getColor(selected ? R.color.accent : R.color.text));
                GradientDrawable frame = new GradientDrawable();
                frame.setCornerRadius(Ui.px(a, 14));
                frame.setStroke(Ui.px(a, selected ? 3 : 1), a.getColor(selected ? R.color.accent : R.color.outline));
                setBackground(frame);
            }
        };
        view.setText(label);
        view.setTextSize(15);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(Ui.px(a, TARGET));
        view.setMinWidth(Ui.px(a, TARGET));
        view.setPadding(Ui.px(a, 12), 0, Ui.px(a, 12), 0);
        view.setSelected(false);
        view.setOnClickListener(pressed -> click.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.rightMargin = Ui.px(a, 8);
        row.addView(view, params);
        return view;
    }

    /** A row that scrolls sideways when it is wider than the screen. */
    static LinearLayout strip(Activity a, LinearLayout box) {
        LinearLayout row = new LinearLayout(a);
        // Letters of different fonts have different baselines.
        row.setBaselineAligned(false);
        HorizontalScrollView scroller = new HorizontalScrollView(a);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.addView(row);
        box.addView(scroller, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    /** A low-key link to another screen. */
    static Button link(Activity a, LinearLayout box, String label, Runnable click) {
        Button link = Ui.button(a, box, label, click);
        link.setTextSize(15);
        link.setTextColor(a.getColor(R.color.text_muted));
        link.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        link.setMinHeight(Ui.px(a, TARGET));
        link.setMinimumHeight(Ui.px(a, TARGET));
        link.setPadding(0, 0, 0, 0);
        link.setBackground(ripple(a, null));
        link.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_next, 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = Ui.px(a, 12);
        link.setLayoutParams(params);
        return link;
    }

    /** Shows the text, or takes no space when there is none. */
    static void set(TextView view, String text) {
        view.setText(text);
        view.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private static RippleDrawable ripple(Activity a, GradientDrawable shape) {
        return new RippleDrawable(ColorStateList.valueOf(0x42658179), shape, shape == null ? new ColorDrawable(-1) : null);
    }

    private static GradientDrawable rounded(Activity a, int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(a.getColor(color));
        shape.setCornerRadius(Ui.px(a, 20));
        return shape;
    }
}
