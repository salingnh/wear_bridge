package vn.nam.wearbridge;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Handler;
import android.os.Looper;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Collections;

/** The Wi-Fi network of the phone. While it is there, this process uses nothing else, not even a VPN or mobile data. */
final class HomeWifi extends ConnectivityManager.NetworkCallback {
    private final ConnectivityManager manager;
    private final Runnable changed;
    private Network network;
    private volatile LinkProperties properties;
    private boolean listening;

    HomeWifi(Context context, Runnable changed) {
        manager = context.getSystemService(ConnectivityManager.class);
        this.changed = changed;
    }

    void start() {
        if (listening) return;
        listening = true;
        // Without the capabilities a request asks for by default, a Wi-Fi without internet counts too.
        manager.registerNetworkCallback(new NetworkRequest.Builder().clearCapabilities()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(), this, new Handler(Looper.getMainLooper()));
    }

    void stop() {
        if (!listening) return;
        listening = false;
        manager.unregisterNetworkCallback(this);
        onLost(network);
    }

    @Override public void onLinkPropertiesChanged(Network current, LinkProperties now) {
        network = current;
        properties = now;
        manager.bindProcessToNetwork(current);
        changed.run();
    }

    @Override public void onLost(Network lost) {
        if (lost == null || !lost.equals(network)) return;
        network = null;
        properties = null;
        manager.bindProcessToNetwork(null);
        changed.run();
    }

    boolean connected() {
        return properties != null;
    }

    /** Whether the phone reaches the address without a router in between. */
    boolean holds(Endpoint device) {
        LinkProperties now = properties;
        if (now == null) return false;
        for (LinkAddress own : now.getLinkAddresses()) if (device.in(own.getAddress(), own.getPrefixLength())) return true;
        return false;
    }

    /** Whether the address belongs to this phone, on any of its networks. */
    static boolean isThisPhone(String host) {
        try {
            for (NetworkInterface part : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (Collections.list(part.getInetAddresses()).stream().anyMatch(own -> host.equals(own.getHostAddress()))) return true;
            }
        } catch (SocketException | NullPointerException noNetwork) {
            // Then no connection can be made either.
        }
        return false;
    }
}
