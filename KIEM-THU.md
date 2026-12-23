# Môi trường kiểm thử Wear Bridge

## 1. Chuẩn bị cặp Galaxy S24 Ultra và Watch8

1. Ghép Watch8 với S24 Ultra trong Galaxy Wearable và giữ Bluetooth bật. Để sẵn một tài khoản hoặc điện thoại phụ làm người gửi, người gọi và người nhận trả lời. Dùng tên thử và ảnh không chứa thông tin cá nhân.
2. Bật USB debugging trên S24, cắm cáp dữ liệu rồi cấp quyền cho máy phát triển. Trên Watch8, bật Wireless debugging. Dùng cổng ghép cho `adb pair` và cổng kết nối hiển thị ở màn hình Wireless debugging cho `adb connect`. Đây là kết nối từ máy phát triển phục vụ cài đặt. [Gỡ lỗi Wear OS qua Wi-Fi](https://developer.android.com/training/wearables/get-started/debug-wifi)
3. Chạy `adb devices -l`. Cả hai thiết bị phải ở trạng thái `device`. Build hai APK và chạy script theo [README](README.md). Script kiểm tra tính năng Android Wear của thiết bị thứ hai và từ chối vai trò bị đảo.
4. Mở Wear Bridge trên Watch8, chạm **Hiện thông báo** để cho phép. Trên S24, mở Wear Bridge và bấm **Cấp quyền đọc thông báo**. Giữ chế độ chỉ chẩn đoán trong hai bước kiểm thử giả. Màn chính báo đang tạm dừng khi chế độ này bật.
5. Để phân biệt thông báo do Wear Bridge tạo với thông báo nhân bản sẵn của Samsung, kiểm tra tên app trên đồng hồ. Nếu cần cô lập trong bước thử app thật, có thể tắt riêng kênh chuyển thông báo của nguồn đó sang đồng hồ trong Galaxy Wearable và bật lại sau khi thử. Giữ thông báo của nguồn trên điện thoại.

Nếu chưa có Watch8, có thể dùng Android Studio Device Manager. Tạo một AVD Android có Google Play và một AVD Wear OS 6, rồi chạy **Pair Wearable**. Tiếp tục các bước với hai serial ADB. Kết quả AVD xác minh luồng chung. Hành vi One UI, ứng dụng Samsung, SIM và các app OTT cần chạy riêng trên cặp thật. [Ghép thiết bị với Wear OS Emulator](https://developer.android.com/training/wearables/get-started/connect-phone)

## 2. Kiểm thử dữ liệu giả trên bản debug

Mọi nút thử, dòng trạng thái chi tiết và công tắc **Chỉ chẩn đoán** nằm ở màn **Kiểm tra và chẩn đoán**. Trên S24, mở bằng dòng cuối của màn chính. Trên Watch8, mở từ **Cài đặt**. Bản release có màn này nhưng không có nút gửi dữ liệu giả.

| Mã | Thao tác trên S24 | Kết quả cần thấy |
| --- | --- | --- |
| T00 | Trên Watch8, bấm **Thử ảnh trên đồng hồ** | Đồng hồ tự đăng tin có ảnh của Quỳnh. Mở tin trong Wear Bridge để xem ảnh WEAR TEST. Ca này chạy được trên đồng hồ hoặc AVD riêng lẻ |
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

Trên màn chính, bấm **Bật chuyển thông báo** nếu đang tạm dừng, rồi bật từng nguồn khi thử. Cho người gửi phụ thực hiện các hàng sau. Với mỗi câu trả lời, xác nhận nội dung đến ở thiết bị phụ. Với cuộc gọi, thử cả người có tên và số chưa lưu nếu điều kiện cho phép.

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

### Đợt Viber và KakaoTalk (mục 472)

Chạy từng hàng cho cả hai app với tài khoản và ảnh thử. Ghi phiên bản One UI, Wear OS và app, cùng ngôn ngữ đang dùng. Hai máy chủ ADB trên máy build đều trả danh sách thiết bị trống, nên các ca S24 Ultra/Watch8 dưới đây đang chờ chạy.

| Ca | Phạm vi fixture Robolectric (Android 14) | Cần xác nhận trên S24 Ultra / Watch8 |
| --- | --- | --- |
| O01 — Nguồn và chữ | So khớp package chính xác, bật/tắt độc lập, chế độ chẩn đoán chỉ hiện cờ. Tên người gửi và tin tiếng Hàn kèm emoji giữ nguyên khi đóng/mở gói | Bật mỗi nguồn riêng, gửi tin chữ Việt/Hàn, xác nhận tên và chữ trên đồng hồ. Tắt nguồn và gửi tin mới để kiểm bộ lọc |
| O02 — Ảnh | Ảnh tổng hợp `BigPictureStyle` đi qua bộ xử lý ảnh với bộ giải mã giả lập. `MessagingStyle` có URI ảnh không đọc được cho hướng dẫn mở trên điện thoại. Dòng chữ báo gửi ảnh được giữ nguyên | Gửi ảnh riêng và ảnh kèm chữ, kiểm xem trước trên đồng hồ. Nếu thiếu ảnh, ghi cờ ảnh trên điện thoại và kết quả khi chạm mở |
| O03 — Trả lời | Cấp mã trả lời khi có thao tác `RemoteInput` nhập tự do phù hợp, gồm nút **답장**. Thao tác thiếu đầu vào, chỉ có lựa chọn, bất biến hoặc yêu cầu xác thực không có mã | Khi có nút, thử câu soạn sẵn và nhập tiếng Hàn. Xác nhận ở đầu nhận. Xóa thông báo gốc rồi thử thao tác cũ và ghi trạng thái hết hiệu lực |
| O04 — Cuộc gọi | Chỉ nhận kiểu Android `CallStyle` cuộc gọi đến. Tên lấy từ `Person` nếu có. Kiểm gỡ cảnh báo khi thông báo bị xóa hoặc chuyển sang đang gọi. Bỏ qua cuộc gọi chỉ có category, đang gọi, sàng lọc hoặc chỉ có toàn màn hình kèm chữ | Thử cuộc gọi thoại/video đến, cúp, nhỡ và gọi đi. Ghi app có phát cảnh báo hay không, tên hiển thị và thời điểm cảnh báo kết thúc |
| O05 — Trùng thông báo | Cập nhật cùng khóa và nội dung ở fixture không phát thêm gói tin. Cảnh báo cuộc gọi đến lặp lại cùng khóa cũng được chặn | Giữ chuyển thông báo của Galaxy Wearable bật, đếm thẻ từ từng app trên đồng hồ. Tắt chuyển nguồn tương ứng trong Galaxy Wearable và thử lại để phân biệt bản sao của Samsung với Wear Bridge. Khôi phục cài đặt sau khi thử |

Kết quả trên nhánh `salingnh/wear-ott-sources` từ RC1 `7ccf437`: cả hai APK debug build được và có cùng chứng thư ký. Đạt 17/17 unit test (11 ca hồi quy RC1 và 6 ca fixture mới). Lint debug ghi 0 lỗi, 8 cảnh báo ở `phone` và 5 ở `watch`.

### Đợt WhatsApp, WhatsApp Business và Telegram (mục 472)

Chạy từng ca OTT với WhatsApp, WhatsApp Business và từng bản Telegram có trên điện thoại thử. Ghi phiên bản One UI, Wear OS, app điện thoại, app Wear OS nếu có, kênh thông báo trong Galaxy Wearable và loại thông báo quan sát được. Dùng tài khoản, nội dung và ảnh tổng hợp. Trạng thái S24 Ultra/Watch8 của mọi hàng là **CHƯA CHẠY**.

| Ca | Kiểm thử trên máy build | Thao tác trên S24 Ultra / Watch8 |
| --- | --- | --- |
| O06 — SMS/MMS/RCS và cuộc gọi SIM | Bộ hồi quy chạy cùng các fixture OTT | Chạy lại R01–R03. Kiểm tin chữ SMS, ảnh MMS/RCS, phản hồi nếu có, tên hoặc số của cuộc gọi SIM và dừng cảnh báo khi cúp |
| O07 — Nguồn OTT và chữ | Fixture kiểm mặc định tắt, lọc đúng package và độc lập giữa WhatsApp với Business. Hai package Telegram dùng chung một công tắc | Bật từng nguồn rồi gửi tin Việt/Hàn có emoji. Gửi tin vào cả WhatsApp và Business khi chỉ bật một công tắc, sau đó đổi bên. Kiểm nhãn, người gửi và nội dung trên đồng hồ |
| O08 — Ảnh | Các nguồn mới dùng lại luồng ảnh có giới hạn đã kiểm bằng fixture đợt trước | Gửi ảnh riêng và ảnh kèm chữ. Kiểm ảnh xem trước và khi chạm mở. Nếu ảnh không hiện, ghi cờ ảnh hoặc thông báo hướng dẫn mở trên điện thoại |
| O09 — Trả lời | Fixture chỉ cấp mã khi có `RemoteInput` phù hợp. Thao tác bất biến hoặc thông báo thiếu thao tác không có mã | Khi có nút trả lời, thử câu soạn sẵn và nhập tay. Đối chiếu tin ở thiết bị nhận. Xóa thông báo gốc rồi thử thao tác cũ và ghi trạng thái |
| O10 — Cuộc gọi và cúp máy | Fixture `CallStyle` kiểu đến phát gói cảnh báo và việc gỡ thông báo phát gói kết thúc. Category cuộc gọi kèm chữ/toàn màn hình và kiểu đang gọi bị bỏ qua | Thử cuộc gọi thoại và video đến rồi cúp. Kiểm tên, thời điểm dừng cảnh báo, cuộc gọi nhỡ và gọi đi. Nếu app không cung cấp dấu hiệu cần thiết qua Android, ghi khả năng quan sát được |
| O11 — Thông báo trùng | Khử thông báo lặp cùng khóa đã có fixture ở O05 | Với app Wear OS tương ứng nếu có, giữ app đó và chuyển thông báo Galaxy Wearable bật. Gửi một tin thử và ghi số thẻ, tên app trên từng thẻ và số lần rung. Tắt riêng chuyển thông báo nguồn trong Galaxy Wearable rồi thử lại để phân biệt bản sao của Samsung. Sau đó tắt công tắc nguồn trong Wear Bridge và thử lại để xác nhận cảnh báo còn đến từ app Wear OS. Khôi phục cài đặt sau khi thử |

Máy build kiểm danh tính ba package qua Google Play và đọc ID `org.telegram.messenger.web` từ manifest APK Telegram tải trực tiếp. Bộ unit test đạt 20/20, gồm 17 ca hồi quy và 3 fixture đợt này. Hai APK debug build được và lint ghi 0 lỗi. ADB không thấy thiết bị.

NAVER BAND, Instagram DM, NAVER WORKS và JANDI dành cho đợt sau.

### Nút cuộc gọi và cử chỉ Watch8

Cài cùng phiên bản trên điện thoại và đồng hồ. Nếu đồng hồ không có kết quả sau khi bấm nút cuộc gọi hoặc gửi câu trả lời, mở **Kiểm tra và chẩn đoán** trên S24 và bấm **Làm mới trạng thái**. Ghi dòng thao tác cuối để phân biệt chưa tới điện thoại, thông báo đã hết hiệu lực, và điện thoại đã chuyển thao tác cho ứng dụng gốc. Dùng một cuộc gọi hoặc tin thử mỗi lần.


- Gọi WhatsApp đến S24. Kiểm đồng hồ có thẻ cuộc gọi mang tên người gọi và nút **Nhận**, **Từ chối**, hoặc chỉ có dải tên nếu đã cấp cách hiện tên. Thử lần lượt: cúp từ đầu gọi, từ chối trên S24, nhận trên S24, và gọi đi. Thẻ và dải tên phải mất khi hết reo. Cuộc gọi đi không được làm đồng hồ báo. Lặp lại với WhatsApp Business nếu có. Làm đủ các bước này với Zalo và Telegram.
- Sau một cuộc gọi WhatsApp nhỡ, tin báo nhỡ có thẻ riêng. Trả lời trên thẻ đó đi theo nút của chính tin báo nhỡ.
- Với từng nguồn đã bật, cho cuộc gọi reo. Trong **thẻ Wear Bridge**, ghi có hai nút hay chỉ có cảnh báo. Thử **Nhận** và **Từ chối** bằng hai lượt gọi riêng. Đối chiếu phía gọi để xác nhận kết nối hoặc từ chối thật. Dòng “Điện thoại đã chuyển thao tác” chỉ xác nhận thao tác đã được gửi cho ứng dụng gốc.
- Trên S24 chạy Android 16 trở lên, mở Wear Bridge trên S24, để màn hình sáng và thử **Nhận** từ Watch8. Thử lại khi khóa S24 để ghi riêng hành vi. Nếu điện thoại báo đã chuyển thao tác mà phía gọi vẫn reo, thao tác chưa được xác nhận.
- Cho đầu gọi cúp trước, sau đó thử thao tác còn mở nếu có. Kiểm thẻ được gỡ và thao tác cũ không ảnh hưởng cuộc gọi tiếp theo.
- Lặp lại trên Watch8 với **Chụm hai lần** và **Lắc để bỏ qua**. Ghi riêng hệ thống đã kích hoạt thao tác, chỉ gỡ thẻ hay không nhận cử chỉ, và kết quả thực tế ở phía gọi. [Hướng dẫn Samsung](https://www.samsung.com/us/support/answer/ANS10006886/)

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

### Ghi nhận dạng cuộc gọi (chỉ bản debug)

Bản debug của điện thoại ghi một dòng cho mỗi thông báo cuộc gọi, cuộc gọi nhỡ, dịch vụ chạy nền hoặc toàn màn hình của mọi nguồn trong Wear Bridge, kể cả nguồn đang tắt. Dòng này chỉ có tên nguồn, đúng/sai và loại, không có tên người, nội dung, số hay mã. Bản release không có phần ghi này. Mỗi ứng dụng gọi thử một cuộc, để reo vài giây rồi cúp, sau đó đọc:

```bash
adb -s <serial-điện-thoại> logcat -d -v time -s WearBridgeCall:I
```

| Trường | Ý nghĩa |
| --- | --- |
| `enabled`, `relay` | Nguồn đang bật, và được phép chuyển sang đồng hồ |
| `summary` | Thông báo mang cờ tóm tắt nhóm |
| `category` | `call`, `missed_call`, `other` hoặc `none` |
| `type` | Loại `CallStyle`: `incoming`, `ongoing`, `screening`, hoặc `none` nếu không phải `CallStyle` |
| `person`, `personName` | Có người gọi, và người gọi có tên |
| `answer`, `decline` | `CallStyle` có thao tác nhận, từ chối |
| `actions`, `fullScreen`, `service` | Số nút (`none`, `one`, `two`, `more`), có toàn màn hình, thuộc dịch vụ chạy nền |
| `titleIsApp` | Tiêu đề chỉ là tên ứng dụng |
| `incoming`, `named` | Wear Bridge coi đây là cuộc gọi đang reo, và tìm được tên |
| `reason` | Lý do, xem dưới |

| `reason` | Ý nghĩa |
| --- | --- |
| `matched` | Đã nhận là cuộc gọi đến |
| `source_off` | Nguồn đang tắt trong Wear Bridge |
| `type_ongoing`, `type_screening`, `type_other` | `CallStyle` nhưng không phải cuộc gọi đến |
| `missed_call` | Cuộc gọi nhỡ |
| `summary_without_type` | Tóm tắt nhóm không khai báo loại cuộc gọi |
| `needs_call_type` | WhatsApp, Telegram, Viber, KakaoTalk: không phải `CallStyle` |
| `text_ended_or_outgoing` | Chữ cho biết đã nhỡ, đã kết thúc hoặc gọi đi |
| `no_call_category` | Không có category cuộc gọi |
| `no_incoming_text` | Zalo: chữ không cho biết đang reo |

### Màn chính và màn chia sẻ trên S24

Khung đầu màn chính chỉ nêu việc đầu tiên cần xử lý, kèm một nút.

| Dòng đầu | Ý nghĩa | Nút |
| --- | --- | --- |
| **Đang hoạt động** | Có quyền đọc, Android đã kết nối, không tạm dừng, có ứng dụng được bật và đúng một đồng hồ ở gần | Không có |
| **Chưa hoạt động** | Chưa cấp quyền đọc thông báo | **Cấp quyền đọc thông báo** |
| **Đang tạm dừng** | Chế độ chỉ chẩn đoán đang bật | **Bật chuyển thông báo** |
| **Chưa chọn ứng dụng** | Mọi công tắc đều tắt | Không có |
| **Đang khởi động…** | Android chưa kết nối trình đọc thông báo | **Mở cài đặt quyền** |
| **Không thấy đồng hồ**, **Có nhiều đồng hồ** | Kết quả lần kiểm tra gần nhất | **Kiểm tra lại** |
| **Chưa kiểm tra được đồng hồ** | Không có câu trả lời trong 5 giây. Không có nghĩa là thiếu đồng hồ | **Kiểm tra lại** |

1. Mở app khi mọi thứ bình thường. Kiểm **Đang hoạt động**. Tắt Bluetooth trên đồng hồ, chờ khoảng 15 giây rồi kiểm dòng này đổi. Bật lại và kiểm lần nữa.
2. Trong **Kiểm tra và chẩn đoán**, bật **Chỉ chẩn đoán** rồi quay lại. Kiểm màn chính báo đang tạm dừng, sau đó bấm **Bật chuyển thông báo**.
3. Chia sẻ một ảnh thử sang Wear Bridge khi có đồng hồ và khi không có đồng hồ. Khi không có, màn chia sẻ nêu lý do và không báo đã gửi.
4. Khi chưa cấp quyền đọc thông báo, bấm **Cấp quyền đọc thông báo**. Kiểm màn giải thích hiện trước và chỉ **Đồng ý** mới mở cài đặt của Android. Khi cập nhật từ bản cũ đã có quyền, kiểm app không hỏi lại và vẫn chuyển thông báo.
5. Xem các màn ở giao diện sáng, tối, cỡ chữ lớn nhất và xoay ngang.

### Thẻ cuộc trò chuyện trên Watch8

1. Gửi ba tin trong một cuộc trò chuyện Messenger. Kiểm chỉ có một thẻ, đủ ba tin và có ô trả lời ngay trong thẻ. Tên người gửi chỉ hiện một lần cho các tin liền nhau, nhóm hiện tên nhóm.
2. Gửi thêm một tin từ cuộc trò chuyện khác của cùng app. Kiểm có hai thẻ, mỗi thẻ có ô trả lời riêng. Trả lời từng thẻ rồi kiểm tin đến đúng cuộc trò chuyện. Mở cuộc trò chuyện trên điện thoại để thông báo gốc mất, gửi thêm một tin, kiểm tin mới vào lại đúng thẻ cũ và vẫn trả lời được. Thẻ không còn nút mở Wear Bridge. Mở Wear Bridge từ danh sách ứng dụng, kiểm vẫn xem và trả lời được.
3. Bật **Ưu tiên tin nhắn** trong Wear Bridge rồi thử tin mới sau khi bỏ thẻ cũ. Kiểm trạng thái Không làm phiền và số thẻ gốc chuyển tiếp trong Galaxy Wearable nếu thấy bản sao ngoài Wear Bridge.
4. Khi chưa cấp cách hiện tên nào, gọi Messenger rồi cúp từ đầu gọi, kiểm thẻ cuộc gọi đứng riêng và tự gỡ. Sau khi cấp một cách, gọi lại: chỉ có dải tên, không có thẻ gọi của Wear Bridge nổi lên, rung hay nằm trong khay.
5. Để Messenger reo quá 30 giây rồi cúp. Kiểm thẻ và nút còn đến lúc cúp, rồi tự gỡ. Nếu mất tín hiệu kết thúc, thẻ tự gỡ chậm nhất 90 giây sau khi bắt đầu reo.
6. Mở **Cài đặt → Tên trên màn gọi** trong Wear Bridge trên đồng hồ. Kiểm hai cách **Quyền phủ** và **Trợ năng** đều có trạng thái và chỉ một cách ghi **Đang dùng**. Chọn **Trợ năng → Mở Trợ năng**, kiểm màn giải thích hiện trước và chỉ **Đồng ý** mới mở cài đặt. Với **Quyền phủ**, Watch8 không có trang để bật, các bước nằm trên điện thoại ở mục **Cách bật tên trên màn gọi**.
7. Gọi thử với từng cách, rồi khi cấp cả hai. Kiểm chỉ có một dải tên, dải sát viền trên và không che nút **Nhận**, **Từ chối** của Samsung. Hai cách phải giống nhau. Với nền 100%, không thấy dãy số phía sau. Chạm lên dải không mở gì, chạm hai nút bên dưới vẫn nhận.
8. Khi một cách đã bật, gọi lúc đồng hồ đang khóa. Kiểm tên không hiện khi khóa, hiện sau khi mở khóa, ẩn khi khóa lại và mất khi cúp.
9. Mở Wear Bridge trên S24. Phần **Băng tên người gọi** nằm trên cùng, danh sách ứng dụng ở dưới. Đổi nền, kiểu chữ, độ mờ và độ cao, kiểm hình mẫu đổi ngay. Kiểm dòng trạng thái đi từ **Đang gửi xuống đồng hồ** sang **Đã cài trên đồng hồ**. Bấm **Xem thử trên đồng hồ** khi đồng hồ mở khóa, kiểm tên mẫu có đúng nền và chữ mới, hiện khoảng 5 giây và không có thẻ mới. Thử lại khi đồng hồ khóa, khi tắt màn hình và khi chưa cấp cách nào, kiểm điện thoại nêu đúng lý do. Bấm **Tắt tất cả** rồi **Hoàn tác**, kiểm các công tắc về đúng như trước.
10. Bấm **Xem thử** rồi gọi vào ngay. Kiểm tên thật thay tên mẫu. Gọi thử với mức 46%, kiểm dải tên không che nút của Samsung. Nếu che, ghi lại mức cao nhất còn dùng được.
11. Tắt Bluetooth và Wi-Fi của đồng hồ, đổi nền và phông chữ trên S24, kiểm S24 báo **Sẽ cài khi đồng hồ kết nối lại**. Bật kết nối lại, chờ **Đã cài trên đồng hồ** rồi gọi thử. Kiểm cuộc gọi dùng nền và chữ mới. Tắt kết nối của S24, mở lại Wear Bridge trên đồng hồ, kiểm lựa chọn vẫn còn.

12. Bật quyền phủ từ S24. Nối hai thiết bị vào cùng Wi-Fi. Trên Watch8, bật **Gỡ lỗi không dây** và mở **Ghép nối thiết bị mới**. Trên S24, mở **Cách bật tên trên màn gọi → Bật quyền từ điện thoại**. Kiểm S24 tự thấy đúng địa chỉ, nhập mã rồi bấm **Bật quyền**. Kiểm S24 báo đã bật và đồng hồ ghi **Quyền phủ** đang dùng. Thử thêm một mã sai và một lần khi trang ghép nối đã đóng. Xong thì tắt **Gỡ lỗi không dây** và xóa **WearBridge** khỏi danh sách đã ghép nối. Quyền phải còn sau khi tắt.

Kết quả ngày 23/12/2026: trên Watch8, dải tên nằm trên màn hình gọi của Samsung trong một cuộc gọi Messenger thật và mất khoảng 1 giây sau khi cúp. Bật quyền phủ từ điện thoại đã đạt giữa máy ảo điện thoại Android 16 và máy ảo Wear OS 6, gồm tự tìm địa chỉ, ghép nối và bật quyền, chưa thử trên S24 và Watch8. Mở khóa giữa cuộc gọi, khóa lại, reo quá 30 giây và mất tín hiệu kết thúc đã đạt trên máy ảo Wear OS 6 với cuộc gọi thử, chưa đo lại trên Watch8.

Danh sách trên Watch8 chỉ giữ tối đa 40 tin gần đây, trong bộ nhớ và trong hạn hiển thị hiện có. Thẻ mang theo bản tóm tắt tối đa 8 tin còn hạn để mở lại từ Wear Bridge sau khi Wear OS dừng tiến trình. Tin thiếu mã cuộc trò chuyện được giữ riêng.

Sau khi trả lời, câu trả lời hiện trong thẻ và ô trả lời ẩn đi. Tin tiếp theo của cuộc trò chuyện mang ô trả lời trở lại. Mỗi tin chỉ trả lời được một lần. Nếu gửi lỗi hoặc chưa có xác nhận, ô trả lời vẫn còn để thử lại. Nếu điện thoại báo tin đã hết hiệu lực, ô trả lời ẩn đến tin sau.

Trả lời WhatsApp từ đồng hồ rồi chờ vài giây. Kiểm không có thêm tin nào quay lại và đồng hồ không rung. Trả lời một tin khác ngay trên điện thoại, kiểm câu đó cũng không hiện thành tin đến. Khi bạn bè nhắn tiếp, tin mới vào đúng thẻ và có ô trả lời.

WhatsApp đăng lại câu trả lời trong thông báo dưới tên của chủ máy, không kèm mã hay liên kết. Wear Bridge nhận ra câu của chủ máy bằng tên đó khi người kia có tên khác. Nếu người kia trùng tên chủ máy, chỉ câu vừa gửi từ đồng hồ được coi là của chủ máy. Nếu một thành viên nhóm trùng tên chủ máy và ứng dụng không gửi mã, tin của người đó có thể bị bỏ qua.

Điện thoại nhận ra cuộc trò chuyện bằng mã lối tắt của ứng dụng gốc, hoặc bằng người gửi trong cùng một thông báo. Đồng hồ chỉ nhận mã ngẫu nhiên. Mã này nằm trong bộ nhớ, nên sau khi Wear Bridge trên điện thoại khởi động lại, tin mới sẽ vào một thẻ mới.

Khi một thông báo gốc mang nhiều tin mới, điện thoại chuyển từng tin. Ảnh trong thẻ được đọc từ bộ nhớ của app và hết hạn cùng tin. Mẫu thẻ và ảnh so sánh nằm trong [docs/watch-notification-cards](docs/watch-notification-cards/README.md).
