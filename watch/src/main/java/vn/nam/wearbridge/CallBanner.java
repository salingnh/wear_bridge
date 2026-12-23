package vn.nam.wearbridge;

import android.app.AppOpsManager;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Names the caller above the system call screen, which only shows a meaningless number for app calls.
 * Off until the owner grants one of the two ways in CallerWay. Only one of them draws at a time.
 * The name is never drawn while the watch is locked. It appears if the watch is unlocked during the call.
 */
final class CallBanner {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable EXPIRE = CallBanner::forget;
    /** The lock screen does not cover an accessibility window, and locking sends no broadcast. */
    private static final long LOCK_CHECK = 250;
    private static final Runnable CHECK_LOCK = () -> update(false);
    /** Registered only while a call rings. */
    private static final BroadcastReceiver LOCK = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            update(Intent.ACTION_SCREEN_OFF.equals(intent.getAction()));
        }
    };
    /** Registered only while a call rings. Can arrive on any thread. */
    private static final AppOpsManager.OnOpChangedListener OVERLAY_CHANGED = (op, app) -> grantsChanged();
    private static final Set<CallerWay> refused = EnumSet.noneOf(CallerWay.class);
    private static Ringing ringing;
    private static CallerWay way;
    private static WindowManager windows;
    private static CallerCap view;

    /** How long the owner's own look at the name lasts. */
    static final long TRY_TIME = 5_000;

    /** A call, or with no tag the owner's own look at an invented one. */
    private record Ringing(Context app, String tag, String caller, String source, byte[] avatar, Bitmap picture, long until,
            CapStyle style) {
        boolean invented() { return tag == null; }
    }

    static void show(Context context, String tag, Packet call) {
        Context app = context.getApplicationContext();
        MAIN.post(() -> {
            if (call.sender.isEmpty() || CallerWay.ready(app).isEmpty()) {
                forget();
                return;
            }
            // The invented name goes at once. A new style waits for the next call, so a visible name does not jump.
            if (ringing != null && ringing.invented()) forget();
            CapStyle style = ringing != null && tag.equals(ringing.tag()) ? ringing.style() : CapStyle.load(WatchReceiver.settings(app));
            if (ringing != null && !style.equals(ringing.style())) remove();
            Bitmap picture = ringing != null && Arrays.equals(call.avatar, ringing.avatar()) ? ringing.picture()
                    : WatchReceiver.decodePreview(call.avatar);
            start(new Ringing(app, tag, call.sender, call.app, call.avatar, picture, call.ringsUntil(), style));
        });
    }

    /** Shows an invented name for a moment under the rules of a real call. Main thread only. */
    static String tryOut(Context context, CapStyle style) {
        Context app = context.getApplicationContext();
        NotificationManager cards = app.getSystemService(NotificationManager.class);
        long now = System.currentTimeMillis();
        // A call without a name has only a card.
        if (ringing != null && !ringing.invented()
                || Arrays.stream(cards.getActiveNotifications()).anyMatch(card -> CallActivity.isRinging(card, now))) {
            return CapStyle.RINGING;
        }
        forget();
        if (!cards.areNotificationsEnabled()) return CapStyle.MUTED;
        if (CallerWay.ready(app).isEmpty()) return CapStyle.NO_GRANT;
        if (app.getSystemService(KeyguardManager.class).isDeviceLocked()) return CapStyle.LOCKED;
        if (!app.getSystemService(PowerManager.class).isInteractive()) return CapStyle.ASLEEP;
        start(new Ringing(app, null, CapDemo.NAME, CapDemo.APP, null, CapDemo.picture(), now + TRY_TIME, style));
        if (view != null) return CapStyle.SHOWN;
        forget();
        return CapStyle.REFUSED;
    }

    /** A real call that does not get a name still ends the invented one. */
    static void endTryOut() {
        MAIN.post(() -> {
            if (ringing != null && ringing.invented()) forget();
        });
    }

    private static void start(Ringing next) {
        Context app = next.app();
        if (ringing == null) {
            IntentFilter lock = new IntentFilter(Intent.ACTION_USER_PRESENT);
            lock.addAction(Intent.ACTION_SCREEN_ON);
            lock.addAction(Intent.ACTION_SCREEN_OFF);
            // Only the system can send these three.
            app.registerReceiver(LOCK, lock);
            app.getSystemService(AppOpsManager.class).startWatchingMode(
                    AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, app.getPackageName(), OVERLAY_CHANGED);
        }
        // The phone repeats a ringing call when its notification changes, so a visible name only gets new text.
        ringing = next;
        if (view != null) view.set(next.caller(), next.source(), next.picture());
        MAIN.removeCallbacks(EXPIRE);
        MAIN.postDelayed(EXPIRE, next.until() - System.currentTimeMillis());
        update(false);
    }

    static void hide(String tag) {
        MAIN.post(() -> {
            if (ringing != null && tag.equals(ringing.tag())) forget();
        });
    }

    /** A way was granted or withdrawn. */
    static void grantsChanged() {
        if (Looper.myLooper() == Looper.getMainLooper()) update(false);
        else MAIN.post(() -> update(false));
    }

    private static void update(boolean screenOff) {
        MAIN.removeCallbacks(CHECK_LOCK);
        if (ringing == null) return;
        List<CallerWay> ready = CallerWay.ready(ringing.app());
        // The timer pauses while the watch sleeps, so the clock decides.
        if (ready.isEmpty() || ringing.until() <= System.currentTimeMillis()) {
            forget();
            return;
        }
        if (view != null && !ready.contains(way)) remove();
        // The lock can follow the screen by a moment, so the name leaves with the screen.
        if (screenOff || ringing.app().getSystemService(KeyguardManager.class).isDeviceLocked()) {
            if (ringing.invented()) {
                forget();
                return;
            }
            remove();
            RingingJob.start(ringing.app());
            return;
        }
        for (CallerWay next : ready) {
            if (view == null && !refused.contains(next) && !add(next)) refused.add(next);
        }
        if (way == CallerWay.ACCESSIBILITY) MAIN.postDelayed(CHECK_LOCK, LOCK_CHECK);
    }

    private static boolean add(CallerWay next) {
        Context context = next == CallerWay.ACCESSIBILITY ? CallerBannerService.connected : ringing.app();
        if (next == CallerWay.OVERLAY && Build.VERSION.SDK_INT >= 31) {
            Display display = context.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            context = context.createWindowContext(display, next.windowType, null);
        }
        WindowManager manager = context.getSystemService(WindowManager.class);
        CallerCap cap = new CallerCap(context, manager.getMaximumWindowMetrics().getBounds(),
                context.getResources().getConfiguration().isScreenRound(), ringing.style());
        cap.set(ringing.caller(), ringing.source(), ringing.picture());
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        // Android makes an overlay that lets touches through 20% transparent. So the overlay keeps the touches on
        // the name itself. The controls of the call screen are below it and get theirs either way.
        if (next != CallerWay.OVERLAY) flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
                cap.height, next.windowType, flags, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP;
        params.setFitInsetsTypes(0);
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        params.setTitle("Wear Bridge caller");
        try {
            manager.addView(cap, params);
        } catch (RuntimeException withdrawn) {
            // A grant can go at any time; the card still names the caller.
            return false;
        }
        windows = manager;
        view = cap;
        way = next;
        return true;
    }

    /** The way that draws now, or null. */
    static CallerWay drawing() {
        return way;
    }

    static boolean visible() {
        return view != null;
    }

    static boolean waiting() {
        return ringing != null;
    }

    private static void forget() {
        MAIN.removeCallbacks(EXPIRE);
        MAIN.removeCallbacks(CHECK_LOCK);
        remove();
        refused.clear();
        if (ringing == null) return;
        ringing.app().unregisterReceiver(LOCK);
        ringing.app().getSystemService(AppOpsManager.class).stopWatchingMode(OVERLAY_CHANGED);
        ringing = null;
        RingingJob.finish();
    }

    private static void remove() {
        if (view != null) windows.removeViewImmediate(view);
        view = null;
        windows = null;
        way = null;
    }
}
