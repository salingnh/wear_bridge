package vn.nam.wearbridge;

import android.app.AppOpsManager;
import android.app.KeyguardManager;
import android.app.Notification;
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
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Names the caller above the system call screen, which only shows a meaningless number for app calls.
 * Off until the owner grants one of the two ways in CallerWay. Only one of them draws at a time.
 * The name is never drawn while the watch is locked. It appears if the watch is unlocked during the call.
 * A call has either this name or a card, so our card never covers the call screen without need.
 */
final class CallBanner {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable EXPIRE = CallBanner::forget;
    /** The lock screen does not cover an accessibility window, and locking sends no broadcast. */
    private static final long LOCK_CHECK = 250;
    private static final Runnable CHECK_LOCK = () -> update(false, false);
    /** Registered only while a call rings. */
    private static final BroadcastReceiver LOCK = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            update(Intent.ACTION_SCREEN_OFF.equals(intent.getAction()), false);
        }
    };
    /** Registered only while a call rings. Can arrive on any thread. */
    private static final AppOpsManager.OnOpChangedListener OVERLAY_CHANGED = (op, app) -> grantsChanged();
    private static final Set<CallerWay> refused = EnumSet.noneOf(CallerWay.class);
    private static Ringing ringing;
    private static CallerWay way;
    private static WindowManager windows;
    private static CallerCap view;
    /** The card of this call is up, or the owner has swiped it away. */
    private static boolean posted;
    /** This call has already had its alert, or its name on the screen, so its card must not alert. */
    private static boolean silent;
    /** The owner has chosen Nhận or Từ chối. The name leaves, and the call stays listed until the phone ends it. */
    private static boolean pressed;

    /** How long the owner's own look at the name lasts. */
    static final long TRY_TIME = 5_000;

    /** A call, or with no tag the owner's own look at an invented one. */
    private record Ringing(Context app, String tag, String node, Packet call, Bitmap picture, long until, CapStore.Installed look,
            Notification card) {
        boolean invented() { return tag == null; }

        /** The ways that can draw this call now. */
        List<CallerWay> ready() { return call.sender.isEmpty() ? List.of() : CallerWay.ready(app); }
    }

    static void show(Context context, String tag, String node, Packet call) {
        Context app = context.getApplicationContext();
        MAIN.post(() -> {
            boolean first = ringing == null || !tag.equals(ringing.tag());
            if (first && ringing != null) {
                // Only one call has the name. Another one that still rings goes to its card. An invented one just goes.
                if (!ringing.invented() && ringing.until() > System.currentTimeMillis()) post(false);
                forget();
            }
            // A new style waits for the next call, so a visible name does not jump.
            CapStore.Installed look = first ? CapStore.current(app) : ringing.look();
            // One picture for a call, because every other one would draw the background again. Most need none.
            Bitmap picture = first || !call.sender.equals(ringing.call().sender) ? null : ringing.picture();
            if (picture == null && look.style().theme() == CapTheme.PICTURE) picture = WatchReceiver.decodePreview(call.avatar);
            start(new Ringing(app, tag, node, call, picture, call.ringsUntil(), look,
                    CallCard.build(app, tag, node, call, false)), first);
        });
    }

    /** The call without a posted card, or null. Main thread only. */
    static CallCard.Active held() {
        return ringing == null || ringing.invented() ? null : new CallCard.Active(ringing.tag(), ringing.card());
    }

    /** Shows an invented name for a moment under the rules of a real call. Main thread only. */
    static String tryOut(Context context, CapStyle style) {
        Context app = context.getApplicationContext();
        CapStore.Installed look = CapStore.current(app);
        if (!style.equals(look.style())) {
            // Older phones ask right after they send. What needs no files can be shown at once.
            if (!style.image().isEmpty() || !style.type().isEmpty()) return CapStyle.NOT_YET;
            look = new CapStore.Installed(style, CapParts.NONE);
        } else if (!look.complete()) return CapStyle.NOT_YET;
        NotificationManager cards = app.getSystemService(NotificationManager.class);
        long now = System.currentTimeMillis();
        // A card can also be left from before this process started.
        if (!CallCard.active(cards, now).isEmpty()) return CapStyle.RINGING;
        forget();
        if (!cards.areNotificationsEnabled()) return CapStyle.MUTED;
        if (CallerWay.ready(app).isEmpty()) return CapStyle.NO_GRANT;
        if (app.getSystemService(KeyguardManager.class).isDeviceLocked()) return CapStyle.LOCKED;
        if (!app.getSystemService(PowerManager.class).isInteractive()) return CapStyle.ASLEEP;
        start(new Ringing(app, null, null, new Packet("call", "", CapDemo.APP, CapDemo.NAME, "", now, null), CapDemo.picture(),
                now + TRY_TIME, look, null), true);
        if (view != null) return CapStyle.SHOWN;
        forget();
        return CapStyle.REFUSED;
    }

    /** A real call ends the invented one, even if nothing of it may be shown. */
    static void endTryOut() {
        MAIN.post(() -> {
            if (ringing != null && ringing.invented()) forget();
        });
    }

    private static void start(Ringing next, boolean first) {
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
        // An update of a card that alerted stays as it is, and Android does not alert twice for it.
        boolean update = posted && !first;
        if (first) silent = false;
        posted = false;
        pressed = false;
        if (next.call().sender.isEmpty()) remove();
        if (view != null) view.set(next.call().sender, next.call().app, next.picture());
        MAIN.removeCallbacks(EXPIRE);
        MAIN.postDelayed(EXPIRE, next.until() - System.currentTimeMillis());
        update(false, first || update);
        // An earlier packet, or an earlier process, may have left a card.
        if (view != null && !next.invented()) withdraw();
    }

    /** The phone says that the call no longer rings. */
    static void end(Context context, String tag) {
        NotificationManager cards = context.getSystemService(NotificationManager.class);
        cards.cancel(tag, CallCard.CARD_ID);
        MAIN.post(() -> {
            // The card may have been posted after the line above, by work that was already waiting here.
            cards.cancel(tag, CallCard.CARD_ID);
            if (ringing != null && tag.equals(ringing.tag())) forget();
        });
    }

    static void pressed(String tag) {
        MAIN.post(() -> {
            if (ringing == null || !tag.equals(ringing.tag())) return;
            pressed = true;
            remove();
        });
    }

    /** A way was granted or withdrawn. */
    static void grantsChanged() {
        if (Looper.myLooper() == Looper.getMainLooper()) update(false, false);
        else MAIN.post(() -> update(false, false));
    }

    /** Draws the name if it can be drawn. A card stands in when no way is ready or every window is refused. */
    private static void update(boolean screenOff, boolean alert) {
        MAIN.removeCallbacks(CHECK_LOCK);
        if (ringing == null) return;
        // The timer pauses while the watch sleeps, so the clock decides.
        if (ringing.until() <= System.currentTimeMillis()) {
            forget();
            return;
        }
        List<CallerWay> ready = ringing.ready();
        if (view != null && !ready.contains(way)) remove();
        if (pressed) return;
        if (ready.isEmpty()) {
            if (ringing.invented()) forget();
            else post(alert);
            return;
        }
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
        if (view == null && !ringing.invented()) post(alert);
        else if (posted) withdraw();
        if (way == CallerWay.ACCESSIBILITY) MAIN.postDelayed(CHECK_LOCK, LOCK_CHECK);
    }

    /** Once per packet, so a card that the owner swiped away does not come back with the next unlock. */
    private static void post(boolean alert) {
        if (posted || pressed) return;
        posted = true;
        silent |= !alert;
        try {
            ringing.app().getSystemService(NotificationManager.class).notify(ringing.tag(), CallCard.CARD_ID,
                    silent ? CallCard.build(ringing.app(), ringing.tag(), ringing.node(), ringing.call(), true) : ringing.card());
        } catch (IllegalArgumentException | SecurityException refusal) {
            WatchReceiver.last = "Wear OS từ chối đăng thông báo.";
        }
    }

    private static void withdraw() {
        posted = false;
        silent = true;
        ringing.app().getSystemService(NotificationManager.class).cancel(ringing.tag(), CallCard.CARD_ID);
    }

    private static boolean add(CallerWay next) {
        Context context = next == CallerWay.ACCESSIBILITY ? CallerBannerService.connected : ringing.app();
        if (next == CallerWay.OVERLAY && Build.VERSION.SDK_INT >= 31) {
            Display display = context.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            context = context.createWindowContext(display, next.windowType, null);
        }
        WindowManager manager = context.getSystemService(WindowManager.class);
        CallerCap cap = new CallerCap(context, manager.getMaximumWindowMetrics().getBounds(),
                context.getResources().getConfiguration().isScreenRound(), ringing.look().style(), ringing.look().parts());
        cap.set(ringing.call().sender, ringing.call().app, ringing.picture());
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
            // A grant can go at any time. The other way or the card names the caller.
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
        CapGround.drop();
        refused.clear();
        if (ringing == null) return;
        ringing.app().unregisterReceiver(LOCK);
        ringing.app().getSystemService(AppOpsManager.class).stopWatchingMode(OVERLAY_CHANGED);
        ringing = null;
        posted = false;
        pressed = false;
        RingingJob.finish();
    }

    private static void remove() {
        if (view != null) windows.removeViewImmediate(view);
        view = null;
        windows = null;
        way = null;
    }
}
