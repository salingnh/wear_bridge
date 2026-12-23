package vn.nam.wearbridge;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import java.time.Duration;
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
import org.robolectric.shadows.ShadowSettings;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public final class CallBannerTest {
    private final String node = UUID.randomUUID().toString();
    private final long time = System.currentTimeMillis() - 100;
    private Context context;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        shadowOf(context.getSystemService(NotificationManager.class)).setNotificationsEnabled(true);
        ShadowSettings.setCanDrawOverlays(true);
    }

    @After public void removeBanner() {
        CallBanner.hide(node + ":call");
        shadowOf(Looper.getMainLooper()).idle();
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
        Notification card = card();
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
        CallBanner.show(context, node + ":call", call("Lan", started));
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
