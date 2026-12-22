# Thẻ thông báo trên đồng hồ

Mọi tên và nội dung trong ảnh là dữ liệu giả. Tạo lại bằng bản debug của đồng hồ:

```bash
adb -s <serial-đồng-hồ> shell am broadcast -n vn.nam.wearbridge/.CardFixture --es scene direct
```

Các mẫu: `direct`, `group`, `multi`, `photo`, `photos`, `call`, `clear`. Trên đồng hồ thật, chỉ chụp sau khi chạm vào bong bóng của Wear Bridge. Không lướt ngăn thông báo để chụp vì có thể dính tin riêng.

| Ảnh | Nguồn |
| --- | --- |
| [Trước](truoc-emulator.png) | Máy ảo Wear OS 6, 480 × 480 |
| [Sau](sau-emulator.png) | Máy ảo Wear OS 6, 480 × 480 |
| [Sau, trên Watch8](sau-watch8.png) | Watch8 thật, Android 17 |

## Tên người gọi khi đang reo

Messenger tự tạo một cuộc gọi Telecom trên điện thoại. Đồng hồ nhận nó qua Bluetooth và màn hình gọi của Samsung hiện dãy số ngẫu nhiên.

| Cách | Kết quả |
| --- | --- |
| `CallStyle` không kèm gì | Bị từ chối trên Watch8 và máy ảo: “CallStyle notifications must be for a foreground service or user initated job or use a fullScreenIntent” |
| `CallStyle` từ foreground service chạy nền | Máy ảo từ chối: `ForegroundServiceStartNotAllowedException`. Chưa đo riêng trường hợp chạy nền trên Watch8 |
| `CallStyle` kèm full-screen intent | Watch8 tự mở màn hình gọi của Wear Bridge. Hai cuộc gọi Messenger thật cho thấy màn hình Samsung vẫn nằm trên, nên không dùng |
| Mở màn hình gọi trực tiếp | Watch8 chặn khi không có quyền hiện trên ứng dụng khác |

Thẻ cuộc gọi vì vậy là thẻ thường: tên, ứng dụng, **Nhận**, **Từ chối**.
