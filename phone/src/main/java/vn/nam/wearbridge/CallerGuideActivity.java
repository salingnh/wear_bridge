package vn.nam.wearbridge;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** How to show the caller's name above the call screen of the watch. The watch has the same steps in short. */
public final class CallerGuideActivity extends Activity {
    static final String COMMAND = "appops set vn.nam.wearbridge SYSTEM_ALERT_WINDOW allow";

    private CapSettings look;

    @Override protected void onStop() {
        look.sendNow();
        super.onStop();
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = PhoneUi.screen(this, "Tên người gọi trên đồng hồ");
        look = new CapSettings(this, box);

        PhoneUi.section(this, box, "Cách bật trên đồng hồ");
        PhoneUi.paragraph(this, box, "Với cuộc gọi từ ứng dụng như Messenger hay Zalo, màn hình cuộc gọi của đồng hồ có thể chỉ hiện "
                + "một dãy số. Wear Bridge hiện tên người gọi ở phía trên màn hình đó, sau khi bạn bật **một trong hai cách** dưới đây.");

        PhoneUi.section(this, box, "Cách 1: Trợ năng, bật ngay trên đồng hồ");
        LinearLayout first = card(box);
        steps(first, "Trên đồng hồ, mở **Wear Bridge** và chạm biểu tượng **Cài đặt** ở cuối danh sách.",
                "Chọn **Tên trên màn gọi**, rồi **Trợ năng**.",
                "Chạm **Mở Trợ năng**, đọc giải thích rồi chọn **Đồng ý**.",
                "Kéo xuống và chọn **Wear Bridge: tên người gọi**.",
                "Gạt công tắc để bật, rồi chấp nhận cảnh báo của đồng hồ.");
        PhoneUi.paragraph(this, first, "**Vì sao có cảnh báo?** Đồng hồ dùng chung một cảnh báo cho mọi dịch vụ trợ năng, kể cả dịch vụ "
                + "không đọc gì. Dịch vụ của Wear Bridge chỉ hiện tên. Nó không yêu cầu nội dung màn hình hay thao tác của bạn.");

        PhoneUi.section(this, box, OverlayGrant.AVAILABLE ? "Cách 2: Quyền phủ, bật từ điện thoại" : "Cách 2: Quyền phủ, có thể cần chạy lệnh");
        LinearLayout second = card(box);
        PhoneUi.paragraph(this, second, "Trên đồng hồ, mở **Cài đặt → Tên trên màn gọi → Quyền phủ**. Nếu đồng hồ có trang cấp quyền, "
                + "Wear Bridge sẽ mở trang đó.");
        if (OverlayGrant.AVAILABLE) {
            PhoneUi.paragraph(this, second, "**Galaxy Watch8 không có trang này.** Wear Bridge trên điện thoại bật giúp bạn qua Wi-Fi. "
                    + "Bạn bật **Gỡ lỗi không dây** trên đồng hồ và nhập mã 6 chữ số, không phải gõ lệnh.");
            PhoneUi.primary(this, second, "Bật quyền từ điện thoại", () -> OverlayGrant.open(this));
            PhoneUi.section(this, box, "Nếu không bật được: chạy lệnh");
            PhoneUi.paragraph(this, box, "Cách cuối cùng là tự chạy một lệnh ADB, từ máy tính hoặc từ một ứng dụng khác trên điện thoại. "
                    + "Cả hai đều cần bật **Gỡ lỗi không dây** trên đồng hồ.");
        } else {
            PhoneUi.paragraph(this, second, "**Galaxy Watch8 không có trang này.** Cách nâng cao là chạy một lệnh ADB, từ máy tính hoặc từ điện thoại. "
                    + "Cả hai đều cần bật **Tùy chọn nhà phát triển** rồi **Gỡ lỗi không dây** trên đồng hồ.");
        }

        PhoneUi.section(this, box, "Chạy lệnh từ máy tính");
        LinearLayout computer = card(box);
        steps(computer, "Kết nối ADB từ máy tính đến đồng hồ.",
                "Chạy lệnh dưới đây. Nếu máy tính đang nối nhiều thiết bị, thêm **-s** và địa chỉ của đồng hồ sau **adb**.");
        command(computer, "adb shell " + COMMAND, "Chép lệnh cho máy tính");
        steps(computer, 3, "Tắt **Gỡ lỗi không dây** trên đồng hồ khi xong.");

        PhoneUi.section(this, box, "Chạy lệnh từ điện thoại");
        LinearLayout phone = card(box);
        PhoneUi.paragraph(this, phone, "Cần một ứng dụng kết nối được với đồng hồ qua Gỡ lỗi không dây và chạy được lệnh ADB shell.");
        steps(phone, "Kết nối điện thoại và đồng hồ vào cùng một mạng Wi-Fi.",
                "Trên đồng hồ, mở **Gỡ lỗi không dây** và chọn **Ghép nối thiết bị mới**.",
                "Trong ứng dụng đó, ghép nối bằng địa chỉ và mã 6 chữ số đang hiện trên đồng hồ.",
                "Quay lại trang chính của **Gỡ lỗi không dây** trên đồng hồ. Kết nối bằng địa chỉ và cổng ở trang này, khác với lúc ghép nối.",
                "Dán và chạy lệnh dưới đây. Lệnh này không có **adb shell** ở đầu.");
        command(phone, COMMAND, "Chép lệnh cho điện thoại");
        steps(phone, 6, "Tắt **Gỡ lỗi không dây** trên đồng hồ khi xong.");

        PhoneUi.section(this, box, "Nếu bật cả hai");
        PhoneUi.paragraph(this, box, "Chỉ một cách hiện tên mỗi lúc và **Quyền phủ được dùng trước**. Hai cách "
                + "trông giống nhau. Với Quyền phủ, chạm hoặc vuốt bắt đầu trên dải tên không tới màn hình cuộc gọi. "
                + "Phần bên dưới dải vẫn dùng bình thường.");
        PhoneUi.paragraph(this, box, "Với cả hai cách, tên chỉ hiện khi đồng hồ đã mở khóa và mất khi hết reo.");

        PhoneUi.section(this, box, "Khi nào mất quyền");
        PhoneUi.paragraph(this, box, "Gỡ Wear Bridge khỏi đồng hồ sẽ mất cả hai quyền và phải bật lại. Cập nhật ứng dụng thì vẫn giữ.");
    }

    private LinearLayout card(LinearLayout box) {
        LinearLayout card = PhoneUi.card(this, box);
        PhoneUi.padded(this, card);
        return card;
    }

    private void command(LinearLayout box, String command, String label) {
        TextView view = PhoneUi.paragraph(this, box, command);
        view.setTypeface(Typeface.MONOSPACE);
        view.setTextIsSelectable(true);
        PhoneUi.primary(this, box, label, () -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("ADB", command));
            Toast.makeText(this, "Đã chép lệnh", Toast.LENGTH_SHORT).show();
        });
    }

    private void steps(LinearLayout box, String... steps) {
        steps(box, 1, steps);
    }

    private void steps(LinearLayout box, int first, String... steps) {
        for (int i = 0; i < steps.length; i++) PhoneUi.paragraph(this, box, "**" + (first + i) + ".** " + steps[i]);
    }
}
