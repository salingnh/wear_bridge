package vn.nam.wearbridge;

import android.app.Notification;
import android.app.Person;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Receives source notifications, decides what may leave the phone and relays calls. Messages go to MessageRelay. */
public final class BridgeListener extends NotificationListenerService {
    private static volatile BridgeListener connected;
    // Admit ordinary posts separately so bursts cannot fill slots needed by removals and replies.
    private final Semaphore pendingPosts = new Semaphore(24);
    private final AtomicLong postOverload = new AtomicLong();
    private final ExecutorService events = Executors.newSingleThreadExecutor(
            action -> new Thread(action, "wear-bridge-events"));
    private final PacketSender packetSender;
    private final MessageRelay messages;
    private final WatchActions watchActions = new WatchActions(this);
    private volatile Object connection;
    private final LinkedHashMap<String, SourceItem> items = new LinkedHashMap<>(40, .75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, SourceItem> entry) {
            if (size() <= 128) return false;
            retire(entry.getValue());
            return true;
        }
    };

    interface PacketSender {
        void send(Context context, Packet packet, BooleanSupplier stillCurrent);
    }

    /** One notification event, with the listener connection and overload count it arrived under. */
    record Post(StatusBarNotification sbn, PhoneState.Source source, boolean fixture, Object connection,
            long admittedAtOverload) {}

    public BridgeListener() {
        this(Preview::decode, PhoneState::send);
    }

    BridgeListener(ImageQueue.Reader imageReader, PacketSender packetSender) {
        this.packetSender = packetSender;
        messages = new MessageRelay(this, imageReader);
    }

    static void reply(Packet request, Consumer<String> callback) {
        BridgeListener listener = connected;
        if (listener == null || !listener.enqueue(() -> callback.accept(listener.watchActions.reply(request)))) {
            callback.accept(Packet.UNAVAILABLE);
        }
    }

    static void controlCall(Packet request, Consumer<String> callback) {
        BridgeListener listener = connected;
        if (listener == null || !listener.enqueue(() -> callback.accept(listener.watchActions.controlCall(request)))) {
            callback.accept(WatchActions.unavailableCall("Bộ xử lý thông báo chưa sẵn sàng."));
        }
    }

    /** Android has connected the listener, so notifications reach this app. */
    static boolean isListening() { return connected != null; }

    @Override public void onListenerConnected() {
        connection = new Object();
        connected = this;
        // Android connects the listener after an update as well.
        CapSync.afterUpdate(this);
    }

    @Override public void onListenerDisconnected() {
        connection = null;
        if (connected == this) connected = null;
        enqueue(() -> {
            items.values().forEach(this::retire);
            items.clear();
        });
    }

    @Override public void onDestroy() {
        connection = null;
        if (connected == this) connected = null;
        events.shutdownNow();
        messages.stop();
        super.onDestroy();
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        Object session = connection;
        if (sbn == null || session == null) return;
        PhoneState.Source source = PhoneState.Source.from(sbn.getPackageName());
        boolean fixture = NotificationFixture.matches(this, sbn);
        Notification notification = sbn.getNotification();
        if (!allowed(source, fixture)) {
            if (source != null) CallLog.log(this, source, notification, false, false);
            return;
        }
        if (notification == null) return;
        boolean ordinary = source != PhoneState.Source.PHONE
                && !Notification.CATEGORY_CALL.equals(notification.category) && notification.fullScreenIntent == null;
        if (ordinary && !pendingPosts.tryAcquire()) {
            // An omitted update could have superseded an earlier preview of that notification.
            postOverload.incrementAndGet();
            return;
        }
        Post post = new Post(sbn, source, fixture, session, postOverload.get());
        long queued = System.currentTimeMillis();
        boolean submitted = enqueue(() -> {
            try {
                if (isSession(post) && System.currentTimeMillis() - queued < 20_000L && allowed(post)) handle(post);
            } catch (RuntimeException e) {
                PhoneState.lastProbe = "Không đọc được định dạng thông báo.";
            } finally {
                if (ordinary) pendingPosts.release();
            }
        });
        if (!submitted && ordinary) pendingPosts.release();
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn == null || PhoneState.Source.from(sbn.getPackageName()) == null) return;
        String key = sbn.getKey();
        enqueue(() -> {
            SourceItem item = items.remove(key);
            if (item != null) retire(item);
        });
    }

    boolean enqueue(Runnable action) {
        try {
            events.execute(action);
            return true;
        } catch (RejectedExecutionException e) {
            PhoneState.lastProbe = "Đang có nhiều thông báo hoặc kết nối Android đã dừng.";
            return false;
        }
    }

    boolean isConnected() { return connected == this; }

    boolean isSession(Post post) { return connection == post.connection(); }

    /** True if a post was dropped since this one, so its picture may already be out of date. */
    boolean missedPostsSince(Post post) { return postOverload.get() != post.admittedAtOverload(); }

    /** The source is switched on. Diagnostic mode still allows reading it. */
    boolean allowed(Post post) { return allowed(post.source(), post.fixture()); }

    private boolean allowed(PhoneState.Source source, boolean fixture) {
        return fixture || PhoneState.enabled(this, source);
    }

    /** The post may be sent to the watch. */
    boolean forwarding(Post post) {
        return forwarding(post.source(), post.fixture(), post.connection());
    }

    boolean forwarding(StatusBarNotification sbn) {
        return forwarding(PhoneState.Source.from(sbn.getPackageName()), NotificationFixture.matches(this, sbn), connection);
    }

    private boolean forwarding(PhoneState.Source source, boolean fixture, Object session) {
        return session != null && connection == session && allowed(source, fixture)
                && (fixture || !PhoneState.probeOnly(this));
    }

    void send(Packet packet, BooleanSupplier stillCurrent) {
        packetSender.send(getApplicationContext(), packet, stillCurrent);
    }

    SourceItem item(StatusBarNotification sbn) { return items.get(sbn.getKey()); }

    private void handle(Post post) {
        Notification notification = post.sbn().getNotification();
        if (notification == null || notification.extras == null) return;
        Bundle extras = notification.extras;
        String title = Packet.crop(extras.getCharSequence(Notification.EXTRA_TITLE), 120);
        String body = Packet.crop(extras.getCharSequence(Notification.EXTRA_TEXT), 500);
        if (body.isEmpty()) body = Packet.crop(extras.getCharSequence(Notification.EXTRA_BIG_TEXT), 500);
        CallReading call = CallReading.from(post.source(), notification, title, body);
        if (!call.ringing()) CallLog.log(this, post.source(), notification, false, false);
        SourceItem known = item(post.sbn());
        if (call.plainSummary() && (known == null || !known.ringing)) return;
        SourceItem item = items.computeIfAbsent(post.sbn().getKey(), key -> new SourceItem());
        if (call.ringing()) {
            ring(item, post, call, title, body);
            return;
        }
        boolean wasRinging = item.ringing;
        if (wasRinging) endCall(item);
        if (call.callEvent() || wasRinging || post.source() == PhoneState.Source.PHONE) {
            messages.invalidate(item);
            return;
        }
        messages.handle(item, post, title, body);
    }

    private void ring(SourceItem item, Post post, CallReading call, String title, String body) {
        PhoneState.Source source = post.source();
        Notification notification = post.sbn().getNotification();
        Person person = Build.VERSION.SDK_INT >= 34
                && notification.extras.get(Notification.EXTRA_CALL_PERSON) instanceof Person named ? named : null;
        CallActions sourceActions = CallActions.from(post.sbn());
        String caller = call.caller(source, person, sourceActions != null, title, body);
        CallLog.log(this, source, notification, true, !caller.isEmpty());
        PhoneState.lastProbe = source.label + " · Cuộc gọi đến · tên/số: "
                + (caller.isEmpty() ? "không thấy" : "có") + " · nút nhận/từ chối: "
                + (sourceActions == null ? "không có cặp nút hợp lệ" : "có");
        boolean canForward = forwarding(post);
        CallActions actions = canForward && !item.callActionUsed ? sourceActions : null;
        long postTime = post.sbn().getPostTime();
        int fingerprint = Objects.hash("call", caller);
        CallActions.Control current = item.callControl;
        boolean sameControl = actions == null ? current == null
                : current != null && current.matches(postTime, actions);
        if (item.ringing && Objects.equals(item.callFingerprint, fingerprint) && sameControl && canForward) return;
        messages.invalidate(item);
        item.ringing = true;
        item.callFingerprint = canForward ? fingerprint : null;
        long callTime = item.now();
        item.callTime = callTime;
        item.callControl = actions == null ? null
                : new CallActions.Control(UUID.randomUUID().toString(), postTime, actions);
        String token = item.callControl == null ? "" : item.callControl.token();
        send(new Packet("call", item.id, source.label, caller, "", callTime, null, "", "", token)
                .withAvatar(avatar(notification, person, true)).withRequestResponse(),
                () -> item.callTime == callTime && forwarding(post));
    }

    private void retire(SourceItem item) {
        messages.invalidate(item);
        if (item.ringing) endCall(item);
    }

    private void endCall(SourceItem item) {
        item.callTime = 0;
        item.ringing = false;
        item.callFingerprint = null;
        item.callControl = null;
        item.callActionUsed = false;
        send(new Packet("clear", item.id, "", "", "", item.now(), null), () -> true);
    }

    /** A large icon belongs to the shown name only outside groups, where it can be the group picture. */
    byte[] avatar(Notification notification, Person person, boolean largeIconIsPerson) {
        byte[] picture = person == null ? null : Preview.avatar(this, person.getIcon());
        return picture == null && largeIconIsPerson ? Preview.avatar(this, notification.getLargeIcon()) : picture;
    }
}
