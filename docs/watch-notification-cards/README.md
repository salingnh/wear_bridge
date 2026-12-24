# Thẻ thông báo trên đồng hồ

Mọi tên và nội dung trong ảnh là dữ liệu giả. Tạo lại bằng bản debug của đồng hồ:

```bash
adb -s <serial-đồng-hồ> shell am broadcast -n vn.nam.wearbridge/.CardFixture --es scene direct
```

Các mẫu: `direct`, `long`, `again`, `accepted`, `group`, `multi`, `two`, `chats`, `photo`, `photos`, `call`, `clear`. `again` là tin mới sau khi thông báo gốc bị gỡ rồi đăng lại. `accepted` giả lập xác nhận của điện thoại cho câu trả lời mới nhất. Trên đồng hồ thật, chỉ chụp sau khi chạm vào bong bóng của Wear Bridge. Không lướt ngăn thông báo để chụp vì có thể dính tin riêng.

| Ảnh | Nguồn |
| --- | --- |
| [Trước](truoc-emulator.png) | Máy ảo Wear OS 6, 480 × 480 |
| [Sau](sau-emulator.png) | Máy ảo Wear OS 6, 480 × 480 |
| [Sau, trên Watch8](sau-watch8.png) | Watch8 thật, Android 17 |

## Mỗi cuộc trò chuyện một thẻ

[Ảnh thẻ từ bản rc.25](cuoc-tro-chuyen-emulator.png), máy ảo Wear OS 6.

- Mỗi cuộc trò chuyện có thẻ và ô trả lời riêng. Trước đây mỗi ứng dụng một thẻ, nên có cuộc trò chuyện thứ hai là mất ô trả lời.
- Tiêu đề là **Tên · Ứng dụng**, tin nhắn ghi tên người gửi. Tên dài được rút bớt chữ cuối trong tiêu đề để còn chỗ cho ứng dụng, tên đủ nằm ngay trên tin nhắn. [Ảnh thẻ một người từ bản rc.26](the-mot-nguoi-emulator.png), cỡ chữ 1,0 và 1,3.
- Thẻ không có content intent. Wear OS thêm nút mở ứng dụng khi có nó. Chạm vào thẻ thì thẻ mở rộng tại chỗ.
- Wear OS 6 tự nhóm từ hai thẻ, nhưng ngăn thông báo vẫn hiện từng thẻ. Đo với hai và năm thẻ: chạm một lần để mở thẻ, lần thứ hai để chọn biểu tượng cảm xúc, giọng nói hoặc bàn phím. Chưa đo trên Watch8.

## Tên người gọi khi đang reo

Messenger tự tạo một cuộc gọi Telecom trên điện thoại. Đồng hồ nhận nó qua Bluetooth và màn hình gọi của Samsung hiện dãy số ngẫu nhiên.

| Cách | Kết quả |
| --- | --- |
| `CallStyle` không kèm gì | Bị từ chối trên Watch8 và máy ảo: “CallStyle notifications must be for a foreground service or user initated job or use a fullScreenIntent” |
| `CallStyle` từ foreground service chạy nền | Máy ảo từ chối: `ForegroundServiceStartNotAllowedException`. Chưa đo riêng trường hợp chạy nền trên Watch8 |
| `CallStyle` kèm full-screen intent | Watch8 tự mở màn hình gọi của Wear Bridge. Hai cuộc gọi Messenger thật cho thấy màn hình Samsung vẫn nằm trên, nên không dùng |
| Mở màn hình gọi trực tiếp | Watch8 chặn khi không có quyền hiện trên ứng dụng khác |
| Dải tên phủ lên màn hình gọi | Đo trên Watch8 với cuộc gọi Messenger thật: dải tên nằm trên màn hình gọi của Samsung đến khi cúp máy, rồi mất sau khoảng 1 giây |

Thẻ cuộc gọi vì vậy là thẻ thường: tên, ứng dụng, **Nhận**, **Từ chối**. Từ rc.31, thẻ chỉ có khi dải tên không hiện được.

### Nhận ra cuộc gọi đến

| Nguồn | Làm đồng hồ báo | Không làm đồng hồ báo |
| --- | --- | --- |
| WhatsApp, WhatsApp Business, Telegram, Viber, KakaoTalk | `CallStyle` loại cuộc gọi đến | Mọi dạng khác, kể cả thông báo thường có hai nút |
| Zalo | `CallStyle` loại cuộc gọi đến, hoặc category cuộc gọi hay toàn màn hình kèm chữ báo đang reo | Category cuộc gọi mà chữ không báo đang reo, ví dụ “Đang gọi...” |

- WhatsApp đăng thông báo đang reo kèm cờ tóm tắt nhóm. Trước rc.27, Wear Bridge bỏ qua mọi thông báo tóm tắt nên đồng hồ không có thẻ gọi. Từ rc.27, thông báo tóm tắt được nhận khi nguồn khai báo `CallStyle`. Tóm tắt tin nhắn vẫn bị bỏ qua.
- Zalo dùng category cuộc gọi cho cả gọi đi và đang nói chuyện. Chữ báo đang reo của Zalo là “Đang gọi đến”, “Đang gọi video đến”, “Incoming voice call”, “Incoming video call”, và “… mời bạn vào” với cuộc gọi nhóm. Nếu Zalo đổi các câu này ở dạng thông báo thường thì đồng hồ không báo.
- Telegram để tên người gọi trong `CallStyle`. Tiêu đề chỉ là “Telegram Call”. Khi gọi đi hoặc đang nói chuyện, Telegram không dùng `CallStyle`.
- Tên lấy từ người gọi, nếu thiếu thì từ tiêu đề. Tên ứng dụng, câu chung như “Cuộc gọi thoại đến” và dấu “___” không được dùng làm tên.

### Dải tên trên màn gọi

- Mặc định tắt. Có hai cách: **Quyền phủ** và **Trợ năng**. Mỗi lúc chỉ một cách vẽ. Khi cấp cả hai, Quyền phủ được dùng trước. Nếu Android từ chối cách đó, cuộc gọi đang reo chuyển sang cách còn lại.
- Quyền phủ nằm dưới màn hình khóa nên không cần kiểm khóa định kỳ. Trợ năng nằm trên màn hình khóa, nên Wear Bridge kiểm khóa mỗi 250 ms khi đang reo.
- Hai dải đều đục hoàn toàn. Android chỉ cho cửa sổ phủ đục 80% nếu cửa sổ đó để chạm xuyên qua, nên dải của Quyền phủ tự nhận các chạm trên chính nó. Khi đang reo, chạm hoặc vuốt bắt đầu trên dải này không tới màn hình cuộc gọi. Phần bên dưới dải vẫn nhận chạm. Dải của Trợ năng để chạm xuyên qua.
- Dịch vụ trợ năng không nhận sự kiện và không đọc nội dung màn hình.
- Dải phủ 42% chiều cao phía trên, sát viền. Độ cao, nền, độ mờ và chữ đổi được trên điện thoại. Độ cao từ 36% đến 46% theo bước 2%. Các con số nằm ở `CapStyle`. 36% là mức thấp nhất còn đủ hai dòng tên ở cỡ chữ 1.3 trên màn 192 dp. 42% đã chạy với cuộc gọi thật trên Watch8. Vị trí nút của Samsung chưa được đo, nên mức cao nhất chỉ thêm 4%.
- Có mười nền và nền **Tự chọn**. Điện thoại vẽ nền (`CapArt`), nén thành một ảnh WebP 480 × 221 dưới 60 KB rồi gửi kèm lựa chọn trong cùng một mục Data Layer. Phông chữ đã chọn đi cùng cách này. Hình xem trước trên điện thoại dùng đúng các tệp sẽ gửi.
- Đồng hồ (`CapStore`) chỉ giữ một ảnh và một phông chữ, kiểm kích thước và mã băm, thay tệp nguyên vẹn rồi xóa tệp cũ và báo lại **đã cài**. Đồng hồ chỉ tự vẽ nền **Ngọc lục**, **Theo ứng dụng** và **Ảnh người gọi**. Thiếu tệp hay tệp hỏng thì dùng **Ngọc lục** và chữ hệ thống, tên vẫn hiện.
- Kiểm thử đo độ tương phản của chữ với điểm bất lợi nhất phía sau, tối thiểu 4,5:1, cả khi nền chỉ đậm 70% và phía sau là trắng hay đen. Khi cần, một lớp tối hoặc sáng phủ lên nền (`CapGround`). Màu chữ khó đọc bị thay bằng màu tự động. Dưới 70% lớp phủ làm mất màu của phần lớn nền, nên đó là mức thấp nhất.
- Nền được vẽ một lần cho mỗi cuộc gọi. Gói tin lặp lại, khóa máy hay đổi cách hiện không vẽ lại.
- Lựa chọn đi bằng một `DataItem` ở `/wear-bridge/cap-style`, nên vẫn đến sau khi đồng hồ kết nối lại. Đồng hồ lưu bản cuối và dùng từ cuộc gọi kế tiếp, tên đang hiện không đổi giữa chừng. Giá trị lạ hoặc ngoài khoảng được thay bằng mặc định.
- **Xem thử trên đồng hồ** gửi yêu cầu tới `/wear-bridge/cap-try` và hiện tên mẫu trong 5 giây, theo cùng quy tắc với cuộc gọi thật. Cuộc gọi do Wear Bridge chuyển đến thay tên mẫu ngay. Cuộc gọi mà Wear Bridge không chuyển, ví dụ từ nguồn đang tắt, không kết thúc được tên mẫu trước 5 giây.
- Watch8 và máy ảo Wear OS 6 không có trang cài đặt để bật Quyền phủ. Trang hệ thống mở ra chỉ báo không có quyền. Trợ năng bật được trên đồng hồ. Điện thoại bật được Quyền phủ qua Gỡ lỗi không dây, xem [README](../../README.md) ở gốc.
- Khi có cách hiện tên và cuộc gọi có tên người gọi, đồng hồ không đăng thẻ gọi: không nổi lên, không rung, không có trong khay. Điều này cũng đúng khi đồng hồ đang khóa. Thẻ chỉ được đăng khi chưa cấp cách nào, cuộc gọi không có tên, hoặc Android từ chối mọi cửa sổ. Nếu quyền bị rút giữa cuộc gọi, thẻ được đăng một lần và không báo lại. Khi tên hiện được trở lại, thẻ được gỡ.
- Cuộc gọi không có thẻ vẫn nằm ở đầu danh sách trong Wear Bridge trên đồng hồ, với **Nhận** và **Từ chối**. Dữ liệu này chỉ ở trong bộ nhớ. Nếu Wear OS dừng tiến trình khi đang reo, dải tên và dòng này mất, chỉ còn màn hình gọi của Samsung.
- Khi thông báo của Wear Bridge trên đồng hồ bị tắt, dải tên cũng không hiện.
- Tên không hiện khi đồng hồ đang khóa. Mở khóa lúc máy còn reo thì tên hiện, màn hình tắt hoặc khóa lại thì tên ẩn. Phần này đã đo trên máy ảo, chưa đo trên Watch8.
- Thẻ, nút và dải tên giữ đến khi cuộc gọi kết thúc, tối đa 90 giây. Cuộc gọi đo được reo 38 giây, dài hơn hạn 30 giây trước đây. Giới hạn 90 giây chỉ dùng khi tín hiệu kết thúc bị mất.
