package vn.nam.wearbridge;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class TestScreenReleaseTest {
    @Test public void releaseBuildCannotSendTestData() {
        var screen = Robolectric.buildActivity(TestActivity.class).setup().get();
        for (var view : PhoneScreensTest.texts(screen)) {
            String text = view.getText().toString();
            assertFalse(text, text.contains("giả") || text.contains("thử"));
        }
    }
}
