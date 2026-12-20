package vn.nam.wearbridge;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import java.io.ByteArrayOutputStream;

final class DemoImage {
    static byte[] jpeg() {
        Bitmap bitmap = Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(0xff12385b);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xff71e4be);
        canvas.drawCircle(120, 65, 40, paint);
        paint.setTextSize(20);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("WEAR TEST", 120, 140, paint);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        return bitmap.compress(Bitmap.CompressFormat.JPEG, 72, bytes) ? bytes.toByteArray() : null;
    }
}
