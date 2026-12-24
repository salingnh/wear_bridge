<p align="center">
  <img src="docs/images/icon-512.png" width="88" alt="Biểu tượng Wear Bridge" />
</p>

<h1 align="center">Wear Bridge</h1>

<p align="center">
  Chuyển thông báo, ảnh xem trước, trả lời nhanh và tên người gọi từ điện thoại Android sang đồng hồ Wear OS (thử nghiệm trên Galaxy S24 Ultra và Galaxy Watch8).
</p>

<p align="center">
  <img src="docs/images/feature-1024x500-vi.png" width="760" alt="Wear Bridge — Tên người gọi và tin nhắn trên đồng hồ" />
</p>

Wear Bridge gồm hai ứng dụng Java Android (điện thoại và đồng hồ) dùng chung application ID `vn.nam.wearbridge` và cùng chứng thư ký để trao đổi trực tiếp qua [Wear OS Data Layer](https://developer.android.com/training/wearables/data/overview). Bản điện thoại đọc thông báo từ các nguồn bạn bật; bản đồng hồ hiển thị tên người gọi, người gửi, nội dung tin, ảnh xem trước và nút **Trả lời nhanh** khi ứng dụng gốc hỗ trợ.

## Giao diện (`0.2.0-rc.33`)

> Mọi tên, nội dung tin nhắn và màn hình cuộc gọi trong ảnh đều là dữ liệu minh họa.

### Trên đồng hồ (Wear OS)

<table>
  <tr>
    <td align="center"><img src="docs/images/wear/1-tin-gan-day.png" width="150" alt="Danh sách tin gần đây trên đồng hồ" /><br /><sub>Tin gần đây</sub></td>
    <td align="center"><img src="docs/images/wear/2-doc-tin.png" width="150" alt="Đọc hội thoại trên đồng hồ" /><br /><sub>Đọc tin nhắn</sub></td>
    <td align="center"><img src="docs/images/wear/3-tra-loi.png" width="150" alt="Nút trả lời nhanh trên đồng hồ" /><br /><sub>Trả lời nhanh</sub></td>
    <td align="center"><img src="docs/images/wear/4-cuoc-goi.png" width="150" alt="Thẻ cuộc gọi đến trên đồng hồ" /><br /><sub>Cuộc gọi đến</sub></td>
    <td align="center"><img src="docs/images/wear/5-bang-ten.png" width="150" alt="Băng tên người gọi trên màn gọi đồng hồ" /><br /><sub>Băng tên người gọi</sub></td>
  </tr>
</table>

### Trên điện thoại (Android)

<table>
  <tr>
    <td align="center"><img src="docs/images/phone/1-giao-dien.png" width="220" alt="Tuỳ chỉnh băng tên người gọi" /><br /><sub>Băng tên &amp; xem thử</sub></td>
    <td align="center"><img src="docs/images/phone/2-kieu-chu.png" width="220" alt="Tuỳ chỉnh phông chữ, độ đậm và màu chữ" /><br /><sub>Kiểu chữ &amp; màu chữ</sub></td>
    <td align="center"><img src="docs/images/phone/3-mau-tu-chon.png" width="220" alt="Bảng màu tự chọn cho băng tên" /><br /><sub>Màu nền tự chọn</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/phone/5-do-mo.png" width="220" alt="Tuỳ chỉnh độ mờ nền băng tên" /><br /><sub>Độ mờ nền</sub></td>
    <td align="center"><img src="docs/images/phone/6-danh-sach-ung-dung.png" width="220" alt="Bật tắt từng ứng dụng chuyển sang đồng hồ" /><br /><sub>Chọn nguồn ứng dụng</sub></td>
    <td align="center"><img src="docs/images/phone/4-quyen-doc-thong-bao.png" width="220" alt="Màn giải thích quyền đọc thông báo" /><br /><sub>Giải thích quyền đọc</sub></td>
  </tr>
</table>

## Nguồn thông báo hỗ trợ

| Nguồn ưu tiên | Dữ liệu cần kiểm trên thiết bị thật |
| --- | --- |
| Điện thoại Samsung / Google | Tên hoặc số người gọi SIM, hết cảnh báo khi cuộc gọi kết thúc |
| Samsung Messages / Google Messages | Người gửi, chữ SMS, ảnh MMS/RCS và trả lời từ thông báo |
| Zalo / Messenger | Tên người gọi OTT, người nhắn, tin chữ, ảnh và trả lời |
| Facebook | Tiêu đề, nội dung và ảnh của thông báo. Kiểm tra cuộc gọi và chat Facebook qua Messenger khi Messenger phát thông báo |
| Viber / KakaoTalk | Nguồn thử nghiệm, bật riêng từng app. Kiểm chữ (gồm tiếng Hàn), ảnh, trả lời và cảnh báo cuộc gọi trên cặp thiết bị thật |
| WhatsApp / WhatsApp Business / Telegram | Nguồn thử nghiệm, mỗi app có công tắc riêng. Kiểm chữ, ảnh, trả lời, cuộc gọi và thông báo trùng khi có app tương ứng trên đồng hồ |

Tên, ảnh và nút trả lời phụ thuộc dữ liệu từng nguồn công bố qua Android:

- **Ảnh xem trước:** đọc từ `MessagingStyle`, `BigPictureStyle` hoặc URI ảnh có quyền đọc (hiển thị tối đa 320 px). Khi không đọc được URI, đồng hồ hiển thị hướng dẫn mở trên điện thoại; bạn cũng có thể dùng **Chia sẻ → Wear Bridge** trên điện thoại nếu app nguồn hỗ trợ.
- **Trả lời nhanh:** dùng câu soạn sẵn hoặc nhập tay qua Android [`RemoteInput`](https://developer.android.com/reference/android/app/RemoteInput) khi thông báo nguồn còn hiệu lực. Xác nhận trên đồng hồ cho biết điện thoại đã gọi thao tác trả lời của app nguồn; đối chiếu trên thiết bị nhận để xác nhận tin đã đến.
- **Nguồn OTT mặc định tắt:** Viber (`com.viber.voip`), KakaoTalk (`com.kakao.talk`), WhatsApp (`com.whatsapp`), WhatsApp Business (`com.whatsapp.w4b`) và Telegram (`org.telegram.messenger`, `org.telegram.messenger.web` dùng chung một công tắc) đều mặc định tắt. Cảnh báo cuộc gọi đến của các nguồn này yêu cầu Android 14+ và thông báo khai báo kiểu `CallStyle` cuộc gọi đến. Dùng **Chỉ chẩn đoán** trong **Kiểm tra và chẩn đoán** để xem cờ nhận diện trên điện thoại.

## Nhận và từ chối cuộc gọi trên đồng hồ

Khi thông báo cuộc gọi đến có cả hai thao tác Android [`CallStyle`](https://developer.android.com/reference/android/app/Notification.CallStyle) hợp lệ, Wear Bridge hiện nút **Nhận** và **Từ chối** trên thẻ. Khi đồng hồ hiện được băng tên người gọi thì không đăng thẻ gọi riêng, và hai nút này nằm trong ứng dụng Wear Bridge trên đồng hồ. Khi thiếu thao tác hợp lệ, thẻ vẫn báo cuộc gọi đến.

Thẻ Wear Bridge trên Watch8 dùng hai nút thông báo Android. Có thể thử cử chỉ **Chụm hai lần** và **Lắc để bỏ qua** tại **Galaxy Wearable → Cài đặt đồng hồ → Nút và cử chỉ** ([hướng dẫn của Samsung](https://www.samsung.com/us/support/answer/ANS10006886/)), cần đối chiếu chạm trực tiếp trên máy thật trước.

## Build và cài đặt

Yêu cầu JDK 17 hoặc 21, Android SDK Platform 36, Build Tools 35.0.0 và Platform Tools ([AGP 8.13](https://developer.android.com/build/releases/agp-8-13-0-release-notes)). Đặt `JAVA_HOME` và `ANDROID_HOME` nếu máy chưa cấu hình sẵn.

```bash
./gradlew :phone:assembleDebug :watch:assembleDebug testDebugUnitTest
adb devices -l
./scripts/install-test-pair.sh <serial-điện-thoại> <serial-đồng-hồ>
```

APK tạo ra nằm tại `phone/build/outputs/apk/debug/phone-debug.apk` và `watch/build/outputs/apk/debug/watch-debug.apk`. Cài cùng một cặp từ cùng bản build để khớp chữ ký và giao thức (nếu máy đang cài bản 0.1 khác chứng thư, cần gỡ bản cũ trước khi cài 0.2).

### Số phiên bản và đóng gói Google Play

`versionCode` được cấu hình tập trung trong [build.gradle](build.gradle) theo dạng `<bản phát hành><lần build><thiết bị>` (bản `0.2.0-rc.33`, lần build `0` có mã `3301` cho điện thoại và `3302` cho đồng hồ). Mỗi lần tải lên Google Play cần mã cao hơn lần trước; để hạ xuống bản có mã thấp hơn, cần gỡ app và cấp lại quyền.

`./gradlew bundleRelease` tạo hai gói AAB chưa ký và yêu cầu `privacyPolicyUrl` trong [gradle.properties](gradle.properties) trỏ tới địa chỉ công khai của [docs/privacy/index.html](docs/privacy/index.html). Phần tiếng Việt của trang phải khớp màn **Quyền riêng tư** trong app điện thoại (được kiểm tra tự động bởi `PhoneScreensTest`). Trước khi xuất bản riêng, thay `[DEVELOPER]` và `[EMAIL]` trong trang chính sách.

### Bật quyền phủ từ điện thoại (`overlayFromPhone`)

Trong **Cách bật tên trên màn gọi → Quyền phủ**, điện thoại có thể bật quyền hiển thị trên ứng dụng khác cho Wear Bridge trên đồng hồ qua Gỡ lỗi không dây (`phone/src/grant`). Trên đồng hồ, tính năng chỉ chạy bốn lệnh cố định trong `WatchGrant.Command` sau khi người dùng nhập mã ghép nối và bấm nút.

Đặt `overlayFromPhone=false` trong [gradle.properties](gradle.properties) để loại bỏ hoàn toàn tính năng cùng thư viện, mã máy, hai quyền mạng, các màn và phần chính sách liên quan (đồng thời xóa đoạn giữa hai ghi chú `overlayFromPhone` ở cả hai ngôn ngữ trong [docs/privacy/index.html](docs/privacy/index.html)).

Tính năng dùng `libadb-android` (Apache-2.0), `spake2-java` (LGPL-3.0), `Conscrypt` (Apache-2.0) và `Bouncy Castle` (MIT), được ghim SHA-256 trong [gradle/verification-metadata.xml](gradle/verification-metadata.xml). Ghi chú bản quyền nằm ở `phone/src/grant/assets/licences` và hiển thị trong app ở mục **Giấy phép thư viện**.

## Phạm vi dữ liệu

Lần đầu cài đặt, mọi nguồn thông báo thật đều tắt và chế độ chỉ chẩn đoán bật sẵn. App chỉ đọc dữ liệu Android cấp qua [`NotificationListenerService`](https://developer.android.com/reference/android/service/notification/NotificationListenerService) cho các nguồn bạn bật, không yêu cầu quyền danh bạ hay đọc kho lưu trữ ứng dụng khác. Quyền mạng của app điện thoại chỉ dùng khi mở màn **Bật quyền từ điện thoại**.

Dữ liệu đi qua Wear OS Data Layer giữa điện thoại và đúng một đồng hồ tương thích ở gần. Thẻ cuộc gọi tự gỡ khi cuộc gọi kết thúc (chậm nhất 90 giây), thông báo tin nhắn tự gỡ sau 5 phút. Thao tác nhận/từ chối chỉ được thực thi khi cuộc gọi tương ứng còn đang reo.

## Tài liệu

- [Hướng dẫn kiểm thử (`KIEM-THU.md`)](KIEM-THU.md) — các bước ghép thiết bị, ca kiểm thử dữ liệu giả (`T00`–`T08`), ca nguồn thật (`R01`–`R08`, `O01`–`O11`) và bảng đọc log chẩn đoán.
- [Thẻ thông báo & băng tên người gọi (`docs/watch-notification-cards/README.md`)](docs/watch-notification-cards/README.md) — chi tiết `CardFixture`, luồng nhận diện cuộc gọi và thiết kế băng tên trên Watch8.
- [Chính sách quyền riêng tư (`docs/privacy/index.html`)](docs/privacy/index.html) — bản song ngữ Việt / Anh phục vụ phát hành trên Google Play.
- [Banner tiếng Anh (`docs/images/feature-1024x500-en.png`)](docs/images/feature-1024x500-en.png) — bản banner thay thế cho danh sách tiếng Anh.

Nền tảng ban đầu dựa trên ZIP Wear Bridge 0.1 do người dùng cung cấp; listener và capability discovery tham khảo [mẫu DataLayer chính thức trên GitHub](https://github.com/android/wear-os-samples/tree/main/DataLayer).
