package vn.nam.wearbridge;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A round watch with an invented pairing page, so the user knows which two things to look for. */
final class PairingFace extends LinearLayout {
    static final int SIZE = 200;
    static final String CODE = "123456", ADDRESS = "192.168.1.20:37123";
    private final Context watch;

    PairingFace(Context context) {
        super(context);
        // The watch has its own font scale.
        Configuration plain = new Configuration(context.getResources().getConfiguration());
        plain.fontScale = 1;
        watch = context.createConfigurationContext(plain);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        GradientDrawable face = new GradientDrawable();
        face.setShape(GradientDrawable.OVAL);
        face.setColor(Color.BLACK);
        face.setStroke(Ui.px(context, 1), 0xff7d938b);
        setBackground(face);
        line("Mã ghép nối", 13, 0xffb9c9c3);
        line(CODE, 28, Color.WHITE);
        line("Địa chỉ IP và cổng", 13, 0xffb9c9c3);
        line(ADDRESS, 15, Color.WHITE);
        setContentDescription("Hình mẫu: trang ghép nối trên đồng hồ hiện mã 6 chữ số, bên dưới là địa chỉ và cổng");
    }

    private void line(String text, int size, int color) {
        TextView view = new TextView(watch);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, Ui.px(watch, 2), 0, Ui.px(watch, 2));
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(view);
    }
}
