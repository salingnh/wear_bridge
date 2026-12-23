package vn.nam.wearbridge;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.net.InetAddress;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Finds devices with Wireless debugging in the network. It only listens, and only while the screen is open. */
final class WatchFinder {
    static final String PAIRING = "_adb-tls-pairing._tcp", CONNECT = "_adb-tls-connect._tcp";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final NsdManager manager;
    private final Predicate<String> own;
    private final Runnable changed;
    private final List<Search> searches = new ArrayList<>();
    /** Android resolves one service at a time. */
    private final ArrayDeque<NsdServiceInfo> waiting = new ArrayDeque<>();
    private final Map<String, Endpoint> found = new LinkedHashMap<>();
    private boolean resolving;

    WatchFinder(Context context, Predicate<String> own, Runnable changed) {
        manager = context.getSystemService(NsdManager.class);
        this.own = own;
        this.changed = changed;
    }

    void start() {
        if (!searches.isEmpty()) return;
        for (String type : new String[]{PAIRING, CONNECT}) {
            Search search = new Search();
            searches.add(search);
            manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, search);
        }
    }

    void stop() {
        for (Search search : searches) {
            search.stopped = true;
            try {
                manager.stopServiceDiscovery(search);
            } catch (IllegalArgumentException neverStarted) {
                // Android refused this search before.
            }
        }
        searches.clear();
        waiting.clear();
        found.clear();
    }

    /** Devices whose pairing page is open. */
    List<Endpoint> pairing() {
        return of(PAIRING);
    }

    /** The port for the connection after pairing, or 0. */
    int connectPort(String host) {
        return of(CONNECT).stream().filter(entry -> entry.host().equals(host)).mapToInt(Endpoint::port).findFirst().orElse(0);
    }

    private List<Endpoint> of(String type) {
        List<Endpoint> all = new ArrayList<>();
        synchronized (found) {
            found.forEach((name, entry) -> {
                if (name.startsWith(type) && !all.contains(entry)) all.add(entry);
            });
        }
        return all;
    }

    /** Services come with or without dots around their type. */
    private static String key(NsdServiceInfo service) {
        return (service.getServiceType().contains("pairing") ? PAIRING : CONNECT) + "/" + service.getServiceName();
    }

    void put(String key, Endpoint entry) {
        synchronized (found) {
            if (entry == null) found.remove(key);
            else found.put(key, entry);
        }
        changed.run();
    }

    private void resolveNext() {
        if (resolving || waiting.isEmpty()) return;
        NsdServiceInfo next = waiting.poll();
        resolving = true;
        String key = key(next);
        manager.resolveService(next, new NsdManager.ResolveListener() {
            @Override public void onServiceResolved(NsdServiceInfo service) {
                main.post(() -> done(endpoint(service)));
            }

            @Override public void onResolveFailed(NsdServiceInfo service, int error) {
                main.post(() -> done(null));
            }

            private void done(Endpoint entry) {
                resolving = false;
                if (searches.isEmpty()) return;
                if (entry != null) put(key, entry);
                resolveNext();
            }
        });
    }

    private Endpoint endpoint(NsdServiceInfo service) {
        List<InetAddress> addresses = Build.VERSION.SDK_INT >= 34 ? service.getHostAddresses()
                : service.getHost() == null ? List.of() : List.of(service.getHost());
        for (InetAddress address : addresses) {
            String host = address.getHostAddress();
            // The phone itself can have Wireless debugging on. It is never offered.
            if (Endpoint.isLocal(host) && !own.test(host) && service.getPort() > 0) return new Endpoint(host, service.getPort());
        }
        return null;
    }

    private final class Search implements NsdManager.DiscoveryListener {
        boolean stopped;

        @Override public void onServiceFound(NsdServiceInfo service) {
            main.post(() -> {
                if (stopped) return;
                waiting.add(service);
                resolveNext();
            });
        }

        @Override public void onServiceLost(NsdServiceInfo service) {
            main.post(() -> {
                if (!stopped) put(key(service), null);
            });
        }

        @Override public void onDiscoveryStarted(String type) {}
        @Override public void onDiscoveryStopped(String type) {}
        @Override public void onStartDiscoveryFailed(String type, int error) {}
        @Override public void onStopDiscoveryFailed(String type, int error) {}
    }
}
