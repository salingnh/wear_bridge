package vn.nam.wearbridge;

import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Names the caller above the system call screen, which only shows a meaningless number for app calls.
 * Off until the overlay permission is granted. Whether Samsung's call screen hides it is not verified yet.
 */
final class CallBanner {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable EXPIRE = CallBanner::remove;
    private static WindowManager windows;
    private static LinearLayout view;
    private static String shownTag;

    static void show(Context context, String tag, Packet call, long remaining) {
        if (call.sender.isEmpty() || !Settings.canDrawOverlays(context)
                || context.getSystemService(KeyguardManager.class).isDeviceLocked()) return;
        Context app = context.getApplicationContext();
        MAIN.post(() -> add(app, tag, call.sender, call.app, remaining));
    }

    static void hide(String tag) {
        MAIN.post(() -> {
            if (tag.equals(shownTag)) remove();
        });
    }

    private static void add(Context app, String tag, String caller, String source, long remaining) {
        remove();
        Context context = app;
        if (Build.VERSION.SDK_INT >= 31) {
            Display display = app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
        }
        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout banner = new LinearLayout(context);
        banner.setOrientation(LinearLayout.VERTICAL);
        banner.setGravity(Gravity.CENTER);
        banner.setPadding(Math.round(14 * density), Math.round(6 * density), Math.round(14 * density), Math.round(6 * density));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xff173831);
        background.setCornerRadius(18 * density);
        banner.setBackground(background);
        banner.addView(line(context, caller, 18, 0xfffff4e3, Typeface.BOLD, 2));
        banner.addView(line(context, source, 13, 0xffc4d6ce, Typeface.NORMAL, 1));
        int screen = context.getResources().getDisplayMetrics().widthPixels;
        // Not touchable, so a tap always reaches the call screen below.
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(Math.round(screen * .68f),
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = Math.round(screen * .14f);
        params.setTitle("Wear Bridge caller");
        WindowManager manager = context.getSystemService(WindowManager.class);
        try {
            manager.addView(banner, params);
        } catch (RuntimeException refused) {
            // The permission can be withdrawn at any time; the card still names the caller.
            return;
        }
        windows = manager;
        view = banner;
        shownTag = tag;
        MAIN.postDelayed(EXPIRE, remaining);
    }

    private static TextView line(Context context, String text, int size, int color, int style, int lines) {
        TextView line = new TextView(context);
        line.setText(text);
        line.setTextSize(size);
        line.setTextColor(color);
        line.setTypeface(Typeface.DEFAULT, style);
        line.setGravity(Gravity.CENTER);
        line.setMaxLines(lines);
        line.setEllipsize(TextUtils.TruncateAt.END);
        return line;
    }

    static boolean visible() {
        return view != null;
    }

    private static void remove() {
        MAIN.removeCallbacks(EXPIRE);
        if (view != null) windows.removeViewImmediate(view);
        view = null;
        windows = null;
        shownTag = null;
    }
}
