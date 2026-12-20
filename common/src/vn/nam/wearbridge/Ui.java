package vn.nam.wearbridge;

import android.app.Activity;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class Ui {
    static LinearLayout column(Activity a, int pad) {
        ScrollView scroller = new ScrollView(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pp = px(a, pad);
        box.setPadding(pp, pp, pp, pp);
        scroller.setClipToPadding(false);
        a.getWindow().setDecorFitsSystemWindows(false);
        scroller.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        scroller.addView(box);
        a.setContentView(scroller);
        return box;
    }
    static int px(Activity a, int dp) {
        return Math.round(dp * a.getResources().getDisplayMetrics().density);
    }
    static TextView text(Activity a, LinearLayout into, String s, int size) {
        TextView v = new TextView(a);
        v.setText(s);
        v.setTextSize(size);
        v.setPadding(0, px(a, 5), 0, px(a, 5));
        into.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return v;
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
