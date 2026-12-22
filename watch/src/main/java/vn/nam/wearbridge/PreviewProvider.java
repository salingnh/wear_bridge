package vn.nam.wearbridge;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Lets the system card read a photo that is still held in memory. Nothing is written to storage. */
public final class PreviewProvider extends ContentProvider {
    static Uri uri(Context context, MessageInbox.Entry entry) {
        if (WatchReceiver.decodePreview(entry.packet().jpeg, 8) == null) return null;
        return new Uri.Builder().scheme("content").authority(context.getPackageName() + ".preview")
                .appendPath(entry.node()).appendPath(entry.packet().id).build();
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) { return "image/jpeg"; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        var path = uri.getPathSegments();
        byte[] jpeg = path.size() == 2 && "r".equals(mode)
                ? MessageInbox.photo(path.get(0), path.get(1), System.currentTimeMillis()) : null;
        if (jpeg == null) throw new FileNotFoundException("Expired preview");
        return openPipeHelper(uri, "image/jpeg", null, jpeg, (ParcelFileDescriptor output, Uri u, String type,
                Bundle options, byte[] data) -> {
            try (var stream = new ParcelFileDescriptor.AutoCloseOutputStream(output)) {
                stream.write(data);
            } catch (IOException ignored) {
                // The reader closed the card before the photo finished loading.
            }
        });
    }

    @Override public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) {
        throw new UnsupportedOperationException();
    }
}
