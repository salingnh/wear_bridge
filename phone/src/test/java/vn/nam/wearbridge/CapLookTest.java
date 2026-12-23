package vn.nam.wearbridge;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.text.Layout;
import android.view.View;
import android.widget.TextView;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/** Draws with the files that go to the watch. Measures the real drawing, so every theme is checked at the worst pixel behind its text. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w227dp-h227dp-xhdpi")
public final class CapLookTest {
    private static final String LONG = "Nguyễn Hoàng Phương Uyên Trần Thị Thanh Thảo";
    private static final List<String> APPS = List.of("Messenger", "Zalo", "Facebook", "Viber", "KakaoTalk", "WhatsApp",
            "WhatsApp Business", "Telegram", "Điện thoại", "SMS / Tin nhắn", "Khác", "");

    @Test public void textIsReadableOnTheWorstPixelOfEveryTheme() {
        List<String> weak = new ArrayList<>();
        for (CapTheme theme : CapTheme.values()) {
            double worst = 99;
            List<Bitmap> pictures = theme == CapTheme.PICTURE ? pictures() : Arrays.asList((Bitmap) null);
            for (String app : theme == CapTheme.APP ? APPS : List.of("Messenger")) for (Bitmap picture : pictures) {
                for (int cover : new int[]{CapStyle.LOWEST, CapStyle.STANDARD, CapStyle.HIGHEST}) for (boolean round : new boolean[]{true, false}) {
                    CallerCap cap = cap(454, round, new CapStyle(cover, theme), LONG, app, picture);
                    Bitmap ground = ground(cap);
                    double least = contrast(cap, round);
                    if (least < CapGround.ENOUGH) weak.add(theme + " " + app + " " + least);
                    worst = Math.min(worst, least);
                    for (int x = 0; x < ground.getWidth(); x += 5) for (int y = 0; y < ground.getHeight(); y++) {
                        assertEquals(theme + " lets the call screen through", 255, Color.alpha(ground.getPixel(x, y)));
                    }
                }
            }
            System.out.printf("contrast %s %.2f%n", theme.id, worst);
        }
        assertEquals(List.of(), weak);
    }

    /** Every letter colour on every background, with white and with black behind it. */
    @Test public void noCombinationIsShownBelowTheLeastContrast() {
        List<String> weak = new ArrayList<>();
        for (int opacity : new int[]{CapStyle.THINNEST, 85, CapStyle.OPAQUE}) {
            double worst = 99;
            for (CapTheme theme : CapTheme.values()) for (CapLetters.Ink ink : CapLetters.Ink.values()) {
                List<Bitmap> pictures = theme == CapTheme.PICTURE ? pictures() : Arrays.asList((Bitmap) null);
                for (String app : theme == CapTheme.APP ? APPS : List.of("Messenger")) for (Bitmap picture : pictures) {
                    CapStyle style = new CapStyle(CapStyle.STANDARD, theme).withOpacity(opacity).withLetters(CapLetters.DEFAULT.with(ink));
                    double least = contrast(cap(454, true, style, LONG, app, picture), true);
                    if (least < CapGround.ENOUGH) weak.add(theme + " " + app + " " + ink + " " + opacity + " " + least);
                    worst = Math.min(worst, least);
                }
            }
            System.out.printf("contrast at %d%% %.2f%n", opacity, worst);
        }
        assertEquals(List.of(), weak);
    }

    @Test public void everyPairOfOwnColoursIsReadable() {
        Random random = new Random(7);
        List<String> weak = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            int from = i < 4 ? (i & 1) * 0xffffff : random.nextInt(0x1000000), to = i < 4 ? (i >> 1) * 0xffffff : random.nextInt(0x1000000);
            CapArt.Direction way = CapArt.Direction.values()[i / 4 % 4];
            CapStyle style = new CapStyle(CapStyle.STANDARD, CapTheme.CUSTOM)
                    .withOpacity(i % 3 == 0 ? CapStyle.THINNEST : CapStyle.OPAQUE)
                    .withLetters(CapLetters.DEFAULT.with(CapLetters.Ink.values()[i % CapLetters.Ink.values().length]));
            double least = contrast(cap(454, true, style, new CapArt.Blend(from, to, way), LONG, "Zalo", null), true);
            if (least < CapGround.ENOUGH) weak.add(style + " " + least);
        }
        assertEquals(List.of(), weak);
    }

    @Test public void aColourThatCannotBeReadIsNotUsed() {
        CapStyle night = new CapStyle(CapStyle.STANDARD, CapTheme.CITY), pastel = new CapStyle(CapStyle.STANDARD, CapTheme.CLOUDS);
        assertFalse(readable(night.withLetters(CapLetters.DEFAULT.with(CapLetters.Ink.BLACK))));
        assertTrue(readable(night.withLetters(CapLetters.DEFAULT.with(CapLetters.Ink.YELLOW))));
        assertFalse(readable(pastel.withLetters(CapLetters.DEFAULT.with(CapLetters.Ink.WHITE))));
        assertTrue(readable(pastel.withLetters(CapLetters.DEFAULT.with(CapLetters.Ink.BLACK))));
        for (CapTheme theme : CapTheme.values()) assertTrue(readable(new CapStyle(CapStyle.STANDARD, theme).withOpacity(CapStyle.THINNEST)));
        CallerCap cap = cap(454, true, night.withLetters(CapLetters.DEFAULT.with(CapLetters.Ink.BLACK)), LONG, "Zalo", null);
        assertEquals(CapTheme.CITY.name, ((TextView) cap.getChildAt(1)).getCurrentTextColor());
    }

    /** What rc.30 and rc.31 draw stays as it was: no visible veil and the same letter colours. */
    @Test public void theFirstThemesNeedNoVeil() {
        for (CapTheme theme : CapTheme.values()) for (String app : APPS) {
            CapGround ground = CapGround.of(new CapStyle(CapStyle.STANDARD, theme), kit(new CapStyle(CapStyle.STANDARD, theme)).parts().image(), 454, 191, true, app, null);
            // The compression of an image moves single pixels a little.
            assertEquals(theme + " " + app, 0, ground.veil(), theme.drawn() ? 0 : .02);
            if (theme != CapTheme.CUSTOM) assertEquals(theme.name, ground.name());
        }
    }

    @Test public void theLettersStayOpaqueWhenTheBackgroundIsNot() {
        CallerCap cap = cap(454, true, new CapStyle(CapStyle.STANDARD, CapTheme.OCEAN).withOpacity(CapStyle.THINNEST), LONG, "Zalo", null);
        assertEquals(1, cap.getAlpha(), 0);
        for (int i = 0; i < 2; i++) {
            TextView line = (TextView) cap.getChildAt(i);
            assertEquals(1, line.getAlpha(), 0);
            assertEquals(255, Color.alpha(line.getCurrentTextColor()));
            assertTrue(line.getShadowRadius() > 0);
        }
        assertTrue(Color.alpha(ground(cap).getPixel(227, 100)) < 255);
    }

    @Test public void twoLinesFitInTheLowestCapWithLargeText() {
        for (int dp : new int[]{192, 213, 227, 240}) for (float scale : new float[]{1, 1.3f}) for (int cover : new int[]{CapStyle.LOWEST, CapStyle.HIGHEST}) {
            RuntimeEnvironment.setFontScale(scale);
            for (String name : new String[]{LONG, CapDemo.NAME}) {
                TextView view = (TextView) cap(dp * 2, true, new CapStyle(cover, CapTheme.OCEAN), name, "WhatsApp Business", null).getChildAt(1);
                String at = dp + " dp, " + scale + ", " + cover + "%, " + name;
                assertEquals(at, 2, view.getLineCount());
                assertTrue(at + ": " + view.getLayout().getHeight() + " in " + view.getHeight(), view.getLayout().getHeight() <= view.getHeight());
                if (name.equals(CapDemo.NAME)) assertEquals(at, 0, view.getLayout().getEllipsisCount(1));
            }
        }
    }

    /** 14 names in every font, with the lowest cap that has room for the size of the letters. */
    @Test public void everyFontHasTheVietnameseLettersAndFits() {
        String[] names = {"Nguyễn Thị Ướng Quỳnh Ỷ Ỗ Ặ", "Nguyễn Hoàng Phương Uyên", "Trần Thị Thanh Thảo", "Đặng Hữu Phước", "Lê Vỹ", "Phạm Ngọc Diễm Thúy",
                "Vũ Đức Ổn", "Huỳnh Mẫn Đạt", "Bùi Thị Xuân Hường", "Đỗ Tường Vi", "Hồ Ngọc Hà Lễ", "Ngô Bảo Châu", "Dương Quá Khứ", "Lý Thường Kiệt"};
        for (CapLetters.Font font : CapLetters.Font.values()) for (CapLetters.Weight weight : CapLetters.Weight.values()) {
            for (CapLetters.Size size : CapLetters.Size.values()) for (float scale : new float[]{1, 1.3f}) for (String name : names) {
                RuntimeEnvironment.setFontScale(scale);
                CapStyle style = new CapStyle(CapStyle.LOWEST, CapTheme.OCEAN).withLetters(new CapLetters(font, weight, size, CapLetters.Ink.AUTO));
                // The marks come one by one, as some apps send them.
                TextView view = (TextView) cap(454, true, style, Normalizer.normalize(name, Normalizer.Form.NFD), "Zalo", null).getChildAt(1);
                String at = font + " " + weight + " " + size + " " + scale + " " + name;
                assertEquals(at, name, view.getText().toString());
                assertTrue(at, view.getLayout().getHeight() <= view.getHeight());
                assertEquals(at, 0, view.getLayout().getEllipsisCount(view.getLineCount() - 1));
            }
        }
    }

    /** What travels: small, of the right size, and the same for the same choice. */
    @Test public void theFilesForTheWatchAreSmallAndStable() throws Exception {
        Set<String> names = new HashSet<>();
        for (CapTheme theme : CapTheme.values()) for (CapLetters.Font font : CapLetters.Font.values()) {
            CapStyle style = new CapStyle(CapStyle.STANDARD, theme).withLetters(CapLetters.DEFAULT.with(font));
            CapKit kit = kit(style);
            assertEquals(theme.drawn(), kit.image() == null);
            assertEquals(theme.drawn(), kit.style().image().isEmpty());
            assertEquals(font == CapLetters.Font.SYSTEM, kit.type() == null);
            if (kit.image() != null) {
                if (font == CapLetters.Font.SYSTEM) System.out.println("bytes " + theme.id + " " + kit.image().length);
                assertTrue(theme.id, kit.image().length <= 60_000);
                assertEquals(CapParts.hash(kit.image()), kit.style().image());
                assertEquals(CapParts.HEIGHT, CapParts.image(kit.image()).getHeight());
                names.add(kit.style().image());
            }
            if (kit.type() != null) assertTrue(kit.type().length < CapParts.MOST_FONT);
            // Height, opacity, weight, size and letter colour need no other file.
            CapKit other = kit(style.withCover(36).withOpacity(70).withLetters(new CapLetters(font, CapLetters.Weight.REGULAR, CapLetters.Size.LARGE, CapLetters.Ink.WHITE)));
            assertEquals(kit.style().image(), other.style().image());
            assertEquals(kit.style().type(), other.style().type());
            // Another choice in between, and the same again.
            kit(new CapStyle(42, theme == CapTheme.CITY ? CapTheme.TET : CapTheme.CITY));
            assertEquals(kit.style(), kit(style).style());
        }
        assertEquals(8, names.size());
    }

    /** rc.30 and rc.31 take the default for everything that is longer than 200 bytes, so no choice may be. */
    @Test public void theWholeTextStaysShort() {
        int longest = 0;
        for (CapTheme theme : CapTheme.values()) for (CapLetters.Font font : CapLetters.Font.values()) for (CapLetters.Weight weight : CapLetters.Weight.values())
            for (CapLetters.Size size : CapLetters.Size.values()) for (CapLetters.Ink ink : CapLetters.Ink.values()) {
                CapStyle style = new CapStyle(38, theme, 75, new CapLetters(font, weight, size, ink), "", "")
                        .withFiles(theme.drawn() ? "" : "A".repeat(22), font == CapLetters.Font.SYSTEM ? "" : "B".repeat(22));
                byte[] sent = style.encode();
                longest = Math.max(longest, sent.length);
                assertEquals(style, CapStyle.decode(sent));
            }
        System.out.println("bytes text " + longest);
        assertTrue(longest + " bytes", longest <= CapStyle.OLD_LIMIT);
    }

    @Test public void themesDoNotLookAlikeAndAreNotFlat() {
        List<Bitmap> all = new ArrayList<>();
        for (CapTheme theme : CapTheme.values()) {
            Bitmap ground = draw(theme, "Messenger", CapDemo.picture());
            for (Bitmap other : all) assertFalse(theme.id, ground.sameAs(other));
            all.add(ground);
            assertTrue(theme.id, Arrays.stream(pixels(ground)).distinct().count() > 50);
        }
    }

    @Test public void withoutAPictureOrKnownAppTheDefaultIsUsed() {
        Bitmap plain = draw(CapTheme.EMERALD, "", null);
        assertTrue(plain.sameAs(draw(CapTheme.PICTURE, "Zalo", null)));
        assertTrue(plain.sameAs(draw(CapTheme.APP, "Ứng dụng lạ", null)));
        // An image that did not arrive: the default background and its letters.
        CapGround ground = CapGround.of(new CapStyle(CapStyle.STANDARD, CapTheme.CLOUDS), null, 454, 191, true, "Zalo", null);
        assertTrue(plain.sameAs(ground.bitmap()));
        assertEquals(CapTheme.EMERALD.name, ground.name());
    }

    private static CapKit kit(CapStyle style) {
        return CapKit.of(RuntimeEnvironment.getApplication(), style, CapArt.Blend.DEFAULT);
    }

    private static boolean readable(CapStyle style) {
        return kit(style).readable();
    }

    static CallerCap cap(int px, boolean round, CapStyle style, String name, String app, Bitmap picture) {
        return cap(px, round, style, CapArt.Blend.DEFAULT, name, app, picture);
    }

    private static CallerCap cap(int px, boolean round, CapStyle style, CapArt.Blend blend, String name, String app, Bitmap picture) {
        Context context = RuntimeEnvironment.getApplication();
        CallerCap cap = new CallerCap(context, new Rect(0, 0, px, px), round, style, CapKit.of(context, style, blend).parts());
        cap.set(name, app, picture);
        cap.measure(View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(cap.height, View.MeasureSpec.EXACTLY));
        cap.layout(0, 0, px, cap.height);
        return cap;
    }

    private static Bitmap draw(CapTheme theme, String app, Bitmap picture) {
        return theme.drawn() ? theme.draw(454, 191, app, picture) : CapArt.draw(theme, 454, 191, CapArt.Blend.DEFAULT);
    }

    private static Bitmap ground(CallerCap cap) {
        return ((BitmapDrawable) cap.getBackground()).getBitmap();
    }

    /** The least contrast of both lines, with white and with black behind the background. */
    private static double contrast(CallerCap cap, boolean round) {
        Bitmap ground = ground(cap);
        double least = 99;
        int w = ground.getWidth(), radius = w / 2;
        int[] all = pixels(ground);
        for (int i = 0; i < 2; i++) {
            TextView text = (TextView) cap.getChildAt(i);
            double ink = Color.luminance(text.getCurrentTextColor());
            for (int x = text.getLeft(); x < text.getRight(); x += 2) for (int y = text.getTop(); y < text.getBottom(); y++) {
                if (!inLetters(text, x - text.getLeft(), y - text.getTop())) continue;
                if (round && Math.hypot(x - radius, y - radius) > radius) continue;
                int pixel = all[y * w + x];
                for (int behind : new int[]{255, 0}) {
                    double back = luminance(pixel, behind);
                    least = Math.min(least, (Math.max(ink, back) + .05) / (Math.min(ink, back) + .05));
                }
            }
        }
        return least;
    }

    private static final double[] LIGHT = new double[256];

    static {
        for (int i = 0; i < 256; i++) LIGHT[i] = i <= 10 ? i / 255. / 12.92 : Math.pow((i / 255. + .055) / 1.055, 2.4);
    }

    /** By the formula of WCAG, with grey of this brightness behind the pixel. */
    private static double luminance(int pixel, int behind) {
        int alpha = Color.alpha(pixel), rest = behind * (255 - alpha);
        return .2126 * LIGHT[(Color.red(pixel) * alpha + rest) / 255] + .7152 * LIGHT[(Color.green(pixel) * alpha + rest) / 255]
                + .0722 * LIGHT[(Color.blue(pixel) * alpha + rest) / 255];
    }

    /** The bright rim passes the corners of the text's box, so only the letters count there. */
    private static boolean inLetters(TextView text, int x, int y) {
        Layout layout = text.getLayout();
        int inside = y - (text.getHeight() - layout.getHeight()) / 2;
        for (int line = 0; line < layout.getLineCount(); line++) {
            if (inside >= layout.getLineTop(line) && inside < layout.getLineBottom(line)) {
                return x >= layout.getLineLeft(line) && x < layout.getLineRight(line);
            }
        }
        return false;
    }

    private static List<Bitmap> pictures() {
        List<Bitmap> all = new ArrayList<>(List.of(CapDemo.picture()));
        Random random = new Random(1);
        for (int kind = 0; kind < 6; kind++) {
            Bitmap picture = Bitmap.createBitmap(96, kind == 5 ? 40 : 96, Bitmap.Config.ARGB_8888);
            for (int x = 0; x < picture.getWidth(); x++) for (int y = 0; y < picture.getHeight(); y++) {
                picture.setPixel(x, y, switch (kind) {
                    case 0 -> Color.WHITE;
                    case 1 -> Color.BLACK;
                    case 2 -> Color.YELLOW;
                    case 3 -> x < 48 ? Color.WHITE : 0xff301010;
                    case 4 -> 0xff000000 | random.nextInt(0x1000000);
                    default -> 0xff00ffff;
                });
            }
            all.add(picture);
        }
        return all;
    }

    private static int[] pixels(Bitmap bitmap) {
        int[] all = new int[bitmap.getWidth() * bitmap.getHeight()];
        bitmap.getPixels(all, 0, bitmap.getWidth(), 0, 0, bitmap.getWidth(), bitmap.getHeight());
        return all;
    }
}
