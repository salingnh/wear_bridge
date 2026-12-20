package vn.nam.wearbridge;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.app.Notification;
import android.os.Bundle;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

final class Preview {
    static final Preview NONE = new Preview("không thấy", null, false);
    static final Preview BUSY = new Preview("bỏ qua do hàng đợi ảnh đầy", null, true);
    static final Preview UNREADABLE = new Preview("có dấu hiệu ảnh nhưng không đọc được", null, true);
    final String status;
    final byte[] bytes;
    final boolean imageHint;
    Preview(String status, byte[] bytes, boolean imageHint) {
        this.status = status; this.bytes = bytes; this.imageHint = imageHint;
    }

    record Source(Uri uri, Object picture) {}

    static Source source(Bundle extras, Notification.MessagingStyle.Message last) {
        Uri uri = last == null ? null : last.getDataUri();
        String mime = last == null ? null : last.getDataMimeType();
        if (mime == null || !mime.startsWith("image/")) uri = null;
        Object picture = extras.get("android.picture");
        if (picture == null) picture = extras.get("android.pictureIcon");
        return uri == null && picture == null ? null : new Source(uri, picture);
    }

    static Preview decode(Context c, Source source) {
        byte[] result = read(c, source.uri());
        if (result == null) {
            Object picture = source.picture();
            try {
                if (picture instanceof Bitmap) result = encode((Bitmap) picture);
                else if (picture instanceof Icon) {
                    Icon icon = (Icon) picture;
                    if (icon.getType() == Icon.TYPE_BITMAP || icon.getType() == Icon.TYPE_ADAPTIVE_BITMAP) {
                        Drawable d = icon.loadDrawable(c);
                        if (d instanceof BitmapDrawable) result = encode(((BitmapDrawable) d).getBitmap());
                    } else if (icon.getType() == Icon.TYPE_URI || icon.getType() == Icon.TYPE_URI_ADAPTIVE_BITMAP) {
                        result = read(c, icon.getUri());
                    }
                }
            } catch (RuntimeException ignored) {}
        }
        return result == null ? UNREADABLE : new Preview("đọc được", result, true);
    }
    static byte[] read(Context c, Uri uri) {
        if (uri == null || !"content".equals(uri.getScheme())) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        try {
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, opts);
            }
            int edge = Math.max(opts.outWidth, opts.outHeight);
            if (edge <= 0 || edge > 32768 || (long)opts.outWidth * opts.outHeight > 120_000_000L) return null;
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sampleSize(edge);
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                Bitmap decoded = BitmapFactory.decodeStream(in, null, opts);
                if (decoded == null) return null;
                try {
                    return encode(decoded);
                } finally {
                    decoded.recycle();
                }
            }
        } catch (Exception ignored) { return null; }
    }

    static int sampleSize(int edge) {
        int sample = 1;
        while (edge / sample >= 2 * Packet.MAX_PREVIEW_EDGE) sample *= 2;
        return sample;
    }

    static byte[] encode(Bitmap src) {
        if (src == null || src.getWidth() <= 0 || src.getHeight() <= 0) return null;
        int edge = Math.max(src.getWidth(), src.getHeight());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int previousEdge = 0;
        for (int target : new int[]{Packet.MAX_PREVIEW_EDGE, 240, 160, 112}) {
            int outputEdge = Math.min(edge, target);
            if (outputEdge == previousEdge) continue;
            previousEdge = outputEdge;
            double ratio = (double) outputEdge / edge;
            Bitmap bitmap = Bitmap.createScaledBitmap(src, Math.max(1, (int) (src.getWidth() * ratio)),
                    Math.max(1, (int) (src.getHeight() * ratio)), true);
            out.reset();
            try {
                if (bitmap.compress(Bitmap.CompressFormat.JPEG, 72, out) && out.size() <= Packet.MAX_IMAGE) {
                    return out.toByteArray();
                }
            } finally {
                if (bitmap != src) bitmap.recycle();
            }
        }
        return null;
    }
}
