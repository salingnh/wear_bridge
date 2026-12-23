package vn.nam.wearbridge;

import android.os.SystemClock;
import io.github.muntashirakon.adb.AdbConnection;
import io.github.muntashirakon.adb.AdbPairingRequiredException;
import io.github.muntashirakon.adb.AdbStream;
import io.github.muntashirakon.adb.PairingConnectionCtx;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Date;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;
import javax.net.ssl.SSLException;
import org.bouncycastle.asn1.ASN1EncodableVector;
import org.bouncycastle.asn1.ASN1Integer;
import org.bouncycastle.asn1.DERBitString;
import org.bouncycastle.asn1.DERNull;
import org.bouncycastle.asn1.DERSequence;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.AlgorithmIdentifier;
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo;
import org.bouncycastle.asn1.x509.TBSCertificate;
import org.bouncycastle.asn1.x509.Time;
import org.bouncycastle.asn1.x509.V3TBSCertificateGenerator;

/**
 * WatchGrant over libadb-android. The key is made here, stays in memory and goes with the process.
 * There is one for the process, because the library keeps the first one it gets.
 */
final class AdbLink implements WatchGrant.Link {
    /** The watch lists the phone under this name. It cuts a name at the first space. */
    private static final String NAME = "WearBridge";
    private static final int REACH = 5_000, TALK = 15_000, ANSWER = 8_000, QUIET = 400, LONGEST_ANSWER = 8_192;
    /** Tells whether an address is in the Wi-Fi network of the phone. */
    private final Predicate<Endpoint> sameNetwork;
    private static KeyPair key;
    private static Certificate certificate;

    AdbLink(Predicate<Endpoint> sameNetwork) {
        this.sameNetwork = sameNetwork;
    }

    @Override public void pair(Endpoint watch, String code) throws WatchGrant.Failure {
        reach(watch, WatchGrant.Result.PAIRING_CLOSED);
        PairingConnectionCtx[] pairing = new PairingConnectionCtx[1];
        try {
            identity();
            within(TALK, () -> {
                pairing[0] = new PairingConnectionCtx(watch.host(), watch.port(), code.getBytes(StandardCharsets.US_ASCII),
                        key.getPrivate(), certificate, NAME);
                pairing[0].start();
                return null;
            });
        } catch (TimeoutException silent) {
            throw new WatchGrant.Failure(WatchGrant.Result.LOST);
        } catch (SSLException notPairing) {
            throw new WatchGrant.Failure(WatchGrant.Result.PAIRING_CLOSED);
        } catch (IOException disagreement) {
            // The watch hangs up when the code does not fit.
            throw new WatchGrant.Failure(WatchGrant.Result.WRONG_CODE);
        } catch (Exception broken) {
            throw new WatchGrant.Failure(WatchGrant.Result.LOST);
        } finally {
            try {
                if (pairing[0] != null) pairing[0].close();
            } catch (RuntimeException neverOpened) {
                // The library closes streams that an early failure never made.
            }
        }
    }

    @Override public WatchGrant.Shell connect(Endpoint watch) throws WatchGrant.Failure {
        reach(watch, WatchGrant.Result.CONNECT_REFUSED);
        AdbConnection[] opened = new AdbConnection[1];
        try {
            identity();
            within(TALK, () -> {
                opened[0] = new AdbConnection.Builder(watch.host(), watch.port()).setPrivateKey(key.getPrivate())
                        .setCertificate(certificate).setDeviceName(NAME).build();
                if (!opened[0].connect(TALK, TimeUnit.MILLISECONDS, true)) throw new TimeoutException();
                return null;
            });
            return new Shell(opened[0]);
        } catch (TimeoutException silent) {
            close(opened[0]);
            throw new WatchGrant.Failure(WatchGrant.Result.LOST);
        } catch (AdbPairingRequiredException | IOException unknownKey) {
            close(opened[0]);
            throw new WatchGrant.Failure(WatchGrant.Result.NOT_PAIRED);
        } catch (Exception broken) {
            close(opened[0]);
            throw new WatchGrant.Failure(WatchGrant.Result.LOST);
        }
    }

    private static final class Shell implements WatchGrant.Shell {
        private final AdbConnection connection;

        Shell(AdbConnection connection) {
            this.connection = connection;
        }

        @Override public String run(WatchGrant.Command command) throws IOException {
            try {
                return within(ANSWER, () -> answer(connection.open("shell:" + command.line)));
            } catch (IOException dropped) {
                throw dropped;
            } catch (Exception silent) {
                throw new IOException(silent);
            }
        }

        /**
         * Reads only what has arrived. AdbStream.read waits forever when the watch closed the stream before its last
         * data was read, so whole lines followed by a silence count as the end too.
         */
        private String answer(AdbStream stream) throws IOException, InterruptedException {
            ByteArrayOutputStream answer = new ByteArrayOutputStream();
            long quietSince = SystemClock.elapsedRealtime();
            while (answer.size() < LONGEST_ANSWER) {
                int waiting;
                try {
                    waiting = stream.available();
                } catch (IOException closed) {
                    break;
                }
                if (waiting > 0) {
                    byte[] part = new byte[waiting];
                    answer.write(part, 0, Math.max(0, stream.read(part, 0, waiting)));
                    quietSince = SystemClock.elapsedRealtime();
                } else if (answer.toString().endsWith("\n") && SystemClock.elapsedRealtime() - quietSince > QUIET) {
                    break;
                } else {
                    Thread.sleep(20);
                }
            }
            // A lost connection ends every stream. Its half answer must not be taken for a whole one.
            if (!connection.isConnectionEstablished()) throw new IOException("Connection lost");
            return answer.toString();
        }

        @Override public void close() {
            AdbLink.close(connection);
        }
    }

    private static void close(AdbConnection connection) {
        if (connection == null) return;
        // Waits for the reader of the connection, which can take a moment.
        Thread closer = new Thread(() -> {
            try {
                connection.close();
            } catch (IOException | RuntimeException alreadyGone) {
                // Nothing left to close.
            }
        });
        closer.setDaemon(true);
        closer.start();
    }

    /** The library waits without a limit for a device that does not answer. */
    private void reach(Endpoint watch, WatchGrant.Result refused) throws WatchGrant.Failure {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(watch.host(), watch.port()), REACH);
        } catch (IOException unreachable) {
            boolean closed = !(unreachable instanceof SocketTimeoutException)
                    && String.valueOf(unreachable.getMessage()).contains("ECONNREFUSED");
            throw new WatchGrant.Failure(closed ? refused : sameNetwork.test(watch)
                    ? WatchGrant.Result.ASLEEP : WatchGrant.Result.OTHER_NETWORK);
        }
    }

    private static <T> T within(int millis, Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        Thread worker = new Thread(task, "adb");
        worker.setDaemon(true);
        worker.start();
        try {
            return task.get(millis, TimeUnit.MILLISECONDS);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof Exception cause) throw cause;
            throw new IOException(failed.getCause());
        } finally {
            worker.interrupt();
        }
    }

    private static synchronized void identity() throws GeneralSecurityException, IOException {
        if (key != null) return;
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2_048);
        KeyPair made = generator.generateKeyPair();
        certificate = certificate(made, System.currentTimeMillis());
        key = made;
    }

    /** Signed by its own key. The watch only compares the public key with the one from the pairing. */
    static Certificate certificate(KeyPair pair, long now) throws GeneralSecurityException, IOException {
        long day = TimeUnit.DAYS.toMillis(1);
        AlgorithmIdentifier algorithm = new AlgorithmIdentifier(PKCSObjectIdentifiers.sha256WithRSAEncryption, DERNull.INSTANCE);
        X500Name name = new X500Name("CN=Wear Bridge");
        V3TBSCertificateGenerator content = new V3TBSCertificateGenerator();
        content.setSerialNumber(new ASN1Integer(BigInteger.ONE));
        content.setSignature(algorithm);
        content.setIssuer(name);
        content.setSubject(name);
        // The clocks of the two devices may differ.
        content.setStartDate(new Time(new Date(now - day)));
        content.setEndDate(new Time(new Date(now + day)));
        content.setSubjectPublicKeyInfo(SubjectPublicKeyInfo.getInstance(pair.getPublic().getEncoded()));
        TBSCertificate unsigned = content.generateTBSCertificate();
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(pair.getPrivate());
        signature.update(unsigned.getEncoded("DER"));
        ASN1EncodableVector parts = new ASN1EncodableVector();
        parts.add(unsigned);
        parts.add(algorithm);
        parts.add(new DERBitString(signature.sign()));
        return CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(new DERSequence(parts).getEncoded("DER")));
    }
}
