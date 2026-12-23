package vn.nam.wearbridge;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Invented call screen for looking at the caller banner. The positions are guesses, not Samsung's layout. */
public final class StandInCallActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        text(root, "+84 000 000 000", 18, .24f);
        text(root, "Màn gọi giả lập", 14, .48f);
        button(root, "✕", 0xffc0392b, Gravity.START);
        button(root, "✓", 0xff1e8449, Gravity.END);
        setContentView(root);
    }

    private void text(FrameLayout root, String label, int size, float top) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(Color.WHITE);
        view.setTypeface(Typeface.DEFAULT);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        params.topMargin = Math.round(getResources().getDisplayMetrics().heightPixels * top);
        root.addView(view, params);
    }

    private void button(FrameLayout root, String label, int color, int side) {
        int screen = getResources().getDisplayMetrics().widthPixels, size = Math.round(screen * .27f);
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(24);
        view.setTextColor(Color.WHITE);
        view.setGravity(Gravity.CENTER);
        view.setOnClickListener(pressed -> view.setText("•"));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(color);
        view.setBackground(circle);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(size, size, Gravity.TOP | side);
        params.topMargin = Math.round(getResources().getDisplayMetrics().heightPixels * .6f);
        params.leftMargin = params.rightMargin = Math.round(screen * .17f);
        root.addView(view, params);
    }
}
