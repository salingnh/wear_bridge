# Wear Bridge cho Galaxy S24 Ultra và Galaxy Watch8

Wear Bridge có hai APK Java Android. Bản điện thoại đọc thông báo Android từ các nguồn bạn bật. Bản Wear OS hiển thị người gọi, người gửi, chữ, ảnh xem trước và nút **Trả lời nhanh** khi thông báo gốc hỗ trợ. Cặp APK dùng cùng application ID `vn.nam.wearbridge` và cùng chứng thư ký để kết nối qua Wear OS Data Layer. [Tài liệu Data Layer](https://developer.android.com/training/wearables/data/overview)

| Nguồn ưu tiên | Dữ liệu cần kiểm trên thiết bị thật |
| --- | --- |
| Điện thoại Samsung / Google | Tên hoặc số người gọi SIM, hết cảnh báo khi cuộc gọi kết thúc |
| Samsung Messages / Google Messages | Người gửi, chữ SMS, ảnh MMS/RCS và trả lời từ thông báo |
| Zalo / Messenger | Tên người gọi OTT, người nhắn, tin chữ, ảnh và trả lời |
| Facebook | Tiêu đề, nội dung và ảnh của thông báo. Kiểm tra cuộc gọi và chat Facebook qua Messenger khi Messenger phát thông báo |
| Viber / KakaoTalk | Nguồn thử nghiệm, bật riêng từng app. Kiểm chữ (gồm tiếng Hàn), ảnh, trả lời và cảnh báo cuộc gọi trên cặp thiết bị thật |
| WhatsApp / WhatsApp Business / Telegram | Nguồn thử nghiệm, mỗi app có công tắc riêng. Kiểm chữ, ảnh, trả lời, cuộc gọi và thông báo trùng khi có app tương ứng trên đồng hồ |

Tên, ảnh và nút trả lời phụ thuộc dữ liệu từng nguồn công bố qua Android. Ảnh đến từ `MessagingStyle`, `BigPictureStyle` hoặc URI ảnh có quyền đọc và hiển thị dưới dạng ảnh xem trước tối đa 320 px. Khi Android công bố ảnh nhưng app không đọc được, đồng hồ hiển thị hướng dẫn mở trên điện thoại. Bạn cũng có thể dùng **Chia sẻ → Wear Bridge** trên điện thoại nếu app nguồn có hỗ trợ chia sẻ ảnh.

**Trả lời nhanh** cung cấp câu soạn sẵn và nhập tay qua Android `RemoteInput`. Cần giữ thông báo nguồn còn hiệu lực. Xác nhận trên đồng hồ cho biết điện thoại đã gọi thao tác trả lời của app nguồn. Để xác nhận tin thực sự đến, đối chiếu cuộc hội thoại hoặc thiết bị nhận. [Android RemoteInput](https://developer.android.com/reference/android/app/RemoteInput)

## Build và cài

Cần JDK 17 hoặc 21, Android SDK Platform 36, Build Tools 35.0.0 và Platform Tools. Nếu máy có nhiều JDK, đặt `JAVA_HOME` về JDK tương thích trước khi chạy. Nếu Android Studio chưa tạo `local.properties`, đặt `ANDROID_HOME` về đường dẫn Android SDK. [Android Gradle Plugin 8.13](https://developer.android.com/build/releases/agp-8-13-0-release-notes)

```bash
./gradlew :phone:assembleDebug :watch:assembleDebug testDebugUnitTest
adb devices -l
./scripts/install-test-pair.sh <serial-điện-thoại> <serial-đồng-hồ>
```

APK điện thoại nằm tại `phone/build/outputs/apk/debug/phone-debug.apk`. APK đồng hồ nằm tại `watch/build/outputs/apk/debug/watch-debug.apk`. Cài một cặp APK từ cùng bản build để giữ khớp chữ ký và giao thức. Nếu thiết bị đã cài 0.1 với chứng thư khác, Android sẽ từ chối cập nhật tại chỗ. Gỡ 0.1 sẽ xóa cấu hình app cũ, rồi mới có thể cài 0.2 với chứng thư mới.

### Số phiên bản và gói cho Google Play

`versionCode` được đặt một chỗ trong `build.gradle` theo dạng `<bản phát hành><lần build><thiết bị>`. Bản phát hành là số sau `rc`, lần build từ 0 đến 9, thiết bị là 1 cho điện thoại và 2 cho đồng hồ. Bản rc.31 lần build 0 có mã 3101 cho điện thoại và 3102 cho đồng hồ. Mỗi lần tải lên Google Play cần mã cao hơn lần trước, nên tăng lần build khi sửa cùng một bản. Android không cho cài đè bản có mã thấp hơn. Để quay về rc.30, cần gỡ app và cấp lại quyền.

`./gradlew bundleRelease` tạo hai gói AAB chưa ký. Lệnh báo lỗi khi `privacyPolicyUrl` trong `gradle.properties` để trống. Địa chỉ này là nơi đăng `docs/privacy/index.html`. Phần tiếng Việt của trang phải giống màn **Quyền riêng tư** trong app điện thoại, và có kiểm thử so hai nội dung. Trước khi đăng, thay `[DEVELOPER]` và `[EMAIL]`.

### Bật quyền phủ từ điện thoại

Trong **Tên người gọi trên đồng hồ → Quyền phủ**, điện thoại bật quyền hiển thị trên ứng dụng khác cho Wear Bridge trên đồng hồ qua Gỡ lỗi không dây. Mã nằm ở `phone/src/grant`. Trên đồng hồ, tính năng chỉ chạy bốn lệnh cố định trong `WatchGrant.Command`, và chỉ sau khi người dùng nhập mã rồi bấm nút.

Đặt `overlayFromPhone=false` trong `gradle.properties` để bỏ tính năng cùng thư viện, mã máy, hai quyền mạng, các màn và phần chính sách trong app. Khi phát hành bản như vậy, xóa thêm phần giữa hai ghi chú `overlayFromPhone` ở cả hai ngôn ngữ trong `docs/privacy/index.html`.

Tính năng dùng libadb-android (Apache-2.0), spake2-java (LGPL-3.0), Conscrypt (Apache-2.0) và Bouncy Castle (MIT). Hai thư viện đầu lấy từ JitPack. `gradle/verification-metadata.xml` ghim cả bốn bằng SHA-256, nên khi đổi phiên bản phải cập nhật tệp này. Ghi chú bản quyền nằm ở `phone/src/grant/assets/licences` và hiện trong app ở **Giấy phép thư viện**.

Các bước ghép thiết bị, cấp quyền, thử dữ liệu giả, thử từng nguồn và ghi kết quả nằm trong [KIEM-THU.md](KIEM-THU.md).

Bản xem trước #510 có [hướng dẫn thử giao diện Watch8 kèm ảnh mẫu](docs/watch-ui-preview/README.md).

Viber (`com.viber.voip`) và KakaoTalk (`com.kakao.talk`) có công tắc riêng, mặc định tắt. Màn chính cho biết app có đang hoạt động không và nêu một việc cần làm nếu có vướng mắc. Sau khi cấp quyền đọc thông báo, bật nguồn cần thử. Dùng **Chỉ chẩn đoán** trong màn **Kiểm tra và chẩn đoán** để xem cờ nhận diện trên điện thoại. Khi chế độ này bật, màn chính báo đang tạm dừng và có nút bật lại. Với hai nguồn này, cảnh báo cuộc gọi yêu cầu Android 14+ và thông báo khai báo kiểu cuộc gọi đến rõ ràng qua `CallStyle`. Mức hỗ trợ của từng phiên bản ứng dụng cần được kiểm trên S24 Ultra và Watch8.

WhatsApp (`com.whatsapp`), WhatsApp Business (`com.whatsapp.w4b`) và Telegram (`org.telegram.messenger`) cũng mặc định tắt và dùng cùng điều kiện `CallStyle` cho cuộc gọi đến. Bản Telegram tải trực tiếp từ telegram.org (`org.telegram.messenger.web`) dùng chung công tắc **Telegram** với bản Google Play. [WhatsApp trên Google Play](https://play.google.com/store/apps/details?id=com.whatsapp) · [WhatsApp Business trên Google Play](https://play.google.com/store/apps/details?id=com.whatsapp.w4b) · [Telegram trên Google Play](https://play.google.com/store/apps/details?id=org.telegram.messenger) · [Telegram tải trực tiếp](https://telegram.org/android)

## Nhận và từ chối cuộc gọi trên đồng hồ

Khi thông báo cuộc gọi đến có cả hai thao tác Android CallStyle hợp lệ, Wear Bridge hiện nút **Nhận** và **Từ chối** trên thẻ. Khi đồng hồ hiện được dải tên thì không có thẻ, và hai nút này nằm trong ứng dụng Wear Bridge trên đồng hồ. Cơ chế áp dụng cho các nguồn đã bật, gồm Zalo, Messenger, Facebook, Viber, KakaoTalk, WhatsApp, WhatsApp Business, Telegram và nguồn điện thoại/SMS. Từng ứng dụng và phiên bản phải được kiểm riêng. Khi thiếu thao tác, thẻ vẫn báo cuộc gọi đến. [Android CallStyle](https://developer.android.com/reference/android/app/Notification.CallStyle)

Thẻ Wear Bridge trên Watch8 dùng hai nút thông báo Android. Thử cử chỉ tại **Galaxy Wearable → Cài đặt đồng hồ → Nút và cử chỉ**. Bật **Chụm hai lần** và **Lắc để bỏ qua** nếu có. Khả năng điều khiển thẻ Wear Bridge bằng hai cử chỉ cần xác nhận trên máy thật; kiểm thao tác chạm trước để có kết quả đối chứng. [Hướng dẫn cử chỉ Watch8 của Samsung](https://www.samsung.com/us/support/answer/ANS10006886/)

## Phạm vi dữ liệu

Lần đầu, nguồn thông báo thật đều tắt và bật chế độ chỉ chẩn đoán. App đọc dữ liệu Android cấp qua thông báo. Quyền mạng của app điện thoại chỉ dùng cho màn **Bật quyền từ điện thoại**. App không yêu cầu danh bạ hay quyền đọc kho lưu trữ của ứng dụng khác. Chẩn đoán hiển thị nguồn và cờ nhận diện, không ghi tên hay nội dung tin. Mỗi lần chuyển chủ động yêu cầu đúng một đồng hồ tương thích ở gần. Google Play services điều phối giao thông Data Layer. Thẻ cuộc gọi tự gỡ khi cuộc gọi kết thúc, chậm nhất sau 90 giây, thông báo tin nhắn trong 5 phút. Lịch sử thông báo trên thiết bị vẫn theo cấu hình Android. Khi có thao tác nhận hoặc từ chối, điện thoại chỉ thực thi yêu cầu hợp lệ cho cuộc gọi tương ứng còn reo. [Android NotificationListenerService](https://developer.android.com/reference/android/service/notification/NotificationListenerService)

Nền tảng ban đầu là ZIP Wear Bridge 0.1 do người dùng cung cấp. Các mô-đun điện thoại và đồng hồ dùng cách khai báo listener và tìm capability theo [mẫu DataLayer chính thức trên GitHub](https://github.com/android/wear-os-samples/tree/main/DataLayer).
