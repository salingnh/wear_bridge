package vn.nam.wearbridge;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

/** An invented caller for the preview on both devices. */
final class CapDemo {
    static final String NAME = "Nguyễn Thị Minh Anh", APP = "Điện thoại";

    /** Stands in for a caller's picture: a person in front of an evening sky. */
    static Bitmap picture() {
        Bitmap bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.drawColor(0xff2a7fb8);
        paint.setColor(0xfff2a03d);
        canvas.drawRect(0, 40, 96, 96, paint);
        paint.setColor(0xff3c8c5a);
        canvas.drawRect(0, 70, 96, 96, paint);
        paint.setColor(0xff4a1f2e);
        canvas.drawCircle(50, 36, 25, paint);
        paint.setColor(0xfff0b48c);
        canvas.drawOval(34, 22, 66, 62, paint);
        paint.setColor(0xffc72f62);
        canvas.drawOval(16, 62, 84, 130, paint);
        return bitmap;
    }
}
