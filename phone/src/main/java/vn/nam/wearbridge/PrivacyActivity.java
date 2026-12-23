package vn.nam.wearbridge;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;

/** The privacy policy. docs/privacy/index.html holds the same text, and a test compares the two. */
public final class PrivacyActivity extends Activity {
    /** The place of the part about the caller's name. */
    private static final int CALLER_NAME = 3;
    /** A heading, then its paragraphs. */
    private static final String[][] POLICY = {
            {"Phạm vi",
                    "Chính sách này áp dụng cho Wear Bridge trên điện thoại Android và đồng hồ Wear OS. Wear Bridge chuyển thông báo của các ứng dụng bạn bật sang đồng hồ, và chuyển câu trả lời hoặc thao tác cuộc gọi của bạn về điện thoại."},
            {"Dữ liệu được đọc",
                    "Khi bạn cấp quyền đọc thông báo, Android đưa thông báo của mọi ứng dụng cho Wear Bridge, kể cả khi Wear Bridge đang đóng. Thông báo của ứng dụng bạn chưa bật bị bỏ qua ngay, không được lưu hay chuyển đi.",
                    "Với ứng dụng bạn bật, Wear Bridge đọc tên ứng dụng, tên người gửi hoặc người gọi (có thể là số điện thoại), tên nhóm chat, nội dung và thời gian của tin, ảnh trong thông báo, ảnh đại diện và trạng thái cuộc gọi.",
                    "Khi bạn chia sẻ một ảnh với Wear Bridge, ứng dụng đọc ảnh đó để tạo ảnh thu nhỏ. Khi bạn trả lời từ đồng hồ, ứng dụng xử lý câu trả lời để ứng dụng gốc gửi đi.",
                    "Wear Bridge không đọc danh bạ, nhật ký cuộc gọi, vị trí hay dữ liệu riêng của ứng dụng khác."},
            {"Dữ liệu được chuyển",
                    "Dữ liệu chỉ được chuyển giữa điện thoại và đồng hồ đã ghép của bạn, qua Wear OS Data Layer của Google Play services. Tin nhắn được rút gọn còn tối đa 500 ký tự và ảnh được thu nhỏ. Lựa chọn về giao diện băng tên cũng được chuyển sang đồng hồ theo cách này, cùng với hình nền và phông chữ bạn chọn.",
                    "Khi có Bluetooth, dữ liệu đi thẳng giữa hai thiết bị. Khi không có, dữ liệu có thể đi qua máy chủ của Google. Theo tài liệu của Google, phần đó được mã hóa đầu cuối.",
                    "Wear Bridge không có máy chủ riêng, tài khoản, quảng cáo hay công cụ phân tích. Wear Bridge không bán dữ liệu."},
            {"Tên người gọi trên đồng hồ",
                    "Nếu bạn bật, đồng hồ hiện tên người gọi và tên ứng dụng phía trên màn hình cuộc gọi. Có hai cách và mỗi lúc chỉ một cách được dùng: quyền hiển thị trên ứng dụng khác, hoặc dịch vụ trợ năng. Nếu bạn chọn nền Ảnh người gọi, ảnh đại diện đi kèm cuộc gọi được làm mờ để làm nền, không có dữ liệu nào được gửi thêm.",
                    "Dịch vụ trợ năng chỉ được dùng để hiện tên. Dịch vụ không yêu cầu nội dung màn hình, không nhận thao tác chạm hay phím bấm, không bấm nút thay bạn và không thu thập hay gửi dữ liệu.",
                    "Tên chỉ hiện khi đồng hồ đã mở khóa và mất khi cuộc gọi hết reo. Bạn có thể tắt dịch vụ trong phần Trợ năng của đồng hồ."},
            {"Lưu giữ",
                    "Wear Bridge không ghi tin nhắn, ảnh hay tên người gọi vào bộ nhớ lưu trữ. Dữ liệu chỉ nằm trong bộ nhớ tạm khi ứng dụng chạy và trong thông báo trên đồng hồ. Thông báo tin nhắn tự gỡ sau 5 phút, thông báo cuộc gọi chậm nhất sau 90 giây.",
                    "Thiết bị chỉ lưu các lựa chọn của bạn, như ứng dụng nào được bật và giao diện băng tên. Đồng hồ giữ thêm hình nền và phông chữ của giao diện đó. Hình nền này không chứa ảnh người gọi. Android có thể giữ lịch sử thông báo theo cài đặt của thiết bị, và ứng dụng gốc giữ tin nhắn theo chính sách của họ."},
            {"Quyền kiểm soát của bạn",
                    "Bạn có thể tắt từng ứng dụng trong Wear Bridge, thu hồi quyền đọc thông báo trên điện thoại, tắt thông báo của Wear Bridge trên đồng hồ, và xóa dữ liệu hoặc gỡ Wear Bridge trên từng thiết bị."},
    };

    /** With the part about switching the permission on from the phone, when this build can do that. */
    static List<String[]> policy() {
        List<String[]> policy = new ArrayList<>(List.of(POLICY));
        if (OverlayGrant.AVAILABLE) policy.add(CALLER_NAME + 1, OverlayGrant.privacy());
        return policy;
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout box = PhoneUi.screen(this, "Quyền riêng tư");
        for (String[] part : policy()) {
            PhoneUi.section(this, box, part[0]);
            for (int i = 1; i < part.length; i++) PhoneUi.paragraph(this, box, part[i]);
        }
        String url = getString(R.string.privacy_url);
        if (!url.isEmpty()) PhoneUi.secondary(this, box, "Mở bản trên web", () -> open(url));
        PhoneUi.link(this, box, "Đọc lại giải thích quyền đọc thông báo", () -> startActivity(new Intent(this, ConsentActivity.class)));
        PhoneUi.link(this, box, "Giấy phép phông chữ", () -> startActivity(new Intent(this, FontLicencesActivity.class)));
        OverlayGrant.licences(this, box);
    }

    private void open(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException noBrowser) {
            // The whole text is on this screen.
        }
    }
}
