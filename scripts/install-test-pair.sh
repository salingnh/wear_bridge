#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 2 || -z "$1" || -z "$2" || "$1" == "$2" ]]; then
    echo "Cách dùng: $0 <serial-điện-thoại> <serial-đồng-hồ>" >&2
    exit 2
fi

phone=$1
watch=$2
root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
phone_apk="$root/phone/build/outputs/apk/debug/phone-debug.apk"
watch_apk="$root/watch/build/outputs/apk/debug/watch-debug.apk"

if ! command -v adb >/dev/null; then
    echo "Cần adb từ Android SDK Platform Tools trong PATH." >&2
    exit 1
fi
if [[ ! -f "$phone_apk" || ! -f "$watch_apk" ]]; then
    echo "Chưa có hai APK debug. Chạy ./gradlew :phone:assembleDebug :watch:assembleDebug từ thư mục repo." >&2
    exit 1
fi

for serial in "$phone" "$watch"; do
    if [[ $(adb -s "$serial" get-state) != device ]]; then
        echo "ADB chưa kết nối hoặc chưa được cấp quyền cho $serial." >&2
        exit 1
    fi
done

phone_features=$(adb -s "$phone" shell pm list features | tr -d '\r')
watch_features=$(adb -s "$watch" shell pm list features | tr -d '\r')
if [[ -z "$phone_features" || -z "$watch_features" ]] ||
    grep -Fxq 'feature:android.hardware.type.watch' <<<"$phone_features" ||
    ! grep -Fxq 'feature:android.hardware.type.watch' <<<"$watch_features"; then
    echo "Không xác nhận được vai trò Android/Wear OS. Kiểm tra thứ tự hai serial." >&2
    exit 1
fi

echo "Điện thoại $(adb -s "$phone" shell getprop ro.product.model)"
echo "Đồng hồ $(adb -s "$watch" shell getprop ro.product.model)"
adb -s "$phone" install -r "$phone_apk"
adb -s "$watch" install -r "$watch_apk"
echo "Đã cài hai APK. Mở Wear Bridge trên mỗi thiết bị và cấp quyền theo KIEM-THU.md."
