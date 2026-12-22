package vn.nam.wearbridge;

import android.app.Notification;
import android.app.Person;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

final class Preview {
    private static final int JPEG_QUALITY = 85;
    private static final int AVATAR_EDGE = 80;
    private static final int[] OUTBOUND_EDGES = {288, 240, 192, 160};
    static final Preview NONE = new Preview("không thấy", null, false);
    static final Preview BUSY = new Preview("bỏ qua do hàng đợi ảnh đầy", null, true);
    static final Preview UNREADABLE = new Preview("lỗi đọc/giải mã/kích thước", null, true);
    private static final Preview DENIED = new Preview("URI không có quyền đọc", null, true);
    private static final Preview UNSUPPORTED = new Preview("kiểu ảnh/tệp không hỗ trợ", null, true);
    private static final Preview UNSUPPORTED_HINT = new Preview(UNSUPPORTED.status, null, false);
    private static final Preview IGNORED = new Preview("bỏ qua phần ảnh khác", null, false);
    final String status;
    final byte[] bytes;
    final boolean imageHint;
    Preview(String status, byte[] bytes, boolean imageHint) {
        this.status = status; this.bytes = bytes; this.imageHint = imageHint;
    }

    record Source(Uri uri, Object picture) {}

    static Source source(Bundle extras, Notification.MessagingStyle.Message latest,
            Notification.MessagingStyle.Message preceding) {
        Uri uri = imageUri(latest);
        Object picture = extras.get("android.picture");
        if (picture == null) picture = extras.get("android.pictureIcon");
        if (uri == null && picture == null) uri = groupedImageUri(latest, preceding);
        return uri == null && picture == null ? null : new Source(uri, picture);
    }

    static Uri imageUri(Notification.MessagingStyle.Message message) {
        if (message == null) return null;
        String mime = message.getDataMimeType();
        return mime != null && mime.startsWith("image/") ? message.getDataUri() : null;
    }

    static Preview missing(Notification.MessagingStyle.Message latest, boolean hasOtherImage) {
        if (latest != null && latest.getDataUri() != null) return UNSUPPORTED_HINT;
        return hasOtherImage ? IGNORED : NONE;
    }

    private static Uri groupedImageUri(Notification.MessagingStyle.Message caption,
            Notification.MessagingStyle.Message preceding) {
        Uri uri = imageUri(preceding);
        if (uri == null || caption == null || caption.getDataUri() != null || caption.getDataMimeType() != null
                || caption.getText() == null || TextUtils.getTrimmedLength(caption.getText()) == 0
                || preceding.getTimestamp() != caption.getTimestamp()) return null;
        return sameSender(caption.getSenderPerson(), preceding.getSenderPerson()) ? uri : null;
    }

    private static boolean sameSender(Person first, Person second) {
        if (first == null || second == null) return false;
        String firstKey = identity(first.getKey());
        String secondKey = identity(second.getKey());
        String firstUri = identity(first.getUri());
        String secondUri = identity(second.getUri());
        if (firstUri != null && secondUri != null && !firstUri.equals(secondUri)) return false;
        // An app key takes precedence. Display names alone can identify different people.
        if (firstKey != null || secondKey != null) return firstKey != null && firstKey.equals(secondKey);
        return firstUri != null && firstUri.equals(secondUri);
    }

    private static String identity(String value) {
        return value == null || value.trim().isEmpty() ? null : value;
    }

    static Preview decode(Context c, Source source) {
        Preview fromUri = readUri(c, source.uri());
        if (fromUri.bytes != null || source.picture() == null) return fromUri;
        Preview fromPicture = readPicture(c, source.picture());
        if (fromPicture.bytes != null || fromUri == NONE) return fromPicture;
        if (fromUri == DENIED || fromPicture == DENIED) return DENIED;
        return fromPicture == UNREADABLE ? fromPicture : fromUri;
    }

    private static Preview readPicture(Context c, Object picture) {
        try {
            if (picture instanceof Bitmap bitmap) return encoded(bitmap);
            if (picture instanceof Icon icon) {
                if (icon.getType() == Icon.TYPE_BITMAP || icon.getType() == Icon.TYPE_ADAPTIVE_BITMAP) {
                    Drawable drawable = icon.loadDrawable(c);
                    return drawable instanceof BitmapDrawable bitmap ? encoded(bitmap.getBitmap()) : UNREADABLE;
                }
                if (icon.getType() == Icon.TYPE_URI || icon.getType() == Icon.TYPE_URI_ADAPTIVE_BITMAP) {
                    return icon.getUri() == null ? UNREADABLE : readUri(c, icon.getUri());
                }
            }
        } catch (RuntimeException ignored) {
            return UNREADABLE;
        }
        return UNSUPPORTED;
    }

    static byte[] read(Context c, Uri uri) {
        return readUri(c, uri).bytes;
    }

    private static Preview readUri(Context c, Uri uri) {
        if (uri == null) return NONE;
        if (!"content".equals(uri.getScheme())) return UNSUPPORTED;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        try {
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                if (in == null) return UNREADABLE;
                BitmapFactory.decodeStream(in, null, opts);
            }
            int edge = Math.max(opts.outWidth, opts.outHeight);
            if (edge <= 0 || edge > 32768 || (long)opts.outWidth * opts.outHeight > 120_000_000L) return UNREADABLE;
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sampleSize(edge);
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                if (in == null) return UNREADABLE;
                Bitmap decoded = BitmapFactory.decodeStream(in, null, opts);
                if (decoded == null) return UNREADABLE;
                try {
                    return encoded(decoded);
                } finally {
                    decoded.recycle();
                }
            }
        } catch (SecurityException ignored) {
            return DENIED;
        } catch (Exception ignored) {
            return UNREADABLE;
        }
    }

    private static Preview encoded(Bitmap bitmap) {
        byte[] jpeg = encode(bitmap);
        return jpeg == null ? UNREADABLE : new Preview("đọc được", jpeg, true);
    }

    /** Small sender picture. URI icons are skipped because reading them could stall call handling. */
    static byte[] avatar(Context c, Icon icon) {
        if (icon == null || icon.getType() == Icon.TYPE_URI || icon.getType() == Icon.TYPE_URI_ADAPTIVE_BITMAP) return null;
        try {
            Drawable drawable = icon.loadDrawable(c);
            if (drawable == null) return null;
            Bitmap bitmap = Bitmap.createBitmap(AVATAR_EDGE, AVATAR_EDGE, Bitmap.Config.ARGB_8888);
            try {
                Canvas canvas = new Canvas(bitmap);
                canvas.drawColor(0xff173831);
                drawable.setBounds(0, 0, AVATAR_EDGE, AVATAR_EDGE);
                drawable.draw(canvas);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                for (int quality : new int[]{80, 60, 40}) {
                    out.reset();
                    if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out) && out.size() <= Packet.MAX_AVATAR) {
                        return out.toByteArray();
                    }
                }
            } finally {
                bitmap.recycle();
            }
        } catch (RuntimeException ignored) {
            // The watch draws an initial instead.
        }
        return null;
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
        for (int target : OUTBOUND_EDGES) {
            int outputEdge = Math.min(edge, target);
            if (outputEdge == previousEdge) continue;
            previousEdge = outputEdge;
            double ratio = (double) outputEdge / edge;
            Bitmap bitmap = Bitmap.createScaledBitmap(src, Math.max(1, (int) (src.getWidth() * ratio)),
                    Math.max(1, (int) (src.getHeight() * ratio)), true);
            out.reset();
            try {
                if (bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) && out.size() <= Packet.MAX_IMAGE) {
                    return out.toByteArray();
                }
            } finally {
                if (bitmap != src) bitmap.recycle();
            }
        }
        return null;
    }
}
