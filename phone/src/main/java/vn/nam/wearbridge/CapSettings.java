package vn.nam.wearbridge;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.SeekBar;
import android.widget.Space;
import android.widget.TextView;
import java.util.EnumMap;
import java.util.Map;

/** The part of the caller name screen that sets its height and background. */
final class CapSettings {
    /** A finger on the slider passes several steps. Only the one it stays on goes to the watch. */
    private static final long SETTLE = 400;
    private static final int IN_A_ROW = 4;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable send = this::sendNow;
    private final Activity activity;
    private final WatchFace face;
    private final TextView height, caution, hint, status;
    private final SeekBar slider;
    private final Map<CapTheme, TextView> themes = new EnumMap<>(CapTheme.class);
    private CapStyle style;
    private boolean unsent;

    CapSettings(Activity activity, LinearLayout box) {
        this.activity = activity;
        style = CapStyle.load(PhoneState.config(activity));
        // An earlier attempt may have failed. An unchanged item costs nothing.
        unsent = CapStyle.saved(PhoneState.config(activity));

        PhoneUi.section(activity, box, "Giao diện băng tên");
        LinearLayout card = PhoneUi.card(activity, box);
        PhoneUi.padded(activity, card);
        face = new WatchFace(activity);
        int size = Ui.px(activity, WatchFace.SIZE);
        LinearLayout.LayoutParams middle = new LinearLayout.LayoutParams(size, size);
        middle.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(face, middle);
        TextView note = PhoneUi.text(activity, card, "Tên và màn hình cuộc gọi chỉ để minh họa.", 14, R.color.text_muted);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, Ui.px(activity, 8), 0, Ui.px(activity, 8));

        height = PhoneUi.paragraph(activity, card, "");
        slider = new SeekBar(activity);
        slider.setMax((CapStyle.HIGHEST - CapStyle.LOWEST) / CapStyle.STEP);
        slider.setMinimumHeight(Ui.px(activity, 48));
        slider.setContentDescription("Độ cao băng tên");
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean byOwner) {
                if (byOwner) choose(new CapStyle(CapStyle.LOWEST + progress * CapStyle.STEP, style.theme()));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        card.addView(slider, new LinearLayout.LayoutParams(-1, -2));
        caution = PhoneUi.text(activity, card, "Trên " + CapStyle.STANDARD + "% chưa được thử với cuộc gọi thật. "
                + "Nếu băng tên che nút trên đồng hồ, hãy giảm độ cao.", 14, R.color.text_muted);

        PhoneUi.paragraph(activity, card, "**Nền**").setPadding(0, Ui.px(activity, 12), 0, Ui.px(activity, 4));
        LinearLayout row = null;
        for (CapTheme theme : CapTheme.values()) {
            if (theme.ordinal() % IN_A_ROW == 0) {
                row = new LinearLayout(activity);
                card.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            themes.put(theme, swatch(row, theme));
        }
        for (int i = CapTheme.values().length; i % IN_A_ROW != 0; i++) row.addView(new Space(activity), new LinearLayout.LayoutParams(0, -1, 1));

        hint = PhoneUi.text(activity, card, "", 14, R.color.text_muted);
        hint.setPadding(0, Ui.px(activity, 6), 0, 0);

        PhoneUi.primary(activity, box, "Xem thử trên đồng hồ", this::tryOnWatch);
        status = PhoneUi.text(activity, box, "", 15, R.color.text);
        status.setPadding(0, Ui.px(activity, 10), 0, 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setVisibility(View.GONE);
        PhoneUi.secondary(activity, box, "Về mặc định", () -> choose(CapStyle.DEFAULT));
        render();
        sendNow();
    }

    private void choose(CapStyle next) {
        if (next.equals(style)) return;
        style = next;
        style.save(PhoneState.config(activity));
        unsent = true;
        handler.removeCallbacks(send);
        handler.postDelayed(send, SETTLE);
        PhoneUi.set(status, "");
        render();
    }

    void sendNow() {
        handler.removeCallbacks(send);
        if (!unsent) return;
        unsent = false;
        CapSync.send(activity, style, () -> {
            unsent = true;
            PhoneUi.set(status, "Chưa chuyển được lựa chọn cho đồng hồ. Mở lại màn này để thử lại.");
        });
    }

    private void tryOnWatch() {
        sendNow();
        PhoneUi.set(status, "Đang gửi đến đồng hồ…");
        CapStyle shown = style;
        // An answer about an earlier choice says nothing about the present one.
        CapSync.tryOnWatch(activity, style, text -> { if (shown.equals(style)) PhoneUi.set(status, text); });
    }

    private void render() {
        face.show(style);
        height.setText(Ui.bold("**Độ cao:** " + style.cover() + "% màn hình"
                + (style.cover() == CapStyle.STANDARD ? " (mặc định)" : "")));
        slider.setProgress((style.cover() - CapStyle.LOWEST) / CapStyle.STEP);
        slider.setStateDescription(style.cover() + "%");
        caution.setVisibility(style.cover() > CapStyle.STANDARD ? View.VISIBLE : View.GONE);
        PhoneUi.set(hint, switch (style.theme()) {
            case APP -> "Màu theo ứng dụng gọi đến. Ứng dụng chưa có màu riêng dùng nền " + CapStyle.DEFAULT.theme().label + ".";
            case PICTURE -> "Ảnh đi kèm cuộc gọi được làm mờ và tối đi. Cuộc gọi không có ảnh dùng nền " + CapStyle.DEFAULT.theme().label + ".";
            default -> "";
        });
        themes.forEach((theme, view) -> view.setSelected(theme == style.theme()));
    }

    private TextView swatch(LinearLayout row, CapTheme theme) {
        TextView view = new TextView(activity) {
            @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName(RadioButton.class.getName());
                info.setCheckable(true);
                info.setChecked(isSelected());
            }

            @Override public void setSelected(boolean selected) {
                super.setSelected(selected);
                setTextColor(activity.getColor(selected ? R.color.accent : R.color.text));
                GradientDrawable frame = new GradientDrawable();
                frame.setCornerRadius(Ui.px(activity, 14));
                if (selected) frame.setStroke(Ui.px(activity, 3), activity.getColor(R.color.accent));
                setBackground(frame);
            }
        };
        int width = Ui.px(activity, 60), tall = Ui.px(activity, 44), around = Ui.px(activity, 7);
        BitmapDrawable sample = new BitmapDrawable(activity.getResources(), rounded(
                theme.draw(width, width * 2, tall, false, CapDemo.APP, CapDemo.picture()), Ui.px(activity, 8)));
        sample.setBounds(0, 0, width, tall);
        view.setCompoundDrawables(null, sample, null, null);
        view.setCompoundDrawablePadding(Ui.px(activity, 4));
        view.setText(theme.label);
        view.setTextSize(12);
        view.setGravity(Gravity.CENTER_HORIZONTAL);
        view.setPadding(0, around, 0, around);
        view.setOnClickListener(pressed -> choose(new CapStyle(style.cover(), theme)));
        row.addView(view, new LinearLayout.LayoutParams(0, -1, 1));
        return view;
    }

    private static Bitmap rounded(Bitmap picture, int corner) {
        Bitmap result = Bitmap.createBitmap(picture.getWidth(), picture.getHeight(), Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(result).drawRoundRect(0, 0, picture.getWidth(), picture.getHeight(), corner, corner, paint);
        return result;
    }
}
