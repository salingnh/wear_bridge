package vn.nam.wearbridge;

/** What the main screen says about the relay: the first thing that stops it, and the one action that fixes it. */
record PhoneStatus(boolean working, String headline, String detail, Fix fix) {
    /** CHECKING and UNKNOWN both mean that nothing is known yet; only an answer from the system counts. */
    enum Watch {
        CHECKING("đang kiểm tra…", "Đang kiểm tra đồng hồ…", ""),
        NEARBY("ở gần", "", ""),
        NONE("không thấy", "Không thấy đồng hồ",
                "Để đồng hồ ở gần, bật Bluetooth và kiểm tra đồng hồ đã cài Wear Bridge."),
        SEVERAL("có nhiều đồng hồ", "Có nhiều đồng hồ",
                "Chỉ để một đồng hồ có Wear Bridge kết nối với điện thoại này."),
        UNKNOWN("chưa kiểm tra được", "Chưa kiểm tra được đồng hồ",
                "Điện thoại chưa trả lời. Kiểm tra kết nối với đồng hồ rồi thử lại.");

        final String label, problem, advice;
        Watch(String label, String problem, String advice) {
            this.label = label;
            this.problem = problem;
            this.advice = advice;
        }

        static Watch nearby(long count) {
            return count == 0 ? NONE : count == 1 ? NEARBY : SEVERAL;
        }
    }

    enum Fix {
        NONE(""), ALLOW_READING("Cấp quyền đọc thông báo"), OPEN_ACCESS("Mở cài đặt quyền"),
        RESUME("Bật chuyển thông báo"), CHECK_WATCH("Kiểm tra lại");

        final String label;
        Fix(String label) { this.label = label; }
    }

    static PhoneStatus of(boolean access, boolean listening, boolean paused, boolean anySource, Watch watch) {
        if (!access) return problem("Chưa hoạt động", "Wear Bridge cần quyền đọc thông báo của điện thoại.", Fix.ALLOW_READING);
        if (paused) return problem("Đang tạm dừng", "Chế độ chỉ chẩn đoán đang bật nên không có gì đến đồng hồ.", Fix.RESUME);
        if (!anySource) return problem("Chưa chọn ứng dụng", "Bật ít nhất một ứng dụng bên dưới.", Fix.NONE);
        if (!listening) {
            return problem("Đang khởi động…", "Nếu dòng này không đổi sau vài giây, hãy tắt rồi bật lại quyền đọc thông báo.",
                    Fix.OPEN_ACCESS);
        }
        return switch (watch) {
            case NEARBY -> new PhoneStatus(true, "Đang hoạt động", "Thông báo mới sẽ được chuyển sang đồng hồ.", Fix.NONE);
            case CHECKING -> problem(watch.problem, "", Fix.NONE);
            case NONE, SEVERAL, UNKNOWN -> problem(watch.problem, watch.advice, Fix.CHECK_WATCH);
        };
    }

    private static PhoneStatus problem(String headline, String detail, Fix fix) {
        return new PhoneStatus(false, headline, detail, fix);
    }
}
