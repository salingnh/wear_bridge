# Môi trường kiểm thử Wear Bridge

## 1. Chuẩn bị cặp Galaxy S24 Ultra và Watch8

1. Ghép Watch8 với S24 Ultra trong Galaxy Wearable và giữ Bluetooth bật. Để sẵn một tài khoản hoặc điện thoại phụ làm người gửi, người gọi và người nhận trả lời. Dùng tên thử và ảnh không chứa thông tin cá nhân.
2. Bật USB debugging trên S24, cắm cáp dữ liệu rồi cấp quyền cho máy phát triển. Trên Watch8, bật Wireless debugging. Dùng cổng ghép cho `adb pair` và cổng kết nối hiển thị ở màn hình Wireless debugging cho `adb connect`. Đây là kết nối từ máy phát triển phục vụ cài đặt. [Gỡ lỗi Wear OS qua Wi-Fi](https://developer.android.com/training/wearables/get-started/debug-wifi)
3. Chạy `adb devices -l`. Cả hai thiết bị phải ở trạng thái `device`. Build hai APK và chạy script theo [README](README.md). Script kiểm tra tính năng Android Wear của thiết bị thứ hai và từ chối vai trò bị đảo.
4. Mở Wear Bridge trên Watch8, bấm **Cho phép thông báo**. Trên S24, mở Wear Bridge và cấp **Truy cập thông báo**. Giữ **Chỉ chẩn đoán, không chuyển tin thật** trong hai bước kiểm thử giả.
5. Để phân biệt thông báo do Wear Bridge tạo với thông báo nhân bản sẵn của Samsung, kiểm tra tên app trên đồng hồ. Nếu cần cô lập trong bước thử app thật, có thể tắt riêng kênh chuyển thông báo của nguồn đó sang đồng hồ trong Galaxy Wearable và bật lại sau khi thử. Giữ thông báo của nguồn trên điện thoại.

Nếu chưa có Watch8, có thể dùng Android Studio Device Manager. Tạo một AVD Android có Google Play và một AVD Wear OS 6, rồi chạy **Pair Wearable**. Tiếp tục các bước với hai serial ADB. Kết quả AVD xác minh luồng chung. Hành vi One UI, ứng dụng Samsung, SIM và các app OTT cần chạy riêng trên cặp thật. [Ghép thiết bị với Wear OS Emulator](https://developer.android.com/training/wearables/get-started/connect-phone)

## 2. Kiểm thử dữ liệu giả trên bản debug

| Mã | Thao tác trên S24 | Kết quả cần thấy |
| --- | --- | --- |
| T00 | Trên Watch8, bấm **Thử ảnh trên đồng hồ** | Đồng hồ tự đăng tin của Minh. Chạm thẻ để xem ảnh WEAR TEST. Ca này chạy được trên đồng hồ hoặc AVD riêng lẻ |
| T01 | **Kiểm tra đồng hồ ở gần** | Có đúng một đồng hồ tương thích ở gần |
| T02 | **Gửi cuộc gọi giả**, rồi **Kết thúc cuộc gọi giả** | Watch8 hiện Lan (giả) và đóng cảnh báo khi nhận sự kiện kết thúc |
| T03 | **Gửi tin chữ giả**, rồi **Gửi ảnh giả** | Watch8 hiện người gửi và chữ. Chạm thông báo ảnh để mở và thấy ảnh WEAR TEST |
| T04 | **Đăng cuộc gọi Android thử**, rồi **Kết thúc cuộc gọi Android thử** | Khi kho thông báo Android đăng CallStyle, app đọc tên Lan và đóng cảnh báo khi thông báo bị hủy |
| T05 | **Đăng tin chữ có trả lời**. Chọn **Đã nhận** trên Watch8 | Đồng hồ hiện Minh và chữ có dấu. Đồng hồ nhận xác nhận từ S24. Bấm **Làm mới trạng thái** trên S24 để thấy **Tin chữ thử · đã nhận RemoteInput (7 ký tự)** |
| T06 | **Đăng tin ảnh có trả lời**. Mở ảnh rồi dùng thao tác trả lời trên thẻ thông báo | Ảnh WEAR TEST xuất hiện. Đồng hồ nhận xác nhận và S24 ghi **Ảnh thử · đã nhận RemoteInput** |
| T07 | Đăng tin chữ thử, xóa thông báo thử trên S24 rồi trả lời trên Watch8 | Đồng hồ hiện trạng thái hết hiệu lực. S24 không ghi thêm lần nhận RemoteInput |
| T08 | Tắt kết nối đồng hồ, gửi ảnh giả, kết nối lại | Khi Data Layer không còn thấy đồng hồ ở gần, ảnh cũ không được gửi lại |

Lần đầu dùng T04–T07, bản debug có thể yêu cầu cấp quyền **đăng thông báo** trên S24. Sau khi cấp, bấm lại nút muốn thử. T02–T03 chỉ kiểm đường truyền. T04–T07 đi qua NotificationListenerService và PendingIntent Android. Kết quả app thật được ghi ở phần tiếp theo.

## 3. Thử nguồn thật theo thứ tự ưu tiên

Tắt chế độ chỉ chẩn đoán, bật từng nguồn khi thử. Cho người gửi phụ thực hiện các hàng sau. Với mỗi câu trả lời, xác nhận nội dung đến ở thiết bị phụ. Với cuộc gọi, thử cả người có tên và số chưa lưu nếu điều kiện cho phép.

| Mã | Nguồn | Thao tác và tiêu chí |
| --- | --- | --- |
| R01 | Cuộc gọi SIM | Gọi vào S24, xác nhận tên hoặc số và dừng cảnh báo khi đầu bên kia cúp. Thử cuộc gọi nhỡ và gọi đi để phát hiện cảnh báo nhầm |
| R02 | SMS | Gửi SMS có dấu tiếng Việt, xác nhận đúng người và chữ, thử một câu soạn sẵn và một câu nhập tay nếu có nút trả lời |
| R03 | MMS/RCS | Gửi riêng ảnh và ảnh kèm chữ nếu app SMS hỗ trợ. Kiểm ảnh trên thẻ và khi chạm mở |
| R04 | Zalo | Gửi chữ, gửi ảnh, gọi thoại/video, cúp, gửi trả lời từ đồng hồ nếu app nguồn có thao tác |
| R05 | Messenger | Gửi chữ, gửi ảnh, gọi thoại/video, cúp, gửi trả lời từ đồng hồ nếu app nguồn có thao tác |
| R06 | Facebook | Tạo một thông báo thử từ tài khoản phụ. Kiểm tiêu đề, chữ, ảnh nếu có. Với cuộc gọi/chat được Meta chuyển sang Messenger, ghi kết quả ở R05 |
| R07 | Quyền và trạng thái | Thử màn hình khóa, tắt quyền thông báo trên Watch8, tắt một nguồn trên S24. Kiểm quyền riêng tư theo cài đặt thiết bị và xác nhận không chuyển sự kiện mới của nguồn đã tắt |
| R08 | Hai lần gửi cùng ảnh | Trong cùng hội thoại R04 hoặc R05, gửi cùng một ảnh tổng hợp hai lần. Chờ thẻ đầu hiện rồi gửi lần hai. Xác nhận có hai thẻ nếu nguồn công bố hai tin riêng. Thử thêm hai lượt sát nhau, rồi cập nhật một tin để xác nhận thẻ của tin đó được cập nhật. |

Ghi từng kết quả theo mẫu `mã ca | phiên bản One UI / Wear OS / app nguồn | PASS / FAIL / CHƯA CHẠY / NGUỒN KHÔNG CUNG CẤP | tên nguồn và nhãn trạng thái`. Khi thử ảnh, dùng đúng một ảnh tổng hợp cho mỗi nguồn, đợi thông báo trên điện thoại rồi bấm **Làm mới trạng thái** để đọc phần **ảnh**. Trên Watch8, kiểm tra thẻ mang badge Wear Bridge và bấm mở để xem chi tiết. Thử lần lượt hai nguồn để phân biệt dòng trạng thái mới với dòng cũ. Ghi riêng kết quả dùng chức năng Chia sẻ ảnh nếu cần.

Với ca 471, mở rộng đúng thông báo Messenger gốc trên S24 để ghi có hay không có ảnh thu nhỏ. Đối chiếu nhãn **ảnh** của cùng lần gửi trong Wear Bridge và kết quả xem ảnh trên Watch8. Nếu có sự kiện khác chen vào, thử lại riêng một ảnh. Ghi trạng thái, không lưu ảnh chụp màn hình hay nội dung tin.

Kiểm tra trả lời riêng bằng một tin chữ thử. Giữ thông báo gốc trên S24, mở rộng thẻ thông báo Wear Bridge mới nhất trên Watch8 đang mở khóa và chọn **Trả lời nhanh** trước khi gửi tin thứ hai. Ghi nút có xuất hiện không, trạng thái trả lời trên Watch8 và thiết bị thử có nhận được không. Xác nhận điện thoại đã chuyển cho ứng dụng gốc là mốc tiếp nhận thao tác Android. Dùng thiết bị thử để xác nhận tin đã đến.

| Nhãn ảnh | Ý nghĩa |
| --- | --- |
| **không thấy** | Wear Bridge chưa nhận diện được ảnh trong payload Android. Dòng chữ báo có ảnh không xác nhận có tệp đính kèm. |
| **bỏ qua phần ảnh khác** | Có phần ảnh ở bản ghi khác, nhưng phần đó chưa đủ điều kiện ghép với tin mới nhất. |
| **kiểu ảnh/tệp không hỗ trợ** | Payload công bố kiểu tệp, biểu diễn ảnh hoặc loại URI mà Wear Bridge không đọc. |
| **URI không có quyền đọc** | Android hoặc nhà cung cấp nội dung từ chối đọc URI ảnh đã nhận diện. |
| **lỗi đọc/giải mã/kích thước** | Không đọc, giải mã hoặc nén được ảnh trong giới hạn. |
| **bỏ qua do hàng đợi ảnh đầy** | Hàng đợi ảnh đã đầy. Thử lại một ảnh riêng lẻ. |
| **đọc được** | Điện thoại đã tạo ảnh xem trước. Kiểm tra thêm trạng thái gửi và thẻ Wear Bridge trên Watch8. |

Với R04 và R05, thử riêng ảnh đơn và ảnh có chú thích bằng dữ liệu giả. `BridgeListenerMessagingStylePhotoTest` kiểm tra cấu trúc Android gồm phần URI ảnh ngay trước chú thích, cùng timestamp và có định danh người gửi khớp. App bỏ qua ảnh thuộc người khác, timestamp khác hoặc có một bản ghi xen giữa ảnh và chú thích. Ảnh trên bản ghi mới nhất và BigPicture tiếp tục dùng đường đọc hiện tại. Bài thử dùng URI tổng hợp trong Robolectric, nên vẫn cần xác nhận quyền đọc URI và ảnh từ Zalo/Messenger trên Watch8 thật. [Android MessagingStyle](https://developer.android.com/reference/android/app/Notification.MessagingStyle#addMessage(android.app.Notification.MessagingStyle.Message))

RC chuyển tiếp tin mới nhất mà listener quan sát trong mỗi lần đăng thông báo. Hai sự kiện có timestamp riêng hoặc có định danh người gửi khác rõ ràng trong cùng timestamp có thể tạo hai thẻ. Một lần gửi mà nguồn cập nhật từ chữ sang ảnh vẫn dùng cùng thẻ khi định danh tin khớp. Nếu nguồn chỉ công bố một tin hiện tại, Wear Bridge có thể chỉ thấy tin đó. Hàng đợi ảnh vẫn giữ giới hạn cũ.

Ảnh xem trước gửi đi dùng JPEG chất lượng 85 ở tối đa 288 px cạnh dài. Khi cần, giảm kích thước qua 240, 192 hoặc 160 px và giữ nguyên chất lượng JPEG. Đồng hồ vẫn đọc preview cũ tới 320 px.

## 4. Kiểm tra trên máy phát triển

```bash
./gradlew :phone:assembleDebug :watch:assembleDebug :phone:testDebugUnitTest :watch:testDebugUnitTest :phone:lintDebug :watch:lintDebug
```

### Kết quả lần chạy trên máy này

| Kiểm tra | Kết quả |
| --- | --- |
| Build, unit test, lint và chữ ký | Hai APK debug build được và trùng chứng thư. 6/6 unit test đạt. Lint hai mô-đun không có lỗi, còn cảnh báo phiên bản và giao diện |
| Android 16 AVD, phía điện thoại | Cài và mở APK thành công. Listener nhận tên từ CallStyle thử; kết thúc gỡ được thông báo thử. Listener đọc ảnh xem trước và phát hiện thao tác trả lời. Trả lời trực tiếp từ thông báo thử trên điện thoại cho kết quả `đã nhận RemoteInput (7 ký tự)`. Cuộc gọi SIM ảo và SMS ảo qua Google Dialer/Messages được nhận diện |
| Wear OS 6 AVD, phía đồng hồ | AVD đã khởi động. ADB báo `unauthorized`, nên chưa cài APK, kiểm ảnh trên Wear OS hoặc chạy luồng hai chiều qua Data Layer |
| Galaxy S24 Ultra và Watch8 | Chưa thấy thiết bị thật qua ADB. Các ca nguồn thật R01–R07 và tương thích từng phiên bản Zalo, Messenger, Facebook, Samsung Phone và Samsung Messages chưa xác nhận |

Bộ unit test kiểm tra gói Unicode và ảnh, giới hạn dữ liệu, hết hạn, từ chối giao thức cũ, mã trả lời và xác nhận của điện thoại. Kiểm tra hai APK bằng `apksigner verify --print-certs` và đối chiếu SHA-256 chứng thư. Các ca T và R cần được ghi nhận riêng khi chạy trên thiết bị.

### Môi trường đã chuẩn bị trong workspace này

- JDK 21 tại `~/.local/share/wear-bridge/jdk-21`, Android SDK tại `~/Android/Sdk`, với Platform 36, Build Tools 35.0.0 và Android Emulator.
- `WearBridge_Phone36` là AVD điện thoại Android 16 có Google Play. `WearBridge_Wear6` là AVD đồng hồ tròn Wear OS 6. Có thể mở hai AVD trong Device Manager. Wear OS 6 yêu cầu Android Studio Narwhal trở lên. [Chuẩn bị emulator Wear OS 6](https://developer.android.com/training/wearables/versions/6/setup)

```bash
export JAVA_HOME="$HOME/.local/share/wear-bridge/jdk-21"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
./gradlew :phone:assembleDebug :watch:assembleDebug :phone:testDebugUnitTest :phone:lintDebug :watch:lintDebug
```
