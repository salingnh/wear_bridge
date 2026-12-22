package vn.nam.wearbridge;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.telecom.Connection;
import android.telecom.ConnectionRequest;
import android.telecom.ConnectionService;
import android.telecom.DisconnectCause;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import java.util.UUID;
import java.util.function.Consumer;

public final class MessengerConnectionService extends ConnectionService {
    private static final String REQUEST_ID = "vn.nam.wearbridge.telecom.request";
    enum Action { ANSWER, REJECT, DISCONNECT }

    interface Platform {
        boolean add(String id);
        void unregister();
    }

    static final class Call {
        final String id = UUID.randomUUID().toString();
        final Context context;
        final Consumer<Action> actions;
        final long expires = SystemClock.elapsedRealtime() + Packet.CALL_TTL;
        final Platform platform;
        String caller;
        boolean active;
        BridgeConnection connection;

        Call(Context context, String caller, Consumer<Action> actions, Platform platform) {
            this.context = context;
            this.caller = caller;
            this.actions = actions;
            this.platform = platform;
        }
    }

    private static Call current;
    private BridgeConnection ownedConnection;

    static Platform platform(Context context) {
        TelecomManager telecom = context.getSystemService(TelecomManager.class);
        PhoneAccountHandle handle = handle(context);
        return new Platform() {
            @Override public boolean add(String id) {
                if (telecom == null || !context.getPackageManager()
                        .hasSystemFeature(PackageManager.FEATURE_TELECOM)) return false;
                telecom.registerPhoneAccount(PhoneAccount.builder(handle, "Wear Bridge")
                        .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED).build());
                if (!telecom.isIncomingCallPermitted(handle)) return false;
                Bundle extras = new Bundle();
                extras.putString(REQUEST_ID, id);
                telecom.addNewIncomingCall(handle, extras);
                return true;
            }

            @Override public void unregister() {
                if (telecom != null) telecom.unregisterPhoneAccount(handle);
            }
        };
    }

    static synchronized Call offer(Context context, String caller, Consumer<Action> actions, Platform platform) {
        if (current != null || !PhoneState.messengerTelecomEnabled(context)) return null;
        Call call = new Call(context, caller, actions, platform);
        current = call;
        try {
            if (platform.add(call.id)) {
                PhoneState.lastTelecom = "Telecom: đã yêu cầu đăng ký Wear Bridge.";
                return call;
            }
        } catch (RuntimeException ignored) {
            // Preserve the source notification and Data Layer even on OEM errors.
        }
        close(call, DisconnectCause.ERROR);
        PhoneState.lastTelecom = "Telecom: không khả dụng hoặc từ chối; dùng cảnh báo hiện có.";
        return null;
    }

    static synchronized boolean live(Call call) {
        return call != null && current == call && call.expires > SystemClock.elapsedRealtime()
                && PhoneState.messengerTelecomEnabled(call.context);
    }

    static synchronized void close(Call call, int cause) {
        if (call == null || current != call) return;
        current = null;
        if (call.connection != null) {
            call.connection.setDisconnected(new DisconnectCause(cause));
            call.connection.destroy();
        }
        try {
            call.platform.unregister();
        } catch (RuntimeException ignored) {
            PhoneState.lastTelecom = "Telecom: lỗi hủy tài khoản Wear Bridge.";
            return;
        }
        PhoneState.lastTelecom = "Telecom: đã đóng cuộc gọi Wear Bridge.";
    }

    static synchronized void updateCaller(Call call, String caller) {
        if (!live(call)) return;
        call.caller = caller;
        if (call.connection != null) call.connection.showCaller(caller);
    }

    static synchronized void activate(Call call) {
        if (!live(call)) return;
        call.active = true;
        if (call.connection != null) call.connection.setActive();
    }

    private static PhoneAccountHandle handle(Context context) {
        return new PhoneAccountHandle(new ComponentName(context, MessengerConnectionService.class), "messenger-trial");
    }

    private static String id(ConnectionRequest request) {
        return request == null || request.getExtras() == null ? null : request.getExtras().getString(REQUEST_ID);
    }

    @Override public Connection onCreateIncomingConnection(PhoneAccountHandle account, ConnectionRequest request) {
        if (!handle(this).equals(account)) return failed();
        Connection connection = attach(id(request));
        if (connection instanceof BridgeConnection bridgeConnection) ownedConnection = bridgeConnection;
        return connection;
    }

    @Override public void onDestroy() {
        if (ownedConnection != null) close(ownedConnection.call, DisconnectCause.CANCELED);
        super.onDestroy();
    }

    static synchronized Connection attach(String id) {
        if (!live(current) || !current.id.equals(id) || current.connection != null) return failed();
        current.connection = new BridgeConnection(current);
        PhoneState.lastTelecom = "Telecom: đã tạo cuộc gọi Wear Bridge; màn Samsung chưa xác nhận.";
        return current.connection;
    }

    @Override public void onCreateIncomingConnectionFailed(PhoneAccountHandle account, ConnectionRequest request) {
        if (handle(this).equals(account)) reject(id(request));
    }

    static synchronized void reject(String id) {
        if (current == null || !current.id.equals(id) || current.connection != null) return;
        close(current, DisconnectCause.ERROR);
        PhoneState.lastTelecom = "Telecom: hệ thống từ chối; dùng cảnh báo hiện có.";
    }

    private static Connection failed() {
        return Connection.createFailedConnection(new DisconnectCause(DisconnectCause.ERROR));
    }

    private static final class BridgeConnection extends Connection {
        private final Call call;

        BridgeConnection(Call call) {
            this.call = call;
            setConnectionProperties(PROPERTY_SELF_MANAGED);
            showCaller(call.caller);
            if (call.active) setActive();
            else setRinging();
        }

        void showCaller(String caller) {
            PhoneState.lastTelecomCaller = "Nhãn Telecom: " + (caller.isEmpty() ? "trống."
                    : BridgeListener.isNumericCaller(caller) ? "đã đặt nhãn dạng số." : "đã đặt tên.");
            setCallerDisplayName(caller.isEmpty() ? null : caller,
                    caller.isEmpty() ? TelecomManager.PRESENTATION_UNKNOWN : TelecomManager.PRESENTATION_ALLOWED);
        }

        private void dispatch(Action action) {
            if (live(call)) call.actions.accept(action);
        }

        @Override public void onAnswer() { dispatch(Action.ANSWER); }
        @Override public void onAnswer(int videoState) {
            if (videoState == android.telecom.VideoProfile.STATE_AUDIO_ONLY) onAnswer();
        }
        @Override public void onReject() { dispatch(Action.REJECT); }
        @Override public void onDisconnect() { dispatch(Action.DISCONNECT); }
        @Override public void onAbort() { onDisconnect(); }
    }
}
