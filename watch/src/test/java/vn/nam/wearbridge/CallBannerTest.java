package vn.nam.wearbridge;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.os.PowerManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inspector.WindowInspector;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowSettings;
import org.robolectric.shadows.ShadowWindowManagerImpl;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, shadows = CallBannerTest.RefusingWindows.class)
public final class CallBannerTest {
    private final String node = UUID.randomUUID().toString();
    private final long time = System.currentTimeMillis() - 100;
    private Context context;
    private CallerBannerService service;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        shadowOf(context.getSystemService(NotificationManager.class)).setNotificationsEnabled(true);
        ShadowSettings.setCanDrawOverlays(true);
        CapStore.restart();
    }

    private void install(CapStyle style) {
        assertTrue(CapStore.install(context, style.encode(), name -> null));
    }

    @After public void removeBanner() {
        CallBanner.end(context, node + ":call");
        shadowOf(Looper.getMainLooper()).idle();
        if (CallerBannerService.connected != null) service.onUnbind(null);
        RefusingWindows.refused = 0;
    }

    @Test public void staysOffWithoutPermissionOrOnALockedWatchOrWithoutAName() throws Exception {
        ShadowSettings.setCanDrawOverlays(false);
        assertFalse(ring("Lan", time));
        ShadowSettings.setCanDrawOverlays(true);
        shadowOf(context.getSystemService(KeyguardManager.class)).setIsDeviceLocked(true);
        assertFalse(ring("Lan", time + 1));
        shadowOf(context.getSystemService(KeyguardManager.class)).setIsDeviceLocked(false);
        assertFalse(ring("", time + 2));
        assertTrue(ring("Lan", time + 3));
    }

    @Test public void drawsOnceWithWhatIsGrantedAndPrefersTheOverlay() throws Exception {
        assertEquals(List.of(), CallerWay.granted(false, false));
        assertEquals(List.of(CallerWay.OVERLAY), CallerWay.granted(true, false));
        assertEquals(List.of(CallerWay.ACCESSIBILITY), CallerWay.granted(false, true));
        assertEquals(List.of(CallerWay.OVERLAY, CallerWay.ACCESSIBILITY), CallerWay.granted(true, true));
        for (boolean overlay : new boolean[]{false, true}) for (boolean on : new boolean[]{false, true}) {
            grant(overlay, on);
            boolean drawn = ring("Lan", time + (overlay ? 2 : 0) + (on ? 1 : 0));
            assertEquals(overlay || on, drawn);
            assertEquals(overlay ? CallerWay.OVERLAY : on ? CallerWay.ACCESSIBILITY : null, CallBanner.drawing());
            assertEquals(drawn ? List.of(CallBanner.drawing().windowType) : List.of(), windows());
            CallBanner.end(context, node + ":call");
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(List.of(), windows());
        }
    }

    /** Android draws an overlay with FLAG_NOT_TOUCHABLE at 80%, and the call screen shows through it. */
    @Test public void onlyTheOverlayTakesTouchesAndNeitherTakesFocusOrTouchesOutside() throws Exception {
        for (boolean overlay : new boolean[]{true, false}) {
            grant(overlay, !overlay);
            assertTrue(ring("Lan", time + (overlay ? 0 : 1)));
            WindowManager.LayoutParams params = (WindowManager.LayoutParams) banners().get(0).getLayoutParams();
            assertEquals(overlay, (params.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) == 0);
            assertNotEquals(0, params.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            assertNotEquals(0, params.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            assertEquals(1f, params.alpha, 0);
        }
    }

    @Test public void usesTheOtherWayForACallWhenAWindowIsRefused() throws Exception {
        grant(true, true);
        RefusingWindows.refused = CallerWay.OVERLAY.windowType;
        assertTrue(ring("Lan", time));
        assertEquals(CallerWay.ACCESSIBILITY, CallBanner.drawing());
        assertEquals(List.of(CallerWay.ACCESSIBILITY.windowType), windows());
        show(new Packet("clear", "call", "", "", "", time + 1, null));
        RefusingWindows.refused = 0;
        assertTrue(ring("Lan", time + 2));
        assertEquals(CallerWay.OVERLAY, CallBanner.drawing());
        grant(true, false);
        show(new Packet("clear", "call", "", "", "", time + 3, null));
        RefusingWindows.refused = CallerWay.OVERLAY.windowType;
        assertFalse(ring("Lan", time + 4));
    }

    /** The phone repeats a ringing call. That, the lock and a change of the way keep the one background. */
    @Test public void theBackgroundIsDrawnOncePerCall() throws Exception {
        for (CapTheme theme : new CapTheme[]{CapTheme.EMERALD, CapTheme.PICTURE}) {
            int at = theme == CapTheme.EMERALD ? 0 : 100;
            install(new CapStyle(CapStyle.STANDARD, theme));
            grant(true, true);
            Packet first = new Packet("call", "call", "Zalo", "Lan", "", time + at, null).withAvatar(picture(Color.RED));
            show(first);
            Drawable drawn = banners().get(0).getBackground();
            Bitmap bitmap = ((BitmapDrawable) drawn).getBitmap();
            for (int i = 1; i < 6; i++) {
                show(new Packet("call", "call", "Zalo", "Lan", "", time + at + i, null).withAvatar(picture(i % 2 == 0 ? Color.RED : Color.BLUE)));
                assertSame(drawn, banners().get(0).getBackground());
            }
            lock(true);
            send(Intent.ACTION_SCREEN_OFF);
            lock(false);
            send(Intent.ACTION_USER_PRESENT);
            assertSame(bitmap, ((BitmapDrawable) banners().get(0).getBackground()).getBitmap());
            grant(false, true);
            assertEquals(CallerWay.ACCESSIBILITY, CallBanner.drawing());
            assertSame(bitmap, ((BitmapDrawable) banners().get(0).getBackground()).getBitmap());
            show(new Packet("clear", "call", "", "", "", time + at + 10, null));
            grant(true, true);
            show(new Packet("call", "call", "Zalo", "Lan", "", time + at + 11, null));
            assertNotSame("the next call draws its own", bitmap, ((BitmapDrawable) banners().get(0).getBackground()).getBitmap());
            show(new Packet("clear", "call", "", "", "", time + at + 12, null));
        }
    }

    @Test public void withdrawingAGrantDuringACallRemovesItsBanner() throws Exception {
        grant(true, true);
        assertTrue(ring("Lan", time));
        grant(false, true);
        assertEquals(CallerWay.ACCESSIBILITY, CallBanner.drawing());
        assertEquals(1, windows().size());
        // A grant that arrives while a name is up waits for the next call.
        grant(true, true);
        assertEquals(CallerWay.ACCESSIBILITY, CallBanner.drawing());
        grant(true, false);
        assertEquals(CallerWay.OVERLAY, CallBanner.drawing());
        grant(false, false);
        assertFalse(CallBanner.visible());
        assertEquals(List.of(), windows());
        // The call still waits for a way until it ends.
        assertTrue(CallBanner.waiting());
    }

    @Test public void aNamedCallHasNoCardUnlockedOrLocked() throws Exception {
        for (boolean overlay : new boolean[]{true, false}) {
            int at = overlay ? 0 : 10;
            grant(overlay, !overlay);
            assertTrue(ring("Lan", time + at));
            assertEquals(0, cards());
            lock(true);
            send(Intent.ACTION_SCREEN_OFF);
            assertTrue(ring("Lan", time + at + 1) || cards() == 0);
            assertEquals(0, cards());
            lock(false);
            send(Intent.ACTION_USER_PRESENT);
            assertTrue(CallBanner.visible());
            assertEquals(0, cards());
            show(new Packet("clear", "call", "", "", "", time + at + 2, null));
            assertEquals(0, cards());
        }
    }

    @Test public void aCallThatCannotBeNamedAlertsWithItsCard() throws Exception {
        grant(false, false);
        assertFalse(ring("Lan", time));
        assertAlerts(true);
        show(new Packet("clear", "call", "", "", "", time + 1, null));
        assertNull(card());
        grant(true, false);
        assertFalse(ring("", time + 2));
        assertAlerts(true);
        // The name comes with a later packet, and the card goes.
        assertTrue(ring("Lan", time + 3));
        assertEquals(0, cards());
        // The other way round, the late card is silent.
        assertFalse(ring("", time + 4));
        assertAlerts(false);
        show(new Packet("clear", "call", "", "", "", time + 5, null));
        grant(true, true);
        RefusingWindows.refused = -1;
        assertFalse(ring("Lan", time + 6));
        assertAlerts(true);
    }

    @Test public void aLateCardComesOnceAndSilently() throws Exception {
        grant(true, false);
        assertTrue(ring("Lan", time));
        grant(false, false);
        assertAlerts(false);
        // Swiped away by the owner, it does not come back with the next event of the same call.
        context.getSystemService(NotificationManager.class).cancelAll();
        send(Intent.ACTION_SCREEN_ON);
        assertEquals(0, cards());
        // Refused only at the unlock.
        show(new Packet("clear", "call", "", "", "", time + 1, null));
        grant(true, false);
        lock(true);
        ring("Lan", time + 2);
        assertEquals(0, cards());
        RefusingWindows.refused = CallerWay.OVERLAY.windowType;
        lock(false);
        send(Intent.ACTION_USER_PRESENT);
        assertAlerts(false);
    }

    @Test public void theCardGoesWhenTheNameCanBeDrawnAndComesBackSilently() throws Exception {
        grant(false, false);
        assertFalse(ring("Lan", time));
        assertAlerts(true);
        // An update of the card stays the same alert.
        assertFalse(ring("Lan", time + 1));
        assertAlerts(true);
        // Granted while locked: the card stays until the name is up.
        lock(true);
        grant(false, true);
        assertEquals(1, cards());
        lock(false);
        send(Intent.ACTION_USER_PRESENT);
        assertTrue(CallBanner.visible());
        assertEquals(0, cards());
        grant(false, false);
        assertAlerts(false);
        grant(true, false);
        assertEquals(CallerWay.OVERLAY, CallBanner.drawing());
        assertEquals(0, cards());
    }

    @Test public void aSecondCallTakesTheNameAndTheFirstGetsASilentCard() throws Exception {
        assertTrue(ring("Lan", time));
        show(new Packet("call", "second", "Zalo", "Minh Anh", "", time + 1, null));
        assertEquals(List.of("Minh Anh"), names());
        assertEquals(1, cards());
        assertAlerts(false);
        assertEquals(2, CallCard.active(context.getSystemService(NotificationManager.class), time + 2).size());
        show(new Packet("clear", "second", "", "", "", time + 2, null));
        show(new Packet("clear", "call", "", "", "", time + 2, null));
        assertEquals(0, cards());
    }

    @Test public void switchedOffNotificationsStillStopTheNameToo() throws Exception {
        shadowOf(context.getSystemService(NotificationManager.class)).setNotificationsEnabled(false);
        assertFalse(ring("Lan", time));
        assertFalse(CallBanner.waiting());
    }

    @Test public void aCallThatEndsBeforeItIsHandledLeavesNoCard() throws Exception {
        grant(false, false);
        WatchReceiver.show(context, node, call("Lan", time).encode());
        WatchReceiver.show(context, node, new Packet("clear", "call", "", "", "", time + 1, null).encode());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, cards());
        assertFalse(CallBanner.waiting());
    }

    private int cards() {
        return context.getSystemService(NotificationManager.class).getActiveNotifications().length;
    }

    private void assertAlerts(boolean alerts) {
        assertEquals(1, cards());
        assertEquals(alerts ? Notification.GROUP_ALERT_ALL : Notification.GROUP_ALERT_SUMMARY, card().getGroupAlertBehavior());
        assertTrue((card().flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0);
    }

    @Test public void aRepeatedCallChangesTheTextInPlace() throws Exception {
        assertTrue(ring("Lan", time));
        View banner = banners().get(0);
        assertTrue(ring("Minh Anh", time + 50));
        assertSame(banner, banners().get(0));
        assertEquals(1, banners().size());
        ArrayList<View> name = new ArrayList<>();
        banner.findViewsWithText(name, "Minh Anh", View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, name.size());
        // The repeat also moves the limit.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Packet.RING_TTL + 100));
        assertFalse(CallBanner.visible());
    }

    /** Only the overlay is covered by the lock screen. The other window must notice the lock itself. */
    @Test public void accessibilityBannerLeavesWhenTheWatchLocksWithTheScreenOn() throws Exception {
        grant(false, true);
        assertTrue(ring("Lan", time));
        lock(true);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
        assertFalse(CallBanner.visible());
        assertTrue(CallBanner.waiting());
    }

    @Test public void capStaysAboveTheLowerHalfAndInsideTheCircle() {
        assertTrue(CapStyle.HIGHEST < 50);
        Rect watch = new Rect(0, 0, 400, 400);
        assertEquals(384, CallerCap.width(watch, true, 200));
        assertEquals(304, CallerCap.width(watch, true, 40 + 40), 1);
        assertEquals(384, CallerCap.width(watch, false, 0));
        assertEquals(168, new CallerCap(context, watch, true, CapStyle.DEFAULT, CapParts.NONE).height);
    }

    @Test public void aTryFollowsTheRulesOfACallAndEndsByItself() {
        CapStyle style = new CapStyle(CapStyle.LOWEST, CapTheme.OCEAN);
        int messages = MessageInbox.conversations(System.currentTimeMillis()).size();
        for (boolean overlay : new boolean[]{true, false}) {
            grant(overlay, !overlay);
            assertEquals(CapStyle.SHOWN, CallBanner.tryOut(context, style));
            assertEquals(overlay ? CallerWay.OVERLAY : CallerWay.ACCESSIBILITY, CallBanner.drawing());
            assertEquals(1, banners().size());
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(CallBanner.TRY_TIME - 500));
            assertTrue(CallBanner.visible());
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            assertFalse(CallBanner.visible());
        }
        // Neither a card nor a message, and the stored look stays as the phone set it.
        assertEquals(0, context.getSystemService(NotificationManager.class).getActiveNotifications().length);
        assertEquals(messages, MessageInbox.conversations(System.currentTimeMillis()).size());
        assertEquals(CapStyle.DEFAULT, CapStyle.load(WatchReceiver.settings(context)));

        grant(false, false);
        assertEquals(CapStyle.NO_GRANT, CallBanner.tryOut(context, style));
        grant(true, false);
        lock(true);
        assertEquals(CapStyle.LOCKED, CallBanner.tryOut(context, style));
        lock(false);
        shadowOf(context.getSystemService(PowerManager.class)).turnScreenOn(false);
        assertEquals(CapStyle.ASLEEP, CallBanner.tryOut(context, style));
        shadowOf(context.getSystemService(PowerManager.class)).turnScreenOn(true);
        shadowOf(context.getSystemService(NotificationManager.class)).setNotificationsEnabled(false);
        assertEquals(CapStyle.MUTED, CallBanner.tryOut(context, style));
        shadowOf(context.getSystemService(NotificationManager.class)).setNotificationsEnabled(true);
        RefusingWindows.refused = CallerWay.OVERLAY.windowType;
        assertEquals(CapStyle.REFUSED, CallBanner.tryOut(context, style));
        assertFalse(CallBanner.waiting());
    }

    @Test public void lockingEndsATryForGood() {
        grant(false, true);
        assertEquals(CapStyle.SHOWN, CallBanner.tryOut(context, CapStyle.DEFAULT));
        lock(true);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
        assertFalse(CallBanner.waiting());
        assertEquals(List.of(), jobs());
        lock(false);
        CallBanner.grantsChanged();
        assertFalse(CallBanner.visible());
    }

    @Test public void aRealCallReplacesATryAtOnceAndIsNotReplacedByOne() throws Exception {
        assertEquals(CapStyle.SHOWN, CallBanner.tryOut(context, new CapStyle(CapStyle.HIGHEST, CapTheme.RIM)));
        assertTrue(ring("Lan", time));
        assertEquals(List.of("Lan"), names());
        assertEquals(Math.round(screenHeight() * .42f), ((CallerCap) banners().get(0)).height);
        assertEquals(CapStyle.RINGING, CallBanner.tryOut(context, CapStyle.DEFAULT));
        assertEquals(List.of("Lan"), names());
        // The end of the try must not end the call.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(CallBanner.TRY_TIME + 1_000));
        assertTrue(CallBanner.visible());
        show(new Packet("clear", "call", "", "", "", time + 1, null));

        // A call that cannot be named still ends the try, and keeps a new one away while its card is up.
        assertEquals(CapStyle.SHOWN, CallBanner.tryOut(context, CapStyle.DEFAULT));
        assertFalse(ring("", time + 2));
        assertEquals(CapStyle.RINGING, CallBanner.tryOut(context, CapStyle.DEFAULT));
    }

    @Test public void onlyAnotherCallerBringsAnotherPicture() throws Exception {
        install(new CapStyle(CapStyle.STANDARD, CapTheme.PICTURE));
        show(call("Lan", time).withAvatar(picture(Color.RED)));
        Drawable first = banners().get(0).getBackground();
        show(call("Lan", time + 1).withAvatar(picture(Color.RED)));
        assertSame(first, banners().get(0).getBackground());
        show(call("Lan", time + 2).withAvatar(picture(Color.BLUE)));
        assertSame(first, banners().get(0).getBackground());
        show(call("Minh Anh", time + 3).withAvatar(picture(Color.BLUE)));
        assertNotSame(first, banners().get(0).getBackground());
        assertEquals(1, banners().size());
    }

    private static byte[] picture(int color) {
        Bitmap bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes);
        return bytes.toByteArray();
    }

    @Test public void aLookWithMissingFilesNeverHidesTheName() throws Exception {
        CapStyle style = new CapStyle(CapStyle.STANDARD, CapTheme.CITY).withLetters(CapLetters.DEFAULT.with(CapLetters.Font.SCRIPT))
                .withFiles("A".repeat(22), "B".repeat(22));
        assertFalse(CapStore.install(context, style.encode(), name -> null));
        assertEquals("the owner asked to see the new look", CapStyle.NOT_YET, CallBanner.tryOut(context, style));
        assertTrue(ring("Lan", time));
        assertEquals(List.of("Lan"), names());
        show(new Packet("clear", "call", "", "", "", time + 1, null));
        // A look that is not installed is not replaced by the present one in a try-out.
        assertEquals(CapStyle.NOT_YET, CallBanner.tryOut(context, style.withFiles("C".repeat(22), "")));
    }

    @Test public void aNewLookWaitsForTheNextCall() throws Exception {
        assertTrue(ring("Lan", time));
        View banner = banners().get(0);
        install(new CapStyle(CapStyle.HIGHEST, CapTheme.SUNSET));
        assertTrue(ring("Lan", time + 1));
        assertSame(banner, banners().get(0));
        show(new Packet("clear", "call", "", "", "", time + 2, null));
        assertTrue(ring("Lan", time + 3));
        assertEquals(Math.round(screenHeight() * .46f), ((CallerCap) banners().get(0)).height);
    }

    private int screenHeight() {
        return context.getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds().height();
    }

    private static List<String> names() {
        return banners().stream().map(cap -> ((TextView) ((CallerCap) cap).getChildAt(1)).getText().toString()).toList();
    }

    @Test public void leavesWhenTheCallerHangsUpButNotForAnotherCall() throws Exception {
        assertTrue(ring("Lan", time));
        show(new Packet("clear", "other", "", "", "", time + 1, null));
        assertTrue(CallBanner.visible());
        show(new Packet("clear", "call", "", "", "", time + 1, null));
        assertFalse(CallBanner.visible());
    }

    @Test public void leavesWhenTheCallExpires() throws Exception {
        assertTrue(ring("Lan", time));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Packet.RING_TTL));
        assertFalse(CallBanner.visible());
        assertFalse(CallBanner.waiting());
    }

    @Test public void staysWhileACallRingsLongerThanThirtySeconds() throws Exception {
        assertTrue(ring("Lan", time));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(60));
        assertTrue(CallBanner.visible());
        assertNull(card());
        Notification card = CallBanner.held().card();
        long left = card.getTimeoutAfter();
        assertTrue(left > 60_000 && left <= Packet.RING_TTL);
        assertEquals(time + Packet.RING_TTL,
                shadowOf(card.actions[0].actionIntent).getSavedIntent().getLongExtra("expires", 0));
        show(new Packet("clear", "call", "", "", "", time + 1, null));
        assertFalse(CallBanner.visible());
        assertNull(card());
    }

    @Test public void appearsWhenTheWatchIsUnlockedDuringTheCall() throws Exception {
        lock(true);
        assertFalse(ring("Lan", time));
        assertEquals(1, jobs().size());
        send(Intent.ACTION_SCREEN_ON);
        assertFalse(CallBanner.visible());
        lock(false);
        send(Intent.ACTION_USER_PRESENT);
        assertTrue(CallBanner.visible());
    }

    @Test public void hidesTheNameWhenTheWatchLocksAgain() throws Exception {
        assertTrue(ring("Lan", time));
        // The screen goes off before the lock state changes.
        send(Intent.ACTION_SCREEN_OFF);
        assertFalse(CallBanner.visible());
        lock(true);
        send(Intent.ACTION_SCREEN_ON);
        assertFalse(CallBanner.visible());
        lock(false);
        send(Intent.ACTION_USER_PRESENT);
        assertTrue(CallBanner.visible());
        lock(true);
        send(Intent.ACTION_SCREEN_ON);
        assertFalse(CallBanner.visible());
    }

    @Test public void staysAwayWhenTheCallerHungUpBeforeTheUnlock() throws Exception {
        lock(true);
        assertFalse(ring("Lan", time));
        show(new Packet("clear", "call", "", "", "", time + 1, null));
        assertFalse(CallBanner.waiting());
        assertNull(card());
        lock(false);
        send(Intent.ACTION_USER_PRESENT);
        assertFalse(CallBanner.visible());
    }

    @Test public void staysAwayAfterTheBoundWhenTheClearWasLost() throws Exception {
        lock(true);
        // Rang for all but the last moment of the bound; the timer itself can be late after sleep.
        long started = System.currentTimeMillis() - Packet.RING_TTL + 200;
        CallBanner.show(context, node + ":call", node, call("Lan", started));
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(CallBanner.waiting());
        Thread.sleep(250);
        lock(false);
        send(Intent.ACTION_USER_PRESENT);
        assertFalse(CallBanner.visible());
        assertFalse(CallBanner.waiting());
    }

    @Test public void jobRunsOnlyWhileACallWaits() throws Exception {
        RingingJob service = Robolectric.setupService(RingingJob.class);
        assertFalse(service.onStartJob(null));
        lock(true);
        ring("Lan", time);
        assertTrue(service.onStartJob(null));
        show(new Packet("clear", "call", "", "", "", time + 1, null));
        assertFalse(service.onStartJob(null));
    }

    private void grant(boolean overlay, boolean on) {
        ShadowSettings.setCanDrawOverlays(overlay);
        boolean connected = CallerBannerService.connected != null;
        if (on && !connected) {
            service = Robolectric.setupService(CallerBannerService.class);
            service.onServiceConnected();
        } else if (!on && connected) {
            service.onUnbind(null);
        }
        CallBanner.grantsChanged();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static List<View> banners() {
        return WindowInspector.getGlobalWindowViews().stream().filter(CallerCap.class::isInstance).toList();
    }

    private static List<Integer> windows() {
        return banners().stream().map(view -> ((WindowManager.LayoutParams) view.getLayoutParams()).type).toList();
    }

    /** Refuses one window type, as Android does when a grant has just gone. */
    @Implements(className = "android.view.WindowManagerImpl", isInAndroidSdk = false)
    public static final class RefusingWindows extends ShadowWindowManagerImpl {
        static int refused;

        @Implementation public void addView(View view, ViewGroup.LayoutParams params) {
            if (refused == -1 || ((WindowManager.LayoutParams) params).type == refused) throw new WindowManager.BadTokenException("refused");
            super.addView(view, params);
        }
    }

    private void lock(boolean locked) {
        shadowOf(context.getSystemService(KeyguardManager.class)).setIsDeviceLocked(locked);
    }

    private void send(String action) {
        context.sendBroadcast(new Intent(action));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private List<JobInfo> jobs() {
        return context.getSystemService(JobScheduler.class).getAllPendingJobs();
    }

    private Notification card() {
        return shadowOf(context.getSystemService(NotificationManager.class))
                .getNotification(node + ":call", CallCard.CARD_ID);
    }

    @Test public void leavesWhenACallButtonIsPressed() throws Exception {
        assertTrue(ring("Lan", time));
        // An expired button takes no action, but the press still means the user has dealt with the call.
        Intent press = shadowOf(WatchReplyReceiver.callAction(context, node, call("Lan", time), Packet.DECLINE))
                .getSavedIntent().putExtra("expires", 1L);
        new WatchReplyReceiver().onReceive(context, press);
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(CallBanner.visible());
    }

    private Packet call(String caller, long at) {
        return new Packet("call", "call", "Messenger", caller, "", at, null, "", "", UUID.randomUUID().toString());
    }

    private boolean ring(String caller, long at) throws Exception {
        show(call(caller, at));
        return CallBanner.visible();
    }

    private void show(Packet packet) throws Exception {
        WatchReceiver.show(context, node, packet.encode());
        shadowOf(Looper.getMainLooper()).idle();
    }
}
