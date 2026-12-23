package vn.nam.wearbridge;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, manifest = Config.NONE)
public final class CapStoreTest {
    private static final Path FONTS = Paths.get("../phone/src/main/res/font");
    private final Context context = RuntimeEnvironment.getApplication();
    private final List<String> read = new ArrayList<>();
    private byte[] red, blue, serif, round;

    @Before public void setUp() throws Exception {
        CapStore.restart();
        red = image(CapParts.WIDTH, CapParts.HEIGHT, Color.RED);
        blue = image(CapParts.WIDTH, CapParts.HEIGHT, Color.BLUE);
        serif = Files.readAllBytes(FONTS.resolve("cap_serif.ttf"));
        round = Files.readAllBytes(FONTS.resolve("cap_round.ttf"));
    }

    @Test public void keepsOneImageAndOneFontAcrossARestart() {
        assertTrue(install(style(CapTheme.CITY, red, serif), red, serif));
        assertInstalled(CapTheme.CITY, Color.RED, true);
        assertEquals(names(red, serif), files());
        assertTrue(install(style(CapTheme.TET, blue, round), blue, round));
        assertEquals(names(blue, round), files());
        CapStore.restart();
        assertInstalled(CapTheme.TET, Color.BLUE, true);
        // One without files leaves none behind.
        assertTrue(install(new CapStyle(42, CapTheme.APP), null, null));
        assertEquals(Set.of(), files());
        CapStore.restart();
        assertEquals(CapTheme.APP, CapStore.current(context).style().theme());
    }

    @Test public void readsNoFileThatIsAlreadyHere() {
        CapStyle style = style(CapTheme.CITY, red, serif);
        assertTrue(install(style, red, serif));
        assertEquals(List.of("image", "type"), read);
        assertTrue(install(style, red, serif));
        assertTrue(install(style.withCover(38).withOpacity(80), red, serif));
        assertEquals(List.of("image", "type"), read);
        assertTrue(install(style(CapTheme.CITY, blue, serif), blue, serif));
        assertEquals(List.of("image", "type", "image"), read);
    }

    @Test public void aMissingOrBrokenFileBecomesTheDefaultAndComesLater() throws Exception {
        CapStyle style = style(CapTheme.CITY, red, serif);
        byte[] cut = Arrays.copyOf(red, red.length - 7), noise = new byte[5_000];
        for (byte[] bad : new byte[][]{null, new byte[0], cut, blue, new byte[2_000_000]}) {
            assertFalse(install(style, bad, serif));
            assertInstalled(CapTheme.CITY, null, true);
            assertDefault();
            CapStore.restart();
            assertInstalled(CapTheme.CITY, null, true);
        }
        assertTrue(install(style, red, serif));
        assertInstalled(CapTheme.CITY, Color.RED, true);

        // The hash is right, but the content is no use.
        for (byte[] bad : new byte[][]{noise, image(4_000, 10, Color.RED), image(CapParts.WIDTH, CapParts.HEIGHT + 1, Color.RED)}) {
            assertFalse(install(style(CapTheme.TET, bad, round), bad, round));
            assertInstalled(CapTheme.TET, null, true);
            assertEquals(names(null, round), files());
        }
        assertFalse(install(style(CapTheme.TET, blue, noise), blue, noise));
        assertInstalled(CapTheme.TET, Color.BLUE, false);
        assertEquals(names(blue, null), files());
        byte[] large = Arrays.copyOf(serif, CapParts.MOST_FONT + 1);
        assertFalse(install(style(CapTheme.TET, blue, large), blue, large));
        assertInstalled(CapTheme.TET, Color.BLUE, false);
    }

    @Test public void aFileThatIsDamagedOnTheWatchIsNoticedAndReplaced() throws Exception {
        CapStyle style = style(CapTheme.CITY, red, serif);
        assertTrue(install(style, red, serif));
        for (File each : folder().listFiles()) Files.write(each.toPath(), new byte[]{1, 2, 3});
        CapStore.restart();
        assertInstalled(CapTheme.CITY, null, false);
        assertDefault();
        assertTrue(install(style, red, serif));
        assertInstalled(CapTheme.CITY, Color.RED, true);
        // What an interrupted write leaves goes with the next look.
        Files.write(new File(folder(), "image.part").toPath(), new byte[9]);
        assertTrue(install(style(CapTheme.TET, blue, null), blue, null));
        assertEquals(names(blue, null), files());
    }

    /** From rc.30 or rc.31: the theme has a name here, but there is no image yet. */
    @Test public void aLookWithoutFilesUsesTheDefaultUntilTheyCome() {
        assertTrue(install(new CapStyle(38, CapTheme.OCEAN), null, null));
        assertInstalled(CapTheme.OCEAN, null, false);
        assertDefault();
    }

    private void assertDefault() {
        CapStore.Installed look = CapStore.current(context);
        CapGround ground = CapGround.of(look.style(), look.parts().image(), 454, 191, true, "Zalo", null);
        assertTrue(CapTheme.EMERALD.draw(454, 191, "Zalo", null).sameAs(ground.bitmap()));
    }

    private void assertInstalled(CapTheme theme, Integer color, boolean font) {
        CapStore.Installed look = CapStore.current(context);
        assertEquals(theme, look.style().theme());
        if (color == null) assertNull(look.parts().image());
        else assertEquals(Color.red(color), Color.red(look.parts().image().getPixel(200, 100)), 6);
        assertEquals(font, look.parts().name() != null);
    }

    private boolean install(CapStyle style, byte[] image, byte[] type) {
        return CapStore.install(context, style.encode(), name -> {
            read.add(name);
            byte[] content = Map.of("image", image == null ? new byte[0] : image, "type", type == null ? new byte[0] : type).get(name);
            return new ByteArrayInputStream(content);
        });
    }

    private static CapStyle style(CapTheme theme, byte[] image, byte[] type) {
        return new CapStyle(42, theme).withLetters(CapLetters.DEFAULT.with(type == null ? CapLetters.Font.SYSTEM : CapLetters.Font.SERIF))
                .withFiles(image == null ? "" : CapParts.hash(image), type == null ? "" : CapParts.hash(type));
    }

    private File folder() {
        return new File(context.getFilesDir(), "cap");
    }

    private Set<String> files() {
        String[] all = folder().list();
        return all == null ? Set.of() : new HashSet<>(List.of(all));
    }

    private static Set<String> names(byte[] image, byte[] type) {
        Set<String> names = new HashSet<>();
        if (image != null) names.add("image-" + CapParts.hash(image));
        if (type != null) names.add("type-" + CapParts.hash(type));
        return names;
    }

    private static byte[] image(int width, int height, int color) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, file);
        return file.toByteArray();
    }
}
