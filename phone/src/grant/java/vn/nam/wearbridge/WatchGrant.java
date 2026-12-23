package vn.nam.wearbridge;

import java.io.Closeable;
import java.io.IOException;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/**
 * Switches the overlay of Wear Bridge on the watch on: pair, connect, check the device, allow, read back, disconnect.
 * Knows nothing of the ADB library or the screen.
 */
final class WatchGrant {
    /** Everything this app can ever run on another device. */
    enum Command {
        IS_WATCH("pm has-feature android.hardware.type.watch"),
        IS_INSTALLED("pm path vn.nam.wearbridge"),
        READ("appops get vn.nam.wearbridge SYSTEM_ALERT_WINDOW"),
        ALLOW(CallerGuideActivity.COMMAND);

        final String line;
        Command(String line) { this.line = line; }
    }

    enum Step { PAIRING, SEARCHING, CONNECTING, CHECKING, ALLOWING }

    enum Result {
        DONE, ALREADY_ON,
        /** Before anything is sent. */
        NO_WIFI, NO_DEVICE, CHOOSE, BAD_ADDRESS, BAD_CODE, BAD_PORT, THIS_PHONE,
        /** On the way to the watch. */
        OTHER_NETWORK, ASLEEP, PAIRING_CLOSED, WRONG_CODE, NEED_PORT, CONNECT_REFUSED, NOT_PAIRED, LOST,
        /** The watch answered. Nothing was changed. */
        NOT_WATCH, NOT_INSTALLED, REFUSED;

        boolean on() { return this == DONE || this == ALREADY_ON; }
    }

    static final class Failure extends Exception {
        final Result result;
        Failure(Result result) {
            super(result.name());
            this.result = result;
        }
    }

    interface Link {
        void pair(Endpoint watch, String code) throws Failure;

        Shell connect(Endpoint watch) throws Failure;
    }

    interface Shell extends Closeable {
        String run(Command command) throws IOException;

        @Override void close();
    }

    private final Link link;
    /** The device that knows our key. A second attempt with it needs no new code. */
    private String paired;
    /** Whether the one change was asked for, also when the answer got lost. */
    private boolean asked;

    WatchGrant(Link link) {
        this.link = link;
    }

    boolean pairedWith(String host) {
        return paired != null && paired.equals(host);
    }

    void forget() {
        paired = null;
    }

    static boolean isCode(String code) {
        return code.matches("[0-9]{6}");
    }

    /**
     * Takes seconds. The port of the second connection differs from the one for pairing and is asked for when needed.
     *
     * @param port the port that connects to this host, or 0 when it is not known
     */
    Result run(Endpoint pairing, String code, ToIntFunction<String> port, Consumer<Step> progress) {
        asked = false;
        try {
            if (!pairedWith(pairing.host())) {
                if (!isCode(code)) return Result.BAD_CODE;
                progress.accept(Step.PAIRING);
                link.pair(pairing, code);
                paired = pairing.host();
            }
            progress.accept(Step.SEARCHING);
            int found = port.applyAsInt(pairing.host());
            if (found == 0) return Result.NEED_PORT;
            Endpoint watch = new Endpoint(pairing.host(), found);
            try {
                return allow(watch, progress);
            } catch (IOException dropped) {
                // Every command can be repeated without harm.
                return allow(watch, progress);
            }
        } catch (Failure failure) {
            if (failure.result == Result.NOT_PAIRED) paired = null;
            return failure.result;
        } catch (IOException dropped) {
            return Result.LOST;
        }
    }

    private Result allow(Endpoint watch, Consumer<Step> progress) throws Failure, IOException {
        progress.accept(Step.CONNECTING);
        try (Shell shell = link.connect(watch)) {
            progress.accept(Step.CHECKING);
            if (!shell.run(Command.IS_WATCH).trim().equals("true")) return Result.NOT_WATCH;
            if (!shell.run(Command.IS_INSTALLED).trim().startsWith("package:")) return Result.NOT_INSTALLED;
            if (isAllowed(shell.run(Command.READ))) return asked ? Result.DONE : Result.ALREADY_ON;
            progress.accept(Step.ALLOWING);
            asked = true;
            shell.run(Command.ALLOW);
            return isAllowed(shell.run(Command.READ)) ? Result.DONE : Result.REFUSED;
        }
    }

    /** "SYSTEM_ALERT_WINDOW: allow", sometimes followed by the time of the last use. */
    static boolean isAllowed(String answer) {
        for (String line : answer.split("\n")) if (line.trim().matches("SYSTEM_ALERT_WINDOW: allow(;.*)?")) return true;
        return false;
    }
}
