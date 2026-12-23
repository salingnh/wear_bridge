package vn.nam.wearbridge;

import java.net.InetAddress;
import java.net.UnknownHostException;

/** Address and port of a device in the home network. Names and public addresses are not accepted, so nothing leaves it. */
record Endpoint(String host, int port) {
    Endpoint {
        if (!isLocal(host) || !isPort(port)) throw new IllegalArgumentException("Not a local address");
    }

    /** Reads what the watch shows, such as 192.168.1.20:37123. Null when it is anything else. */
    static Endpoint parse(String text) {
        String[] parts = text.trim().split(":", -1);
        if (parts.length != 2 || !isLocal(parts[0]) || port(parts[1]) == 0) return null;
        return new Endpoint(parts[0], port(parts[1]));
    }

    /** 0 when the text is not a port. */
    static int port(String text) {
        String digits = text.trim();
        if (!digits.matches("[0-9]{1,5}")) return 0;
        int port = Integer.parseInt(digits);
        return isPort(port) ? port : 0;
    }

    private static boolean isPort(int port) {
        return port > 0 && port <= 65_535;
    }

    /** A plain IPv4 address from one of the ranges for private networks. */
    static boolean isLocal(String host) {
        if (host == null || !host.matches("(0|[1-9][0-9]{0,2})(\\.(0|[1-9][0-9]{0,2})){3}")) return false;
        int[] parts = new int[4];
        String[] texts = host.split("\\.");
        for (int i = 0; i < 4; i++) {
            parts[i] = Integer.parseInt(texts[i]);
            if (parts[i] > 255) return false;
        }
        return parts[0] == 10 || parts[0] == 172 && parts[1] >= 16 && parts[1] < 32
                || parts[0] == 192 && parts[1] == 168 || parts[0] == 169 && parts[1] == 254;
    }

    /** Whether the address lies in the network of the given own address. */
    boolean in(InetAddress own, int prefix) {
        try {
            byte[] mine = own.getAddress(), other = InetAddress.getByName(host).getAddress();
            if (mine.length != other.length) return false;
            for (int bit = 0; bit < prefix; bit++) {
                if (((mine[bit / 8] ^ other[bit / 8]) & 0x80 >> bit % 8) != 0) return false;
            }
            return true;
        } catch (UnknownHostException impossible) {
            return false;
        }
    }
}
