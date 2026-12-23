package vn.nam.wearbridge;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Process;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import java.util.List;
import java.util.function.Consumer;

/** Switches the overlay of the watch on from the phone, over Wireless debugging. Reads nothing from its intent. */
public final class GrantActivity extends Activity {
    private static int open;
    private GrantFlow flow;
    private TextView search, status;
    private RadioGroup choice;
    private LinearLayout before, find, enter, last, typed;
    private Button byHand, go, again;
    private EditText code;
    private List<Endpoint> listed;
    private final RadioGroup.OnCheckedChangeListener picking = (group, id) -> {
        if (id > 0) flow.pick(listed.get(id - 1));
    };
    private WatchGrant.Result shown;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        open++;
        // The pairing page of the watch closes when the connection sleeps, and the user looks at two devices.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        flow = (GrantFlow) getLastNonConfigurationInstance();
        if (flow == null) flow = new GrantFlow(getApplicationContext());
        if (flow.result != null && flow.result.on()) done();
        else ask();
    }

    @Override public Object onRetainNonConfigurationInstance() {
        return flow;
    }

    @Override protected void onStart() {
        super.onStart();
        flow.show(this::update);
        update();
    }

    @Override protected void onStop() {
        flow.hide();
        super.onStop();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        open--;
        // The key exists only in the memory of this process.
        if (isFinishing() && open == 0) Process.killProcess(Process.myPid());
    }

    private void ask() {
        LinearLayout box = PhoneUi.screen(this, "Bật quyền từ điện thoại");
        PhoneUi.paragraph(this, box, "Wear Bridge kết nối tới đồng hồ qua Wi-Fi và bật **quyền hiển thị trên ứng dụng khác** cho Wear Bridge "
                + "trên đồng hồ. Không thay đổi gì khác. Chỉ cần làm một lần.");
        PhoneUi.paragraph(this, box, "Galaxy Watch8 không có trang để tắt lại quyền này. Muốn tắt, hãy gỡ Wear Bridge khỏi đồng hồ.");

        before = part(box);
        PhoneUi.section(this, before, "1. Chuẩn bị đồng hồ");
        LinearLayout prepare = card(before);
        PhoneUi.paragraph(this, prepare, "**Wi-Fi:** kết nối đồng hồ và điện thoại vào cùng một mạng Wi-Fi.");
        PhoneUi.paragraph(this, prepare, "**Tùy chọn nhà phát triển:** nếu chưa có trong Cài đặt của đồng hồ, mở phần thông tin phần mềm "
                + "và chạm **Phiên bản phần mềm** nhiều lần đến khi đồng hồ báo đã bật.");
        PhoneUi.paragraph(this, prepare, "**Gỡ lỗi không dây:** trong Tùy chọn nhà phát triển, bật **Gỡ lỗi ADB** rồi **Gỡ lỗi không dây**.");
        PhoneUi.paragraph(this, prepare, "**Trang ghép nối:** trong Gỡ lỗi không dây, chọn **Ghép nối thiết bị mới**. Để trang này mở "
                + "và giữ màn hình đồng hồ sáng.");
        LinearLayout.LayoutParams face = new LinearLayout.LayoutParams(Ui.px(this, PairingFace.SIZE), Ui.px(this, PairingFace.SIZE));
        face.gravity = Gravity.CENTER_HORIZONTAL;
        face.topMargin = Ui.px(this, 12);
        prepare.addView(new PairingFace(this), face);

        find = part(box);
        PhoneUi.section(this, find, "2. Tìm đồng hồ");
        LinearLayout found = card(find);
        search = PhoneUi.paragraph(this, found, "");
        search.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        choice = new RadioGroup(this);
        found.addView(choice, new LinearLayout.LayoutParams(-1, -2));
        typed = part(found);
        field(typed, "Địa chỉ và cổng trên trang ghép nối", PairingFace.ADDRESS, 21,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, flow.address, text -> flow.address = text);
        byHand = PhoneUi.link(this, found, "", () -> {
            flow.byHand = !flow.byHand;
            flow.result = null;
            update();
        });

        enter = part(box);
        PhoneUi.section(this, enter, "3. Nhập mã");
        code = field(card(enter), "Mã 6 chữ số trên đồng hồ", PairingFace.CODE, 6, InputType.TYPE_CLASS_NUMBER, flow.code, text -> {
            flow.code = text;
            // The button is below the keyboard.
            if (WatchGrant.isCode(text)) hideKeyboard();
        });

        last = part(box);
        PhoneUi.section(this, last, "Cổng kết nối");
        LinearLayout port = card(last);
        PhoneUi.paragraph(this, port, "Đã ghép nối. Trên đồng hồ, quay lại trang chính của **Gỡ lỗi không dây** và xem **Địa chỉ IP và cổng**. "
                + "Cổng ở đó khác với lúc ghép nối.");
        field(port, "Số sau dấu hai chấm", "41234", 21, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, flow.port, text -> flow.port = text);

        status = PhoneUi.paragraph(this, box, "");
        status.setPadding(0, Ui.px(this, 16), 0, 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE);
        go = PhoneUi.primary(this, box, "Bật quyền", () -> {
            hideKeyboard();
            flow.start();
        });
        again = PhoneUi.link(this, box, "Ghép nối lại", () -> {
            flow.forget();
            flow.result = null;
            update();
        });
        OverlayGrant.licences(this, box);
    }

    private void hideKeyboard() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindow().getDecorView().getWindowToken(), 0);
    }

    private void update() {
        if (flow.result != null && flow.result.on()) {
            if (search != null) done();
            return;
        }
        boolean paired = flow.paired(), busy = flow.busy();
        List<Endpoint> devices = flow.devices();
        show(before, !paired);
        show(find, !paired);
        show(enter, !paired);
        show(last, paired && flow.askPort);
        show(again, paired && !busy);
        show(typed, flow.byHand);
        show(choice, !flow.byHand && !devices.isEmpty());
        byHand.setText(flow.byHand ? "Tìm tự động" : "Nhập địa chỉ bằng tay");
        PhoneUi.set(search, flow.byHand ? "" : !flow.wifi.connected() ? "Điện thoại chưa kết nối Wi-Fi."
                : devices.isEmpty() ? "Đang tìm đồng hồ đang mở trang ghép nối…"
                : devices.size() == 1 ? "Đã thấy một thiết bị. Kiểm tra địa chỉ có khớp với đồng hồ không."
                : "Có nhiều thiết bị. Chọn địa chỉ đang hiện trên đồng hồ của bạn.");
        list(devices);
        if (!busy && flow.code.isEmpty() && code.length() > 0) code.setText("");
        go.setEnabled(!busy);
        go.setAlpha(busy ? .5f : 1);
        PhoneUi.set(status, busy ? progress(flow.step) : flow.result == null ? "" : problem(flow.result));
        status.setTextColor(getColor(busy || flow.result == null ? R.color.text : R.color.warning));
        if (flow.result != shown) {
            shown = flow.result;
            // The button and the message are at the end of the page.
            if (shown != null) go.post(() -> go.requestRectangleOnScreen(new android.graphics.Rect(0, 0, go.getWidth(), go.getHeight())));
        }
    }

    private void list(List<Endpoint> devices) {
        if (!devices.equals(listed)) {
            listed = devices;
            choice.setOnCheckedChangeListener(null);
            choice.clearCheck();
            choice.removeAllViews();
            for (int i = 0; i < devices.size(); i++) {
                RadioButton device = new RadioButton(this);
                device.setId(i + 1);
                device.setText(devices.get(i).host() + ":" + devices.get(i).port());
                device.setTextSize(16);
                device.setTextColor(getColor(R.color.text));
                device.setMinHeight(Ui.px(this, 48));
                choice.addView(device, new RadioGroup.LayoutParams(-1, -2));
            }
            choice.setOnCheckedChangeListener(picking);
        }
        int chosen = devices.indexOf(flow.chosen);
        if (chosen < 0 || choice.getCheckedRadioButtonId() == chosen + 1) return;
        choice.setOnCheckedChangeListener(null);
        choice.check(chosen + 1);
        choice.setOnCheckedChangeListener(picking);
    }

    private void done() {
        search = null;
        LinearLayout box = PhoneUi.screen(this, flow.result == WatchGrant.Result.DONE ? "Đã bật quyền" : "Quyền đã bật sẵn");
        PhoneUi.paragraph(this, box, flow.result == WatchGrant.Result.DONE
                ? "Đồng hồ xác nhận Wear Bridge đã có quyền hiển thị trên ứng dụng khác. Tên người gọi sẽ hiện phía trên màn hình cuộc gọi."
                : "Đồng hồ cho biết Wear Bridge đã có quyền này từ trước. Không có gì bị thay đổi.");
        PhoneUi.section(this, box, "Việc nên làm bây giờ");
        LinearLayout after = card(box);
        PhoneUi.paragraph(this, after, "**Tắt Gỡ lỗi không dây** trên đồng hồ. Quyền phủ vẫn giữ.");
        PhoneUi.paragraph(this, after, "Đồng hồ còn giữ mục **WearBridge** trong danh sách thiết bị đã ghép nối ở trang Gỡ lỗi không dây, "
                + "cho đến khi bạn xóa ở đó. Khóa kết nối trên điện thoại bị bỏ khi bạn đóng màn này, nên mục đó không dùng lại được.");
        PhoneUi.paragraph(this, box, "Để xem thử, mở Wear Bridge trên đồng hồ, chọn **Cài đặt → Tên trên màn gọi**.");
        PhoneUi.primary(this, box, "Xong", this::finish);
    }

    private static String progress(WatchGrant.Step step) {
        return switch (step) {
            case PAIRING -> "Đang ghép nối…";
            case SEARCHING -> "Đã ghép nối. Đang tìm cổng kết nối…";
            case CONNECTING -> "Đang kết nối…";
            case CHECKING -> "Đang kiểm tra đồng hồ…";
            case ALLOWING -> "Đang bật quyền…";
        };
    }

    static String problem(WatchGrant.Result result) {
        return switch (result) {
            case DONE, ALREADY_ON -> "";
            case NO_WIFI -> "Điện thoại chưa kết nối Wi-Fi. Kết nối vào cùng mạng với đồng hồ rồi thử lại.";
            case NO_DEVICE -> "Chưa thấy đồng hồ. Mở trang Ghép nối thiết bị mới trên đồng hồ, hoặc nhập địa chỉ bằng tay.";
            case CHOOSE -> "Chọn địa chỉ đang hiện trên đồng hồ của bạn trước.";
            case BAD_ADDRESS -> "Địa chỉ chưa đúng. Nhập cả địa chỉ và cổng như trên trang ghép nối, ví dụ " + PairingFace.ADDRESS + ".";
            case BAD_CODE -> "Mã phải có đủ 6 chữ số.";
            case BAD_PORT -> "Cổng chưa đúng. Nhập số sau dấu hai chấm ở trang chính của Gỡ lỗi không dây.";
            case THIS_PHONE -> "Đây là địa chỉ của điện thoại này. Nhập địa chỉ đang hiện trên đồng hồ.";
            case OTHER_NETWORK -> "Điện thoại và đồng hồ không ở cùng một mạng Wi-Fi. Kết nối cả hai vào cùng một mạng rồi thử lại.";
            case ASLEEP -> "Đồng hồ không trả lời. Chạm để bật sáng màn hình đồng hồ, kiểm tra Wi-Fi của đồng hồ rồi thử lại. "
                    + "Một số mạng Wi-Fi công cộng chặn các thiết bị kết nối với nhau.";
            case PAIRING_CLOSED -> "Trang ghép nối trên đồng hồ đã đóng. Mở lại Ghép nối thiết bị mới và nhập mã mới.";
            case WRONG_CODE -> "Mã sai hoặc đã hết hạn. Mở lại Ghép nối thiết bị mới trên đồng hồ và nhập mã đang hiện.";
            case NEED_PORT -> "Đã ghép nối nhưng chưa thấy cổng kết nối. Nhập cổng ở trên rồi bấm Bật quyền lần nữa.";
            case CONNECT_REFUSED -> "Đồng hồ từ chối kết nối. Kiểm tra Gỡ lỗi không dây còn bật và cổng còn đúng rồi thử lại.";
            case NOT_PAIRED -> "Đồng hồ không còn nhận ghép nối này. Mở lại Ghép nối thiết bị mới và nhập mã mới.";
            case LOST -> "Mất kết nối giữa chừng. Bật sáng màn hình đồng hồ rồi thử lại.";
            case NOT_WATCH -> "Thiết bị này không phải đồng hồ. Wear Bridge không thay đổi gì trên đó. "
                    + "Nếu muốn, xóa mục WearBridge khỏi danh sách thiết bị đã ghép nối của nó.";
            case NOT_INSTALLED -> "Đồng hồ này chưa cài Wear Bridge. Cài Wear Bridge trên đồng hồ rồi thử lại.";
            case REFUSED -> "Đồng hồ không cho bật quyền này. Hãy dùng cách Trợ năng, bật ngay trên đồng hồ.";
        };
    }

    private EditText field(LinearLayout box, String label, String example, int length, int type, String text, Consumer<String> changed) {
        TextView title = PhoneUi.paragraph(this, box, label);
        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        // The flow keeps the text, and a code must not get into the saved state.
        field.setSaveEnabled(false);
        title.setLabelFor(field.getId());
        field.setInputType(type);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(length)});
        field.setHint(example);
        field.setText(text);
        field.setTextSize(20);
        field.setTextColor(getColor(R.color.text));
        field.setHintTextColor(getColor(R.color.switch_off));
        field.setMinHeight(Ui.px(this, 48));
        field.setPadding(Ui.px(this, 14), Ui.px(this, 8), Ui.px(this, 14), Ui.px(this, 8));
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        GradientDrawable frame = new GradientDrawable();
        frame.setCornerRadius(Ui.px(this, 12));
        frame.setStroke(Ui.px(this, 1), getColor(R.color.switch_off));
        field.setBackground(frame);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence before, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence now, int start, int before, int count) {}

            @Override public void afterTextChanged(Editable now) {
                changed.accept(now.toString());
            }
        });
        box.addView(field, new LinearLayout.LayoutParams(-1, -2));
        return field;
    }

    private LinearLayout card(LinearLayout box) {
        LinearLayout card = PhoneUi.card(this, box);
        PhoneUi.padded(this, card);
        return card;
    }

    /** A part of the page that can be hidden. */
    private LinearLayout part(LinearLayout box) {
        LinearLayout part = new LinearLayout(this);
        part.setOrientation(LinearLayout.VERTICAL);
        box.addView(part, new LinearLayout.LayoutParams(-1, -2));
        return part;
    }

    private static void show(View view, boolean visible) {
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
    }
}
