package vn.nam.wearbridge;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** The notices that the licences of the ADB libraries ask for, and the licences themselves. */
public final class LicencesActivity extends Activity {
    private static final String LICENCE = "licence";
    /** Title and file. */
    static final String[][] LICENCES = {
            {"GNU Lesser General Public License 3.0", "lgpl-3.0.txt"},
            {"GNU General Public License 3.0", "gpl-3.0.txt"},
            {"Apache License 2.0", "apache-2.0.txt"}};

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        int chosen = getIntent().getIntExtra(LICENCE, -1);
        if (chosen >= 0 && chosen < LICENCES.length) {
            LinearLayout box = PhoneUi.screen(this, LICENCES[chosen][0]);
            TextView text = PhoneUi.text(this, box, read(LICENCES[chosen][1]), 12, R.color.text);
            text.setTypeface(Typeface.SERIF);
            return;
        }
        LinearLayout box = PhoneUi.screen(this, "Giấy phép thư viện");
        String[] parts = read("notices.txt").split("\n\n");
        PhoneUi.paragraph(this, box, parts[0]);
        for (int i = 0; i < LICENCES.length; i++) {
            int licence = i;
            PhoneUi.link(this, box, LICENCES[i][0], () -> startActivity(new Intent(this, LicencesActivity.class).putExtra(LICENCE, licence)));
        }
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].startsWith("## ")) PhoneUi.section(this, box, parts[i].substring(3));
            else PhoneUi.paragraph(this, box, parts[i].trim()).setTextIsSelectable(true);
        }
    }

    private String read(String file) {
        try (InputStream stream = getAssets().open("licences/" + file)) {
            ByteArrayOutputStream text = new ByteArrayOutputStream();
            byte[] part = new byte[8_192];
            for (int read; (read = stream.read(part)) >= 0; ) text.write(part, 0, read);
            return new String(text.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
