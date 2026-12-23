package vn.nam.wearbridge;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * The one look that is installed on this watch: a short text in the settings, at most one image and at most one font.
 * A part that is missing or damaged is replaced by the default when the name is drawn, so there is always a name.
 */
final class CapStore {
    /** Where the files of a new look come from. */
    interface Source {
        InputStream open(String name) throws Exception;
    }

    record Installed(CapStyle style, CapParts parts) {
        boolean complete() {
            return (style.image().isEmpty() || parts.image() != null) && (style.type().isEmpty() || parts.name() != null);
        }
    }

    private static final Object INSTALLING = new Object();
    private static volatile Installed current;

    /** Ready to draw. Reads the files only once in a process, so ask for it before the main thread needs it. */
    static Installed current(Context context) {
        Installed known = current;
        if (known != null) return known;
        synchronized (CapStore.class) {
            if (current == null) {
                CapStyle style = CapStyle.load(WatchReceiver.settings(context));
                current = new Installed(style, parts(style, stored(context, CapStyle.IMAGE, style.image()), stored(context, CapStyle.TYPE, style.type())));
            }
            return current;
        }
    }

    /**
     * Replaces the look for the next call. Not on the main thread. Says whether everything that belongs to it is here.
     * A crash at any point leaves either the old look or the new one, because the text decides which files count.
     */
    static boolean install(Context context, byte[] data, Source source) {
        synchronized (INSTALLING) {
            CapStyle style = CapStyle.decode(data);
            Installed before = current(context);
            if (style.equals(before.style()) && before.complete()) return true;
            byte[] image = fetch(context, CapStyle.IMAGE, style.image(), CapParts.MOST_IMAGE, source);
            byte[] type = fetch(context, CapStyle.TYPE, style.type(), CapParts.MOST_FONT, source);
            Installed next = new Installed(style, parts(style, image, type));
            boolean kept = (next.parts().image() == null || write(context, CapStyle.IMAGE, style.image(), image))
                    & (next.parts().name() == null || write(context, CapStyle.TYPE, style.type(), type));
            boolean saved = style.saveNow(WatchReceiver.settings(context));
            current = next;
            if (saved) clean(context, next);
            return next.complete() && kept && saved;
        }
    }

    private static CapParts parts(CapStyle style, byte[] image, byte[] type) {
        Bitmap ground = null;
        Typeface name = null, line = null;
        try {
            if (image != null) ground = CapParts.image(image);
        } catch (IOException damaged) {
            // The default background is drawn.
        }
        try {
            if (type != null) {
                line = CapParts.line(type, style.letters().font());
                name = CapParts.typeface(type, style.letters().weight());
            }
        } catch (IOException damaged) {
            // The system font is used for both lines.
            line = null;
        }
        return new CapParts(ground, name, line);
    }

    private static File folder(Context context) {
        return new File(context.getFilesDir(), "cap");
    }

    private static File file(Context context, String kind, String hash) {
        return new File(folder(context), kind + "-" + hash);
    }

    private static byte[] fetch(Context context, String kind, String hash, int most, Source source) {
        if (hash.isEmpty()) return null;
        byte[] here = stored(context, kind, hash);
        if (here != null) return here;
        try (InputStream stream = source.open(kind)) {
            return checked(stream, hash, most);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception absent) {
            return null;
        }
    }

    private static byte[] stored(Context context, String kind, String hash) {
        if (hash.isEmpty()) return null;
        try (InputStream stream = new FileInputStream(file(context, kind, hash))) {
            return checked(stream, hash, Math.max(CapParts.MOST_IMAGE, CapParts.MOST_FONT));
        } catch (IOException absent) {
            return null;
        }
    }

    private static byte[] checked(InputStream stream, String hash, int most) throws IOException {
        if (stream == null) throw new IOException("absent");
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        byte[] part = new byte[8_192];
        for (int read; (read = stream.read(part)) >= 0; ) {
            if (content.size() + read > most) throw new IOException("too large");
            content.write(part, 0, read);
        }
        byte[] all = content.toByteArray();
        if (!CapParts.hash(all).equals(hash)) throw new IOException("damaged");
        return all;
    }

    /** The file gets its name only when it is whole. */
    private static boolean write(Context context, String kind, String hash, byte[] content) {
        File done = file(context, kind, hash), part = new File(folder(context), kind + ".part");
        if (stored(context, kind, hash) != null) return true;
        folder(context).mkdirs();
        try (FileOutputStream stream = new FileOutputStream(part)) {
            stream.write(content);
            stream.getFD().sync();
        } catch (IOException full) {
            part.delete();
            return false;
        }
        return part.renameTo(done);
    }

    private static void clean(Context context, Installed now) {
        File image = file(context, CapStyle.IMAGE, now.style().image()), type = file(context, CapStyle.TYPE, now.style().type());
        File[] all = folder(context).listFiles();
        if (all != null) for (File each : all) if (!each.equals(image) && !each.equals(type)) each.delete();
    }

    /** As after a restart. For tests. */
    static void restart() {
        current = null;
    }
}
