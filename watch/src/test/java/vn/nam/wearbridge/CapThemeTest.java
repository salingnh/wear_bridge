package vn.nam.wearbridge;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.text.Layout;
import android.view.View;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/** Measures the real drawing, so every theme is checked at the worst pixel behind its text. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w227dp-h227dp-round-watch-xhdpi")
public final class CapThemeTest {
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
                    Bitmap ground = theme.draw(454, 454, cap.height, round, app, picture);
                    double least = 99;
                    for (int i = 0; i < 2; i++) least = Math.min(least, contrast((TextView) cap.getChildAt(i), ground, round, theme == CapTheme.RIM));
                    if (least < 4.5) weak.add(theme + " " + app + " " + least);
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

    @Test public void themesDoNotLookAlikeAndAreNotFlat() {
        List<Bitmap> all = new ArrayList<>();
        for (CapTheme theme : CapTheme.values()) {
            Bitmap ground = theme.draw(454, 454, 191, true, "Messenger", CapDemo.picture());
            for (Bitmap other : all) assertFalse(theme.id, ground.sameAs(other));
            all.add(ground);
            assertTrue(theme.id, Arrays.stream(pixels(ground)).distinct().count() > 50);
        }
    }

    @Test public void withoutAPictureOrKnownAppTheDefaultIsUsed() {
        Bitmap plain = CapStyle.DEFAULT.theme().draw(454, 454, 191, true, "", null);
        assertTrue(plain.sameAs(CapTheme.PICTURE.draw(454, 454, 191, true, "Zalo", null)));
        assertTrue(plain.sameAs(CapTheme.APP.draw(454, 454, 191, true, "Ứng dụng lạ", null)));
    }

    static CallerCap cap(int px, boolean round, CapStyle style, String name, String app, Bitmap picture) {
        Context context = RuntimeEnvironment.getApplication();
        CallerCap cap = new CallerCap(context, new Rect(0, 0, px, px), round, style);
        cap.set(name, app, picture);
        cap.measure(View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(cap.height, View.MeasureSpec.EXACTLY));
        cap.layout(0, 0, px, cap.height);
        return cap;
    }

    private static double contrast(TextView text, Bitmap ground, boolean round, boolean lettersOnly) {
        double ink = Color.luminance(text.getCurrentTextColor()), brightest = 0;
        int radius = ground.getWidth() / 2;
        for (int x = text.getLeft(); x < text.getRight(); x++) for (int y = text.getTop(); y < text.getBottom(); y++) {
            if (lettersOnly && !inLetters(text, x - text.getLeft(), y - text.getTop())) continue;
            if (round && Math.hypot(x - radius, y - radius) > radius) continue;
            brightest = Math.max(brightest, Color.luminance(ground.getPixel(x, y)));
        }
        return (ink + .05) / (brightest + .05);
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
