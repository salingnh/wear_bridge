package vn.nam.wearbridge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import vn.nam.wearbridge.WatchGrant.Command;
import vn.nam.wearbridge.WatchGrant.Failure;
import vn.nam.wearbridge.WatchGrant.Result;

public class WatchGrantTest {
    private static final Endpoint PAIRING = new Endpoint("192.168.1.20", 37123);
    private static final String CODE = "123456";

    /** A watch that keeps a record of all it is asked. */
    static final class FakeWatch implements WatchGrant.Link {
        final List<String> log = new ArrayList<>();
        String feature = "true\n", path = "package:/data/app/base.apk\n";
        boolean allowed, stubborn, dropAfterAllow;
        Result pairingFails, connectFails;
        int drops;

        @Override public void pair(Endpoint watch, String code) throws Failure {
            log.add("pair " + watch.port() + " " + code);
            if (pairingFails != null) throw new Failure(pairingFails);
        }

        @Override public WatchGrant.Shell connect(Endpoint watch) throws Failure {
            log.add("connect " + watch.host() + ":" + watch.port());
            if (connectFails != null) throw new Failure(connectFails);
            return new WatchGrant.Shell() {
                @Override public String run(Command command) throws IOException {
                    log.add(command.name());
                    if (drops-- > 0) throw new IOException("dropped");
                    return switch (command) {
                        case IS_WATCH -> feature;
                        case IS_INSTALLED -> path;
                        case READ -> allowed ? "SYSTEM_ALERT_WINDOW: allow; time=+2m ago\n" : "SYSTEM_ALERT_WINDOW: ignore\n";
                        case ALLOW -> {
                            allowed = !stubborn;
                            if (dropAfterAllow) throw new IOException("dropped");
                            yield "";
                        }
                    };
                }

                @Override public void close() {
                    log.add("close");
                }
            };
        }
    }

    private final FakeWatch watch = new FakeWatch();
    private final WatchGrant grant = new WatchGrant(watch);

    private Result run(String code, int port) {
        return grant.run(PAIRING, code, host -> port, step -> {});
    }

    @Test public void theCommandsAreExactlyThese() {
        assertEquals(4, Command.values().length);
        assertEquals("pm has-feature android.hardware.type.watch", Command.IS_WATCH.line);
        assertEquals("pm path vn.nam.wearbridge", Command.IS_INSTALLED.line);
        assertEquals("appops get vn.nam.wearbridge SYSTEM_ALERT_WINDOW", Command.READ.line);
        assertEquals("appops set vn.nam.wearbridge SYSTEM_ALERT_WINDOW allow", Command.ALLOW.line);
    }

    @Test public void itPairsChecksAllowsReadsBackAndDisconnects() {
        assertEquals(Result.DONE, run(CODE, 41234));
        assertEquals(List.of("pair 37123 123456", "connect 192.168.1.20:41234", "IS_WATCH", "IS_INSTALLED", "READ", "ALLOW", "READ", "close"), watch.log);
    }

    @Test public void nothingIsChangedOnAnythingButAWatchWithWearBridgeThatNeedsIt() {
        watch.feature = "false\n";
        assertEquals(Result.NOT_WATCH, run(CODE, 41234));
        watch.feature = "sh: pm: true not found\n";
        assertEquals(Result.NOT_WATCH, run(CODE, 41234));
        watch.feature = "true\n";
        watch.path = "";
        assertEquals(Result.NOT_INSTALLED, run(CODE, 41234));
        watch.path = "package:/data/app/base.apk\n";
        watch.allowed = true;
        assertEquals(Result.ALREADY_ON, run(CODE, 41234));
        assertFalse(watch.log.contains("ALLOW"));
        assertEquals(4, watch.log.stream().filter("close"::equals).count());
    }

    @Test public void aWatchThatKeepsThePermissionOffIsReportedAsRefused() {
        watch.stubborn = true;
        assertEquals(Result.REFUSED, run(CODE, 41234));
    }

    @Test public void aCodeOfAnotherShapeIsNeverSent() {
        for (String code : new String[]{"", "12345", "1234567", "12345a", "12 456", "１２３４５６"}) assertEquals(Result.BAD_CODE, run(code, 41234));
        assertTrue(watch.log.isEmpty());
    }

    @Test public void aWrongCodeEndsBeforeTheConnection() {
        watch.pairingFails = Result.WRONG_CODE;
        assertEquals(Result.WRONG_CODE, run(CODE, 41234));
        assertEquals(1, watch.log.size());
        assertFalse(grant.pairedWith(PAIRING.host()));
    }

    @Test public void aSecondAttemptNeedsNoSecondCode() {
        assertEquals(Result.NEED_PORT, run(CODE, 0));
        assertTrue(grant.pairedWith(PAIRING.host()));
        assertEquals(Result.DONE, run("", 41234));
        assertEquals(1, watch.log.stream().filter(entry -> entry.startsWith("pair")).count());
    }

    @Test public void aWatchThatForgotThePhoneAsksForANewCode() {
        watch.connectFails = Result.NOT_PAIRED;
        assertEquals(Result.NOT_PAIRED, run(CODE, 41234));
        assertFalse(grant.pairedWith(PAIRING.host()));
        assertEquals(Result.BAD_CODE, run("", 41234));
    }

    @Test public void aDroppedConnectionIsTriedOnceMore() {
        watch.drops = 1;
        assertEquals(Result.DONE, run(CODE, 41234));
        watch.allowed = false;
        watch.drops = 2;
        assertEquals(Result.LOST, run(CODE, 41234));
        assertFalse(watch.allowed);
    }

    @Test public void aLostAnswerToTheChangeStillCountsAsDone() {
        watch.dropAfterAllow = true;
        assertEquals(Result.DONE, run(CODE, 41234));
    }

    @Test public void onlyTheExactAnswerCountsAsAllowed() {
        assertTrue(WatchGrant.isAllowed("Uid mode: SYSTEM_ALERT_WINDOW: ignore\nSYSTEM_ALERT_WINDOW: allow\n"));
        assertTrue(WatchGrant.isAllowed("SYSTEM_ALERT_WINDOW: allow; rejectTime=+3s ago"));
        for (String answer : new String[]{"", "No operations.", "SYSTEM_ALERT_WINDOW: ignore", "SYSTEM_ALERT_WINDOW: default; allow",
                "SYSTEM_ALERT_WINDOW: allowed", "Uid mode: SYSTEM_ALERT_WINDOW: allow"}) assertFalse(answer, WatchGrant.isAllowed(answer));
    }

    @Test public void onlyLocalAddressesWithAPortAreAccepted() throws Exception {
        assertEquals(PAIRING, Endpoint.parse(" 192.168.1.20:37123 "));
        for (String good : new String[]{"10.0.2.2:1", "172.16.0.1:65535", "172.31.255.255:5555", "169.254.3.4:40000"}) assertEquals(good, good, Endpoint.parse(good).host() + ":" + Endpoint.parse(good).port());
        for (String bad : new String[]{"", "192.168.1.20", "192.168.1.20:", "192.168.1.20:0", "192.168.1.20:65536", "192.168.1.256:5555", "192.168.1:5555",
                "8.8.8.8:5555", "172.32.0.1:5555", "127.0.0.1:5555", "0.0.0.0:5555", "255.255.255.255:5555", "localhost:5555", "watch.local:5555", "[fe80::1]:5555",
                "192.168.01.20:5555", "192.168.1.20:5555;reboot", "192.168.1.20:5555:1", "192.168.1.20:-1"}) assertNull(bad, Endpoint.parse(bad));
        assertTrue(PAIRING.in(InetAddress.getByName("192.168.1.7"), 24));
        assertFalse(PAIRING.in(InetAddress.getByName("192.168.2.7"), 24));
        assertTrue(PAIRING.in(InetAddress.getByName("192.168.2.7"), 22));
        assertFalse(PAIRING.in(InetAddress.getByName("fe80::1"), 64));
    }

    @Test public void theConnectPortCanBeTypedAloneOrWithTheSameAddress() {
        assertEquals(41234, GrantFlow.connectPort("41234", PAIRING.host()));
        assertEquals(41234, GrantFlow.connectPort("192.168.1.20:41234", PAIRING.host()));
        assertEquals(0, GrantFlow.connectPort("192.168.1.21:41234", PAIRING.host()));
        assertEquals(0, GrantFlow.connectPort("41234;id", PAIRING.host()));
    }

    @Test public void theCertificateCarriesTheKeyAndLastsTwoDays() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        X509Certificate certificate = (X509Certificate) AdbLink.certificate(pair, System.currentTimeMillis());
        certificate.verify(pair.getPublic());
        certificate.checkValidity();
        assertEquals(pair.getPublic(), certificate.getPublicKey());
        assertEquals(172_800_000L, certificate.getNotAfter().getTime() - certificate.getNotBefore().getTime());
    }
}
