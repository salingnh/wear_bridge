# Wear Bridge · Xem trước giao diện Watch8

Bản `0.2.0-rc.16-ui-preview` có versionCode `16` và dựa trên RC15 `cf4875a32ba86e69a83dc65f670994a1934ac205`. Cặp APK release dùng để thử giao diện #510 trên thiết bị thật. Các ảnh bên dưới, trừ icon, được chụp lại từ bản debug `0.2.0-rc.28` với dữ liệu giả.

## Xem giao diện với dữ liệu mẫu

1. Để xem dữ liệu mẫu, dùng APK Watch debug từ tác vụ `:watch:assembleDebug` trên AVD Wear OS. Để thử chuyển tiếp, cài APK phone preview cùng cặp và ghép thiết bị theo [hướng dẫn ghép nối và cấp quyền](../../KIEM-THU.md).
2. Trên đồng hồ mở **Wear Bridge → Cài đặt**. Cấp quyền thông báo, mở **Kiểm tra và chẩn đoán**, chọn **Mẫu giao diện** rồi quay lại danh sách. Mẫu có tên và ảnh giả. Nút trả lời và nút gọi của mẫu chỉ dùng để xem bố cục.
3. Trên màn chính, cuộc gọi của **Nguyễn Thị Minh Anh** nằm dưới **Cuộc gọi đến**, trên phần **Tin gần đây**, khi cuộc gọi mẫu còn hiệu lực. Mở dòng đó trong 90 giây để thấy **Nhận** và **Từ chối**. Ở lại đến khi hết hạn để thấy trạng thái kết thúc. Có thể tạo lại mẫu từ **Kiểm tra và chẩn đoán**.
4. Mở dòng của Minh Anh, app Messenger. Đọc hai tin của Minh Anh và kiểm tra tên chỉ xuất hiện ở đầu màn. Nút **Trả lời** mở ô soạn có tên đích. Tăng cỡ chữ hệ thống rồi cuộn để kiểm tra còn thao tác được.
5. Mở dòng của app Telegram. Cuộn tới hai dòng **Mở ảnh**. Chạm từng dòng để xem riêng hai tin có cùng nội dung ảnh. Khi thẻ cũ từ RC15 chỉ còn snapshot, app vẫn đọc lịch sử chữ còn hạn và ảnh mới nhất có trong snapshot.

| Ảnh chụp synthetic trên AVD Wear OS 6, 454 × 454 | Bằng chứng |
| --- | --- |
| [01 · Thông báo](01-thong-bao.png) | Cuộc gọi đứng đầu, sau đó là từng cuộc trò chuyện (ảnh từ `0.2.0-rc.29`) |
| [02 · Đọc tin](02-doc-tin.png) | Tên đích, tên app, hai tin và nút trả lời |
| [03 · Cuộc gọi](03-cuoc-goi.png) | Hai nút có nhãn, người gọi và nguồn |
| [04 · Hai tin có ảnh](04-hai-anh.png) | Hai vị trí ảnh độc lập trong cùng luồng |
| [05 · Cỡ chữ 130%](05-co-chu-130.png) | Cuộn đến nút trả lời khi tăng cỡ chữ |
| [06 · Mở riêng ảnh thứ hai](06-mo-anh.png) | Ảnh synthetic mở trong màn riêng |
| [07 · Icon launcher](07-icon-launcher.png) | Bong bóng chat và nhịp cầu trên nền teal |
| [08 · Cuộc gọi hết hạn](08-cuoc-goi-het-han.png) | Trạng thái kết thúc khi hết hạn, nay là 90 giây |

## Kiểm tra trên cặp máy thật

- Bật từng nguồn cần thử trên phone. Gửi tin vào hai luồng của cùng app, rồi mở Wear Bridge. Mỗi luồng có một dòng riêng trong **Tin gần đây**. Mở từng dòng rồi đối chiếu tên đích và cuộc trò chuyện thực sự nhận tin. Thử hai người cùng tên trong nhóm và hai tin dùng cùng một ảnh.
- Gọi từ một tài khoản thử. Mở màn cuộc gọi qua thẻ, thử nhận và từ chối trên hai cuộc riêng, rồi để bên gọi cúp trước khi thao tác ở lần thứ ba. Đối chiếu với phía gọi. Trạng thái chuyển thao tác trên đồng hồ chỉ phản ánh việc chuyển lệnh.
- Kiểm tra giao diện và thứ tự ở ngăn thông báo của Wear OS. Mỗi cuộc trò chuyện giữ một thẻ tin. Wear OS quyết định cách trình bày và sắp xếp ngăn thông báo. Ưu tiên cuộc gọi đang reo áp dụng trong danh sách Wear Bridge.

Ảnh chụp dùng AVD riêng với dữ liệu tạo trên đồng hồ. Chuyển tiếp Data Layer, tác vụ OTT, cuộc gọi thực và thứ tự thẻ trên Galaxy Watch8 còn cần xác nhận trên S24 Ultra và Watch8.
