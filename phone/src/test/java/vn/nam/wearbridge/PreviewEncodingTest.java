package vn.nam.wearbridge;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class PreviewEncodingTest {
    @Test public void representativeFixturesDecodeAndRespectPacketCaps() throws Exception {
        measure("fine-text-portrait", screenshot());
        measure("textured-scene", scene());
    }

    @Test public void oversizedJpegShrinksWithTheSameQualityAndRemainsDecodable() throws Exception {
        Bitmap input = noise(288, 288);
        try {
            assertTrue("fixture must overflow at the preferred size", jpeg(input, 288, 288, 85).length > Packet.MAX_IMAGE);
            byte[] bytes = Preview.encode(input);
            Bitmap decoded = decodePacket(bytes);
            try {
                int edge = decoded.getWidth();
                assertTrue(edge == 240 || edge == 192 || edge == 160);
                assertEquals(edge, decoded.getHeight());
                assertArrayEquals(jpeg(input, edge, edge, 85), bytes);
                export("oversized-fallback", bytes, decoded.getWidth(), decoded.getHeight(), 85);
            } finally {
                decoded.recycle();
            }
        } finally {
            input.recycle();
        }
    }

    @Test public void previewPreservesAspectRatioAndNeverUpscalesSmallInput() throws Exception {
        Bitmap preferred = screenshot();
        Bitmap small = Bitmap.createBitmap(72, 120, Bitmap.Config.ARGB_8888);
        try {
            Bitmap decoded = decodePacket(Preview.encode(preferred));
            try {
                assertEquals(288, decoded.getHeight());
                assertEquals(161, decoded.getWidth());
            } finally {
                decoded.recycle();
            }
            decoded = decodePacket(Preview.encode(small));
            try {
                assertEquals(72, decoded.getWidth());
                assertEquals(120, decoded.getHeight());
            } finally {
                decoded.recycle();
            }
        } finally {
            preferred.recycle();
            small.recycle();
        }
    }

    private static void measure(String name, Bitmap bitmap) throws Exception {
        try {
            byte[] output = Preview.encode(bitmap);
            Bitmap decoded = decodePacket(output);
            try {
                int width = decoded.getWidth(), height = decoded.getHeight();
                int quality = Arrays.stream(new int[]{72, 85})
                        .filter(q -> Arrays.equals(jpeg(bitmap, width, height, q), output))
                        .findFirst().orElseThrow();
                export(name, output, width, height, quality);
            } finally {
                decoded.recycle();
            }
        } finally {
            bitmap.recycle();
        }
    }

    private static Bitmap decodePacket(byte[] bytes) throws Exception {
        assertNotNull(bytes);
        assertTrue(bytes.length <= Packet.MAX_IMAGE);
        Packet packet = new Packet("msg", "fixture", "Fixture", "", "Test", System.currentTimeMillis(), bytes);
        assertTrue(packet.encode().length <= Packet.LIMIT);
        Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        assertNotNull(decoded);
        assertTrue(Math.max(decoded.getWidth(), decoded.getHeight()) <= Packet.MAX_PREVIEW_EDGE);
        return decoded;
    }

    private static byte[] jpeg(Bitmap bitmap, int width, int height, int quality) {
        Bitmap scaled = Bitmap.createScaledBitmap(bitmap, width, height, true);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            assertTrue(scaled.compress(Bitmap.CompressFormat.JPEG, quality, bytes));
            return bytes.toByteArray();
        } finally {
            if (scaled != bitmap) scaled.recycle();
        }
    }

    private static void export(String name, byte[] output, int width, int height, int quality) throws IOException {
        String target = System.getenv("WEAR_BRIDGE_PREVIEW_EVIDENCE");
        if (target == null) return;
        Path dir = Files.createDirectories(Path.of(target));
        Files.write(dir.resolve(name + ".jpg"), output);
        String measurement = width + "x" + height + ", JPEG " + quality + ", " + output.length + " bytes\n";
        Files.write(dir.resolve(name + ".txt"), measurement.getBytes(StandardCharsets.UTF_8));
    }

    private static Bitmap screenshot() {
        Bitmap result = Bitmap.createBitmap(600, 1068, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);
        canvas.drawColor(0xffeef2f7);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xff142f5b);
        canvas.drawRect(0, 0, 600, 150, paint);
        paint.setColor(Color.WHITE);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(48);
        canvas.drawText("Preview check", 44, 91, paint);
        for (int i = 0; i < 8; i++) {
            int top = 178 + i * 105;
            paint.setColor(Color.WHITE);
            canvas.drawRect(30, top, 570, top + 91, paint);
            paint.setColor(0xff202938);
            paint.setTextSize(34);
            canvas.drawText("Status " + (i + 1) + "   28.00 KB", 54, top + 39, paint);
            paint.setColor(0xff3e5170);
            paint.setTextSize(25);
            canvas.drawText("Fine text   1234567890", 54, top + 73, paint);
        }
        return result;
    }

    private static Bitmap scene() {
        Bitmap result = Bitmap.createBitmap(704, 512, Bitmap.Config.ARGB_8888);
        int width = result.getWidth(), height = result.getHeight();
        int[] pixels = new int[width * height];
        Random random = new Random(442);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int ridge = 190 + (int) (65 * Math.sin(x / 63.0) + 45 * Math.sin(x / 27.0));
                int value = random.nextInt(56);
                pixels[y * width + x] = y < ridge
                        ? Color.rgb(100 + value, 145 + value, 185 + value)
                        : Color.rgb(35 + value + y / 9, 52 + value + x / 6, 22 + value + y / 12);
            }
        }
        result.setPixels(pixels, 0, width, 0, 0, width, height);
        return result;
    }

    private static Bitmap noise(int width, int height) {
        Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        int[] pixels = new int[width * height];
        Random random = new Random(85);
        for (int i = 0; i < pixels.length; i++) pixels[i] = 0xff000000 | random.nextInt(1 << 24);
        result.setPixels(pixels, 0, width, 0, 0, width, height);
        return result;
    }
}
