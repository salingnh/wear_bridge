package vn.nam.wearbridge;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/** What the screen keeps while it is rebuilt, and the way from its button to WatchGrant. All on the main thread. */
final class GrantFlow {
    /** Tests put a watch of their own here. */
    static Function<Predicate<Endpoint>, WatchGrant.Link> links = AdbLink::new;
    /** How long the watch may take to announce the port of the second connection. */
    static int patience = 6_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final WatchGrant grant;
    final HomeWifi wifi;
    final WatchFinder finder;
    /** Redraws the screen that is open now. */
    private Runnable screen = () -> {};

    /** The device whose address is in use. Stays when its pairing page closes. */
    Endpoint chosen;
    /** Whether the user chose it. A device that was alone in the list does not stay chosen when others appear. */
    private boolean picked;
    boolean byHand, askPort;
    String address = "", code = "", port = "";
    WatchGrant.Step step;
    WatchGrant.Result result;

    GrantFlow(Context context) {
        Runnable changed = () -> main.post(() -> screen.run());
        wifi = new HomeWifi(context, changed);
        finder = new WatchFinder(context, HomeWifi::isThisPhone, changed);
        grant = new WatchGrant(links.apply(wifi::holds));
    }

    void show(Runnable screen) {
        this.screen = screen;
        wifi.start();
        finder.start();
    }

    void hide() {
        screen = () -> {};
        // A run that is under way needs both.
        if (busy()) return;
        finder.stop();
        wifi.stop();
    }

    boolean busy() {
        return step != null;
    }

    boolean paired() {
        return chosen != null && grant.pairedWith(chosen.host());
    }

    /** Devices with an open pairing page. A single one needs no choice. */
    List<Endpoint> devices() {
        List<Endpoint> devices = finder.pairing();
        if (!busy() && !paired() && !byHand) {
            if (devices.size() == 1) chosen = devices.get(0);
            else if (!picked || !devices.contains(chosen)) forget();
        }
        return devices;
    }

    void pick(Endpoint device) {
        chosen = device;
        picked = true;
    }

    /** Back to the choice of a device, which then needs a new code. */
    void forget() {
        chosen = null;
        picked = askPort = false;
        port = "";
        grant.forget();
    }

    void start() {
        if (busy()) return;
        List<Endpoint> devices = devices();
        WatchGrant.Result problem = null;
        int typed = 0;
        if (!wifi.connected()) problem = WatchGrant.Result.NO_WIFI;
        else if (!paired()) {
            if (byHand) chosen = Endpoint.parse(address);
            if (chosen == null) {
                problem = byHand ? WatchGrant.Result.BAD_ADDRESS
                        : devices.isEmpty() ? WatchGrant.Result.NO_DEVICE : WatchGrant.Result.CHOOSE;
            } else if (HomeWifi.isThisPhone(chosen.host())) problem = WatchGrant.Result.THIS_PHONE;
        }
        if (problem == null && askPort && !port.isBlank()) {
            typed = connectPort(port, chosen.host());
            if (typed == 0) problem = WatchGrant.Result.BAD_PORT;
        }
        result = problem;
        if (problem == null) run(chosen, code.trim(), typed);
        screen.run();
    }

    /** The port alone, or the whole address of the same device. 0 when it is neither. */
    static int connectPort(String text, String host) {
        Endpoint whole = Endpoint.parse(text);
        return whole == null ? Endpoint.port(text) : whole.host().equals(host) ? whole.port() : 0;
    }

    private void run(Endpoint watch, String code, int typed) {
        step = WatchGrant.Step.CONNECTING;
        new Thread(() -> {
            WatchGrant.Result end = grant.run(watch, code, host -> typed != 0 ? typed : announced(host),
                    next -> main.post(() -> {
                        step = next;
                        screen.run();
                    }));
            main.post(() -> {
                step = null;
                result = end;
                // The code works once, whatever came of it.
                if (end != WatchGrant.Result.BAD_CODE) this.code = "";
                askPort |= end == WatchGrant.Result.NEED_PORT || end == WatchGrant.Result.CONNECT_REFUSED;
                if (end == WatchGrant.Result.NOT_WATCH) forget();
                if (!paired()) askPort = false;
                screen.run();
            });
        }, "grant").start();
    }

    private int announced(String host) {
        for (long end = SystemClock.elapsedRealtime() + patience; ; SystemClock.sleep(250)) {
            int port = finder.connectPort(host);
            if (port != 0 || SystemClock.elapsedRealtime() >= end) return port;
        }
    }
}
