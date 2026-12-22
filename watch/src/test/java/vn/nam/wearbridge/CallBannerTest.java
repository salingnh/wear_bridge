package vn.nam.wearbridge;

import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import java.time.Duration;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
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
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Packet.CALL_TTL));
        assertFalse(CallBanner.visible());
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
