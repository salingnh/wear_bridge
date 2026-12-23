package vn.nam.wearbridge;

import android.app.Activity;
import android.content.Intent;
import android.widget.LinearLayout;
import java.util.List;

/** The two ways to show the caller's name, what the owner has granted, and which one is in use. */
public final class CallerSetupActivity extends Activity {
    @Override protected void onResume() {
        super.onResume();
        List<CallerWay> granted = CallerWay.granted(this);
        LinearLayout box = WatchUi.screen(this);
        WatchUi.heading(this, box, "Tên trên màn gọi");
        WatchUi.caption(this, box, granted.isEmpty() ? "Chưa bật. Cần một trong hai cách dưới đây."
                : "Đang dùng: " + granted.get(0).label);
        for (CallerWay way : CallerWay.values()) {
            String state = !granted.contains(way) ? "Chưa cấp" : way == granted.get(0) ? "Đã cấp · Đang dùng" : "Đã cấp · Dự phòng";
            WatchUi.row(this, box, way.label, state, () -> startActivity(CallerGuideActivity.open(this, way)));
        }
        WatchUi.note(this, box, "Chỉ một cách hiện tên mỗi lúc. Nếu cấp cả hai, Quyền phủ được dùng trước.");
        WatchUi.note(this, box, "Tên chỉ hiện khi đồng hồ đã mở khóa và mất khi hết reo.");
    }
}
