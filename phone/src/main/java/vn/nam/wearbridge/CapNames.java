package vn.nam.wearbridge;

/** What the choices are called on the screen. The watch only knows their short names. */
final class CapNames {
    static String of(CapTheme theme) {
        return switch (theme) {
            case CUSTOM -> "Tự chọn";
            case EMERALD -> "Ngọc lục";
            case OCEAN -> "Biển sâu";
            case SUNSET -> "Hoàng hôn";
            case VIOLET -> "Đêm tím";
            case RIM -> "Viền sáng";
            case APP -> "Theo ứng dụng";
            case PICTURE -> "Ảnh người gọi";
            case CITY -> "Phố đêm";
            case CLOUDS -> "Mây hồng";
            case TET -> "Ngày Tết";
        };
    }

    static String of(CapLetters.Font font) {
        return switch (font) {
            case SYSTEM -> "Hệ thống";
            case ROUND -> "Tròn";
            case SERIF -> "Có chân";
            case SCRIPT -> "Viết tay";
        };
    }

    static String of(CapLetters.Weight weight) {
        return switch (weight) {
            case REGULAR -> "Thường";
            case MEDIUM -> "Vừa";
            case BOLD -> "Đậm";
        };
    }

    static String of(CapLetters.Size size) {
        return switch (size) {
            case SMALL -> "Nhỏ";
            case STANDARD -> "Chuẩn";
            case LARGE -> "Lớn";
        };
    }

    static String of(CapLetters.Ink ink) {
        return switch (ink) {
            case AUTO -> "Tự động";
            case WHITE -> "Trắng";
            case YELLOW -> "Vàng";
            case BLACK -> "Đen";
        };
    }

    static String of(CapArt.Direction way) {
        return switch (way) {
            case DOWN -> "Trên xuống";
            case ACROSS -> "Trái sang phải";
            case SLOPE -> "Chéo";
            case CENTER -> "Từ giữa ra";
        };
    }
}
