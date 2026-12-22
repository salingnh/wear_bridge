# Thử Messenger Telecom trên S24 và Watch8

Cài cặp APK RC17 để thử Telecom cùng giao diện Watch8 mới. Cặp thử độc lập trước đó có versionName `0.2.0-rc.15-telecom.1`. Đây là một cuộc gọi **do Wear Bridge đăng ký** trong Android Telecom. Danh tính, cuộc gọi và thông báo của Messenger vẫn thuộc Messenger.

## API và phạm vi

- Phone dùng `PhoneAccount.CAPABILITY_SELF_MANAGED`, `TelecomManager.addNewIncomingCall` và `ConnectionService`. Quyền mới duy nhất là `MANAGE_OWN_CALLS`. Service yêu cầu caller có quyền hệ thống `BIND_TELECOM_CONNECTION_SERVICE`. Phương án tự quản lý giữ tài khoản riêng và không cần đưa Wear Bridge thành trình gọi mặc định hay thêm quyền Bluetooth. Android cho phép thiết bị đeo điều khiển qua Telecom, nhưng màn nào hiển thị là quyết định của ứng dụng gọi hệ thống và tích hợp thiết bị. [Android ConnectionService](https://developer.android.com/reference/android/telecom/ConnectionService)
- Core-Telecom cung cấp API cho ứng dụng VoIP, bọc `ConnectionService` và API giao dịch từ Android 14. Thử trực tiếp `ConnectionService` nhằm giữ một đường API Java qua các SDK khi Wear Bridge chỉ chuyển tiếp thao tác nguồn. Chưa đo Core-Telecom hoặc `ConnectionService` với Samsung Watch8, nên chưa có kết luận về khả năng xuất hiện của từng API. [Core-Telecom](https://developer.android.com/develop/connectivity/telecom/voip-app/telecom)
- Bật tùy chọn **Thử cuộc gọi Messenger qua Telecom (Wear Bridge)** cùng nguồn **Messenger** và tắt **Chỉ chẩn đoán**. Công tắc thử nghiệm mặc định tắt. Chỉ CallStyle đến của Messenger có hai PendingIntent khác nhau, cùng package và UID nguồn, mới được thử. Wear Bridge gửi tên từ `Person` khi có và giữ địa chỉ gọi ở trạng thái chưa biết.
- Giữ cảnh báo gốc và thẻ Data Layer, kể cả khi thiếu API, Telecom từ chối hoặc đã có cuộc thử. Có thể thấy cảnh báo song song trên Samsung. Nhận hoặc Từ chối được kiểm lại trên thông báo đang tồn tại rồi gửi tối đa một thao tác nguồn giữa hai đường Wear Bridge. Khi khóa máy, thao tác Telecom chỉ được chuyển nếu khớp duy nhất một nút nguồn không yêu cầu xác thực và PendingIntent không mở Activity. Quy tắc khởi chạy Activity của RC15 vẫn được áp dụng.
- `PendingIntent.send` chỉ chứng minh Wear Bridge đã chuyển thao tác. Để chuyển sang trạng thái Active, cần CallStyle đang diễn ra cùng notification key, thời điểm nguồn và định danh `Person`, có PendingIntent cúp cùng package/UID sau khi Wear Bridge đã gửi Nhận. Thiếu bằng chứng thì cuộc gọi thử đóng khi trạng thái nguồn đổi. Cửa sổ thử tối đa 30 giây từ lúc đăng ký, kể cả sau khi nhận. Cúp qua Telecom cần còn trong cửa sổ này và nguồn vẫn có nút cúp đã xác minh.
- Wear Bridge không phát nhạc chuông, không cầu nối âm thanh và không điều khiển đường âm thanh. Kiểm tra thực tế xem Messenger và Samsung đưa âm thanh đến đâu.

## Chuẩn bị

1. Dùng hai APK đã kiểm SHA-256 và cùng chứng thư RC15. Cài nâng cấp trên đúng S24 và Watch8, mở Wear Bridge trên cả hai rồi kiểm tra đúng một đồng hồ ở gần trên Data Layer.
2. Trên S24, bật Truy cập thông báo cho Wear Bridge, bật nguồn Messenger và tắt Chỉ chẩn đoán. Giữ nguyên cài đặt Messenger, thông báo Samsung và màn hình khóa trong loạt đối chứng. Dùng tài khoản thử và tên thử. Ghi Android/One UI, Wear OS/One UI Watch, phiên bản Messenger, cách kết nối và trạng thái khóa từng lượt.
3. Chạy đối chứng khi công tắc Telecom tắt. Sau đó bật và dùng cuộc gọi thoại mới cho từng thao tác. Để đo khóa, khóa S24 bằng cơ chế khóa thực tế, xác nhận thiết bị đã khóa trước khi bên kia gọi. Ghi tình trạng màn hình Watch8 cùng lúc.

## Ma trận kiểm thử

| Ca | Thao tác | Kết quả cần ghi |
|---|---|---|
| T1 | Tắt Telecom, Messenger gọi thoại khi S24 mở khóa rồi khi khóa | Cảnh báo Messenger, thẻ Wear Bridge và kết quả Nhận/Từ chối khi tắt Telecom làm đối chứng. |
| T2 | Bật Telecom, gọi khi S24 mở khóa rồi khi khóa, để chuông ít nhất 10 giây | Ghi chính xác màn phone/watch, chủ thể hiển thị, có tên thử hay tên chung, số lần rung/hiện, thời điểm xuất hiện và cảnh báo gốc còn hay mất. Xem trạng thái Telecom trên phone sau lượt thử. |
| T3 | Gọi mới và Nhận từ màn Samsung nếu có. Lặp với S24 mở/khóa. Thử ấn nhanh trên thẻ Wear Bridge trong cùng một lượt | Ghi màn nhận lệnh, trạng thái Messenger và kết quả người gọi thực sự nghe/thấy. Nếu khóa chặn, ghi trạng thái và thử lại sau khi mở khóa. Sau khi nghe được hai chiều, ghi mic/loa thực tế trên S24, Watch8 hoặc tai nghe. |
| T4 | Gọi mới và Từ chối từ màn Samsung nếu có, lặp mở/khóa | Ghi người gọi nhận kết quả từ chối, tiếp tục đổ chuông hay chuyển nhỡ. So sánh cảnh báo/thẻ còn lại. |
| T5 | Nhận xong, cúp từ Samsung trong cửa sổ thử nếu có nút. Lặp bằng cúp từ Messenger và cúp từ người gọi | Ghi bên nào kết thúc thật, khi nào màn Samsung/thẻ biến mất và âm thanh dừng. Ghi riêng khi không có bằng chứng trạng thái đang diễn ra hoặc nút cúp không hiện. |
| T6 | Người gọi hủy lúc đang đổ chuông, để cuộc gọi thử quá 30 giây, và tắt công tắc Telecom lúc đang đổ chuông | Ba lượt riêng. Cuộc gọi Wear Bridge đóng, thao tác muộn không gửi từ Telecom. Thông báo gốc vẫn do Messenger quản lý. |
| T7 | Gọi SIM hoặc gọi từ một nguồn OTT đã bật. Thử cả khi đang có cuộc thử Messenger | Ghi cảnh báo và thao tác của cuộc khác. Không có đăng ký Wear Bridge mới từ SIM/OTT khác. Nếu hệ thống từ chối thử Messenger, xác minh thẻ Data Layer còn hoạt động. |

Ghi kết quả theo từng lượt, ví dụ `T3 / khóa / màn hệ thống Watch8 có tên / Nhận bị chặn / người gọi vẫn đổ chuông / audio chưa đo`. Tránh ghi tên thật, số, nội dung thông báo hoặc đính kèm dump chứa dữ liệu cá nhân.

## Phạm vi bằng chứng

Unit test mô phỏng thông báo CallStyle, PendingIntent, callback Telecom và đối đầu thao tác Data Layer. Các màn Samsung thực tế, nhân đôi cảnh báo, lockscreen, liên kết âm thanh và kết quả phía người gọi vẫn cần cặp S24–Watch8 thật.
