package vn.nam.wearbridge;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** The notices that the licence of the bundled fonts asks for. */
public final class FontLicencesActivity extends Activity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = PhoneUi.screen(this, "Giấy phép phông chữ");
        for (String part : text().split("\n\n")) {
            if (part.startsWith("## ")) PhoneUi.section(this, box, part.substring(3));
            else PhoneUi.paragraph(this, box, part);
        }
    }

    private String text() {
        try {
            return new String(CapKit.read(this, R.raw.font_licences), StandardCharsets.UTF_8);
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
