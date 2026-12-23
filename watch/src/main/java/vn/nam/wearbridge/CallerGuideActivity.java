package vn.nam.wearbridge;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.widget.LinearLayout;

/** Step by step: how to grant one of the two ways on this watch. */
public final class CallerGuideActivity extends Activity {
    private static final String WAY = "way", WEAR_SETTINGS = "com.google.android.apps.wearable.settings";

    static Intent open(Context context, CallerWay way) {
        return new Intent(context, CallerGuideActivity.class).putExtra(WAY, way.name());
    }

    @Override protected void onResume() {
        super.onResume();
        CallerWay way = CallerWay.valueOf(getIntent().getStringExtra(WAY));
        LinearLayout box = WatchUi.screen(this);
        WatchUi.heading(this, box, way.label);
        boolean granted = CallerWay.granted(this).contains(way);
        WatchUi.caption(this, box, granted ? "Đã cấp" : "Chưa cấp");
        if (way == CallerWay.ACCESSIBILITY) accessibility(box, granted);
        else overlay(box);
    }

    private void accessibility(LinearLayout box, boolean granted) {
        steps(box, "Chạm **Mở Trợ năng** bên dưới, đọc giải thích rồi chọn **Đồng ý**.",
                "Kéo xuống và chọn **Wear Bridge: tên người gọi**.",
                "Gạt công tắc để bật, rồi chấp nhận cảnh báo của đồng hồ.");
        WatchUi.action(this, box, "Mở Trợ năng", WatchUi.MINT, () -> {
            // The owner reads what the service does before every first step towards switching it on.
            if (granted) CallerConsentActivity.openAccessibility(this);
            else startActivity(new Intent(this, CallerConsentActivity.class));
        });
        WatchUi.section(this, box, "Vì sao có cảnh báo?");
        WatchUi.paragraph(this, box, "Đồng hồ dùng chung một cảnh báo cho mọi dịch vụ trợ năng, kể cả dịch vụ không đọc gì. "
                + "Wear Bridge không yêu cầu nội dung màn hình hay thao tác của bạn.");
        WatchUi.row(this, box, "Dịch vụ này làm gì?", "", () -> startActivity(new Intent(this, CallerConsentActivity.class)));
    }

    private void overlay(LinearLayout box) {
        Intent page = overlayPage();
        if (page == null) {
            WatchUi.paragraph(this, box, "Đồng hồ này không có trang cài đặt để bật quyền phủ. Cách dễ hơn là dùng Trợ năng.");
            WatchUi.section(this, box, "Cách nâng cao");
            WatchUi.paragraph(this, box, "Cấp quyền bằng một lệnh, chạy từ máy tính hoặc từ một ứng dụng trên điện thoại. Xem các bước và chép lệnh trong Wear Bridge trên điện thoại, "
                    + "mục **Tên người gọi trên đồng hồ**.");
        } else {
            steps(box, "Chạm **Mở trang cấp quyền** bên dưới.", "Bật công tắc cho **Wear Bridge**.");
            WatchUi.action(this, box, "Mở trang cấp quyền", WatchUi.MINT, () -> startActivity(page));
        }
        WatchUi.section(this, box, "Khi nào mất quyền?");
        WatchUi.paragraph(this, box, "Gỡ Wear Bridge khỏi đồng hồ sẽ mất quyền này. Cập nhật ứng dụng thì vẫn giữ.");
    }

    private void steps(LinearLayout box, String... steps) {
        for (int i = 0; i < steps.length; i++) WatchUi.paragraph(this, box, "**" + (i + 1) + ".** " + steps[i]);
    }

    /** The system page that grants the overlay, or null when this watch has none. */
    private Intent overlayPage() {
        Intent page = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", getPackageName(), null));
        ComponentName target = page.resolveActivity(getPackageManager());
        // The Wear OS settings app accepts this intent only to say that the permission is not available.
        return target == null || WEAR_SETTINGS.equals(target.getPackageName()) ? null : page;
    }
}
