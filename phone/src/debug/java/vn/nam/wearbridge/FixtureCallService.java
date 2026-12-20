package vn.nam.wearbridge;

import android.app.Service;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

public final class FixtureCallService extends Service {
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable end = () -> stopSelf();

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(NotificationFixture.CALL, NotificationFixture.incomingCall(this));
        timer.removeCallbacks(end);
        timer.postDelayed(end, Packet.CALL_TTL);
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onDestroy() {
        timer.removeCallbacks(end);
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
