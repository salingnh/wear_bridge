# Wear Bridge cho Galaxy S24 Ultra và Galaxy Watch8

Wear Bridge có hai APK Java Android. Bản điện thoại đọc thông báo Android từ các nguồn bạn bật. Bản Wear OS hiển thị người gọi, người gửi, chữ, ảnh xem trước và nút **Trả lời nhanh** khi thông báo gốc hỗ trợ. Cặp APK dùng cùng application ID `vn.nam.wearbridge` và cùng chứng thư ký để kết nối qua Wear OS Data Layer. [Tài liệu Data Layer](https://developer.android.com/training/wearables/data/overview)

| Nguồn ưu tiên | Dữ liệu cần kiểm trên thiết bị thật |
| --- | --- |
| Điện thoại Samsung / Google | Tên hoặc số người gọi SIM, hết cảnh báo khi cuộc gọi kết thúc |
| Samsung Messages / Google Messages | Người gửi, chữ SMS, ảnh MMS/RCS và trả lời từ thông báo |
| Zalo / Messenger | Tên người gọi OTT, người nhắn, tin chữ, ảnh và trả lời |
| Facebook | Tiêu đề, nội dung và ảnh của thông báo. Kiểm tra cuộc gọi và chat Facebook qua Messenger khi Messenger phát thông báo |

Tên, ảnh và nút trả lời phụ thuộc dữ liệu từng nguồn công bố qua Android. Ảnh đến từ `MessagingStyle`, `BigPictureStyle` hoặc URI ảnh có quyền đọc và hiển thị dưới dạng ảnh xem trước tối đa 320 px. Khi Android công bố ảnh nhưng app không đọc được, đồng hồ hiển thị hướng dẫn mở trên điện thoại. Bạn cũng có thể dùng **Chia sẻ → Wear Bridge** trên điện thoại nếu app nguồn có hỗ trợ chia sẻ ảnh.

**Trả lời nhanh** cung cấp câu soạn sẵn và nhập tay qua Android `RemoteInput`. Cần giữ thông báo nguồn còn hiệu lực. Xác nhận trên đồng hồ cho biết điện thoại đã gọi thao tác trả lời của app nguồn. Để xác nhận tin thực sự đến, đối chiếu cuộc hội thoại hoặc thiết bị nhận. [Android RemoteInput](https://developer.android.com/reference/android/app/RemoteInput)

## Build và cài

Cần JDK 17 hoặc 21, Android SDK Platform 36, Build Tools 35.0.0 và Platform Tools. Nếu máy có nhiều JDK, đặt `JAVA_HOME` về JDK tương thích trước khi chạy. Nếu Android Studio chưa tạo `local.properties`, đặt `ANDROID_HOME` về đường dẫn Android SDK. [Android Gradle Plugin 8.13](https://developer.android.com/build/releases/agp-8-13-0-release-notes)

```bash
./gradlew :phone:assembleDebug :watch:assembleDebug :phone:testDebugUnitTest
adb devices -l
./scripts/install-test-pair.sh <serial-điện-thoại> <serial-đồng-hồ>
```

APK điện thoại nằm tại `phone/build/outputs/apk/debug/phone-debug.apk`. APK đồng hồ nằm tại `watch/build/outputs/apk/debug/watch-debug.apk`. Cài một cặp APK từ cùng bản build để giữ khớp chữ ký và giao thức. Nếu thiết bị đã cài 0.1 với chứng thư khác, Android sẽ từ chối cập nhật tại chỗ. Gỡ 0.1 sẽ xóa cấu hình app cũ, rồi mới có thể cài 0.2 với chứng thư mới.

Các bước ghép thiết bị, cấp quyền, thử dữ liệu giả, thử từng nguồn và ghi kết quả nằm trong [KIEM-THU.md](KIEM-THU.md).

## Phạm vi dữ liệu

Lần đầu, nguồn thông báo thật đều tắt và bật chế độ chỉ chẩn đoán. App đọc dữ liệu Android cấp qua thông báo, không yêu cầu danh bạ hay quyền đọc kho lưu trữ của ứng dụng khác. Chẩn đoán hiển thị nguồn và cờ nhận diện, không ghi tên hay nội dung tin. Mỗi lần chuyển chủ động yêu cầu đúng một đồng hồ tương thích ở gần. Google Play services điều phối giao thông Data Layer. Cảnh báo cuộc gọi hết hạn trong 30 giây, thông báo tin nhắn trong 5 phút. Lịch sử thông báo trên thiết bị vẫn theo cấu hình Android. Tính năng cuộc gọi là cảnh báo người gọi đến. [Android NotificationListenerService](https://developer.android.com/reference/android/service/notification/NotificationListenerService)

Nền tảng ban đầu là ZIP Wear Bridge 0.1 do người dùng cung cấp. Các mô-đun điện thoại và đồng hồ dùng cách khai báo listener và tìm capability theo [mẫu DataLayer chính thức trên GitHub](https://github.com/android/wear-os-samples/tree/main/DataLayer).
