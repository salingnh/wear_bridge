package vn.nam.wearbridge;

import android.app.Activity;
import android.content.Context;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class Ui {
    private static final int MAX_WIDTH = 600;

    /** A scrolling column. It stays below the status bar and scrolls behind the navigation bar. */
    static LinearLayout column(Activity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        boolean wide = a.getResources().getConfiguration().screenWidthDp > MAX_WIDTH;
        ScrollView scroller = new ScrollView(a);
        scroller.setClipToPadding(false);
        scroller.addView(box, new FrameLayout.LayoutParams(wide ? px(a, MAX_WIDTH) : ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
        FrameLayout root = new FrameLayout(a);
        root.addView(scroller);
        a.getWindow().setDecorFitsSystemWindows(false);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            // The page gets shorter above a keyboard, which makes it scroll to the field in use.
            int keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom;
            view.setPadding(safe.left, safe.top, safe.right, keyboard);
            scroller.setPadding(0, 0, 0, keyboard > 0 ? 0 : safe.bottom);
            return insets;
        });
        a.setContentView(root);
        return box;
    }

    static int px(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    static TextView text(Activity a, LinearLayout into, String s, int size) {
        TextView v = new TextView(a);
        v.setText(s);
        v.setTextSize(size);
        into.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return v;
    }

    /** Turns every **part** bold. */
    static CharSequence bold(String text) {
        SpannableStringBuilder result = new SpannableStringBuilder();
        String[] parts = text.split("\\*\\*");
        for (int i = 0; i < parts.length; i++) {
            if (i % 2 == 0) result.append(parts[i]);
            else result.append(parts[i], new StyleSpan(Typeface.BOLD), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return result;
    }

    static Button button(Activity a, LinearLayout into, String label, Runnable click) {
        Button b = new Button(a);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> click.run());
        into.addView(b);
        return b;
    }
}
