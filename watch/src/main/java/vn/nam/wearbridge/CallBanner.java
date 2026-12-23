package vn.nam.wearbridge;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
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
 * Off until the overlay permission is granted. Measured on Watch8: it stays above Samsung's call screen.
 * The name is never drawn while the watch is locked. It appears if the watch is unlocked during the call.
 */
final class CallBanner {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable EXPIRE = CallBanner::forget;
    /** Registered only while a call rings. */
    private static final BroadcastReceiver LOCK = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            update(Intent.ACTION_SCREEN_OFF.equals(intent.getAction()));
        }
    };
    private static Ringing ringing;
    private static WindowManager windows;
    private static LinearLayout view;

    private record Ringing(Context app, String tag, Packet call) {}

    static void show(Context context, String tag, Packet call) {
        Context app = context.getApplicationContext();
        MAIN.post(() -> {
            forget();
            if (call.sender.isEmpty() || !Settings.canDrawOverlays(app)) return;
            ringing = new Ringing(app, tag, call);
            IntentFilter lock = new IntentFilter(Intent.ACTION_USER_PRESENT);
            lock.addAction(Intent.ACTION_SCREEN_ON);
            lock.addAction(Intent.ACTION_SCREEN_OFF);
            // Only the system can send these three.
            app.registerReceiver(LOCK, lock);
            MAIN.postDelayed(EXPIRE, call.ringsUntil() - System.currentTimeMillis());
            update(false);
        });
    }

    static void hide(String tag) {
        MAIN.post(() -> {
            if (ringing != null && tag.equals(ringing.tag())) forget();
        });
    }

    private static void update(boolean screenOff) {
        if (ringing == null) return;
        // The timer pauses while the watch sleeps, so the clock decides.
        if (ringing.call().ringsUntil() <= System.currentTimeMillis()) {
            forget();
            return;
        }
        // The lock can follow the screen by a moment, so the name leaves with the screen.
        if (screenOff || ringing.app().getSystemService(KeyguardManager.class).isDeviceLocked()) {
            remove();
            RingingJob.start(ringing.app());
        } else if (view == null) {
            add(ringing.app(), ringing.call().sender, ringing.call().app);
        }
    }

    private static void add(Context app, String caller, String source) {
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
        background.setColor(WatchUi.SURFACE);
        background.setCornerRadius(18 * density);
        banner.setBackground(background);
        banner.addView(line(context, caller, 18, WatchUi.TEXT, Typeface.BOLD, 2));
        banner.addView(line(context, source, 13, WatchUi.MUTED, Typeface.NORMAL, 1));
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

    static boolean waiting() {
        return ringing != null;
    }

    private static void forget() {
        MAIN.removeCallbacks(EXPIRE);
        remove();
        if (ringing == null) return;
        ringing.app().unregisterReceiver(LOCK);
        ringing = null;
        RingingJob.finish();
    }

    private static void remove() {
        if (view != null) windows.removeViewImmediate(view);
        view = null;
        windows = null;
    }
}
