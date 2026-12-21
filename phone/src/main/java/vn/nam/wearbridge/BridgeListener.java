package vn.nam.wearbridge;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public final class BridgeListener extends NotificationListenerService {
    static final int PENDING_IMAGES = 2;
    private static volatile BridgeListener connected;
    // Admit ordinary posts separately so bursts cannot fill slots needed by removals and replies.
    private final Semaphore pendingPosts = new Semaphore(24);
    private final AtomicLong postOverload = new AtomicLong();
    private final ExecutorService events = Executors.newSingleThreadExecutor(
            action -> new Thread(action, "wear-bridge-events"));
    private final ThreadPoolExecutor images = new ThreadPoolExecutor(0, 1, 10L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(PENDING_IMAGES), action -> new Thread(action, "wear-bridge-images"));
    private final ImageReader imageReader;
    private final PacketSender packetSender;
    private volatile Object connection;
    private final LinkedHashMap<String, State> items = new LinkedHashMap<>(40, .75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, State> entry) {
            if (size() <= 128) return false;
            retire(entry.getValue());
            return true;
        }
    };
    private final LinkedHashMap<String, Long> acceptedReplies = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Long> entry) {
            return size() > 128;
        }
    };

    public BridgeListener() {
        this(Preview::decode, PhoneState::send);
    }

    BridgeListener(ImageReader imageReader, PacketSender packetSender) {
        this.imageReader = imageReader;
        this.packetSender = packetSender;
    }

    interface ImageReader {
        Preview decode(Context context, Preview.Source source);
    }

    interface PacketSender {
        void send(Context context, Packet packet, BooleanSupplier stillCurrent);
    }

    private record Message(PhoneState.Source source, boolean fixture, Object connection, long postTime,
            long time, long admittedAtOverload, String name, String body, long messageTime,
            PendingIntent replyIntent) {}

    private static final class Delivery {
        volatile boolean started;
    }

    private static final class State {
        boolean ringing;
        volatile long callTime;
        volatile long revision;
        Integer fingerprint;
        final String id = UUID.randomUUID().toString();
        String replyToken = "";
        long lastTime, postTime;
        Runnable pendingPreview;
        Delivery delivery;

        long now() { return lastTime = Math.max(System.currentTimeMillis(), lastTime + 1); }
        synchronized long advance() { return ++revision; }
        synchronized boolean startDelivery(long expectedRevision, Delivery attempt) {
            if (revision != expectedRevision) return false;
            attempt.started = true;
            return true;
        }
    }

    @Override public void onListenerConnected() {
        connection = new Object();
        connected = this;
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
        images.shutdownNow();
        super.onDestroy();
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        Object session = connection;
        if (sbn == null || session == null) return;
        PhoneState.Source source = PhoneState.Source.from(sbn.getPackageName());
        boolean fixture = NotificationFixture.matches(this, sbn);
        if (!allowed(source, fixture)) return;
        Notification notification = sbn.getNotification();
        if (notification == null) return;
        boolean ordinary = source != PhoneState.Source.PHONE
                && !Notification.CATEGORY_CALL.equals(notification.category) && notification.fullScreenIntent == null;
        if (ordinary && !pendingPosts.tryAcquire()) {
            // An omitted update could have superseded an earlier preview of that notification.
            postOverload.incrementAndGet();
            return;
        }
        long admittedAtOverload = postOverload.get();
        long queued = System.currentTimeMillis();
        boolean submitted = enqueue(() -> {
            try {
                if (connection == session && System.currentTimeMillis() - queued < 20_000L && allowed(source, fixture)) {
                    handle(sbn, source, fixture, session, admittedAtOverload);
                }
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
            State state = items.remove(key);
            if (state != null) retire(state);
        });
    }

    private boolean enqueue(Runnable action) {
        try {
            events.execute(action);
            return true;
        } catch (RejectedExecutionException e) {
            PhoneState.lastProbe = "Đang có nhiều thông báo hoặc kết nối Android đã dừng.";
            return false;
        }
    }

    private boolean allowed(PhoneState.Source source, boolean fixture) {
        return fixture || PhoneState.enabled(this, source);
    }

    private boolean forwarding(StatusBarNotification sbn) {
        return forwarding(PhoneState.Source.from(sbn.getPackageName()), NotificationFixture.matches(this, sbn), connection);
    }

    private boolean forwarding(PhoneState.Source source, boolean fixture, Object session) {
        return session != null && connection == session && allowed(source, fixture)
                && (fixture || !PhoneState.probeOnly(this));
    }

    private void send(Packet packet, BooleanSupplier stillCurrent) {
        packetSender.send(getApplicationContext(), packet, stillCurrent);
    }

    private long invalidatePreview(State state) {
        long revision = state.advance();
        if (state.pendingPreview != null) {
            images.remove(state.pendingPreview);
            state.pendingPreview = null;
        }
        return revision;
    }

    private void retire(State state) {
        invalidatePreview(state);
        if (state.ringing) endCall(state);
    }

    private void endCall(State state) {
        state.callTime = 0;
        state.ringing = false;
        state.fingerprint = null;
        send(new Packet("clear", state.id, "", "", "", state.now(), null), () -> true);
    }

    private void handle(StatusBarNotification sbn, PhoneState.Source source, boolean fixture, Object session,
            long admittedAtOverload) {
        Notification notification = sbn.getNotification();
        if (notification == null || notification.extras == null
                || (notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        Bundle extras = notification.extras;
        State state = items.computeIfAbsent(sbn.getKey(), key -> new State());
        long revision = invalidatePreview(state);
        String title = Packet.crop(extras.getCharSequence(Notification.EXTRA_TITLE), 120);
        String body = Packet.crop(extras.getCharSequence(Notification.EXTRA_TEXT), 500);
        if (body.isEmpty()) body = Packet.crop(extras.getCharSequence(Notification.EXTRA_BIG_TEXT), 500);
        String callText = (title + " " + body).toLowerCase(Locale.ROOT);
        int callType = Build.VERSION.SDK_INT >= 34 ? extras.getInt(Notification.EXTRA_CALL_TYPE) : 0;
        boolean callCategory = Notification.CATEGORY_CALL.equals(notification.category);
        boolean allowLegacyCallDetection = !source.requiresExplicitIncomingCall();
        String announcedCaller = allowLegacyCallDetection ? announcedCaller(title) : "";
        if (allowLegacyCallDetection && announcedCaller.isEmpty()) announcedCaller = announcedCaller(body);
        boolean incomingText = callText.contains("incoming call") || callText.contains("cuộc gọi đến")
                || !announcedCaller.isEmpty();
        boolean callEvent = callCategory || callType != 0;
        boolean incoming = (Build.VERSION.SDK_INT >= 34 && callType == Notification.CallStyle.CALL_TYPE_INCOMING)
                || (allowLegacyCallDetection && callType == 0 && (callCategory || (source != PhoneState.Source.SMS
                        && source != PhoneState.Source.FACEBOOK && incomingText
                        && notification.fullScreenIntent != null))
                        && !nonIncoming(callText));
        if (incoming) {
            Object person = Build.VERSION.SDK_INT >= 34 ? extras.get(Notification.EXTRA_CALL_PERSON) : null;
            String caller = person instanceof Person ? Packet.crop(((Person) person).getName(), 120) : "";
            if (caller.isEmpty()) caller = announcedCaller;
            if (allowLegacyCallDetection && caller.isEmpty() && !title.equalsIgnoreCase(source.label)
                    && !genericCallTitle(title)) caller = title;
            PhoneState.lastProbe = source.label + " · Cuộc gọi đến · tên/số: " + (caller.isEmpty() ? "không thấy" : "có");
            int fingerprint = Objects.hash("call", caller);
            if (state.ringing && Objects.equals(state.fingerprint, fingerprint)) return;
            state.ringing = true;
            state.replyToken = "";
            state.fingerprint = forwarding(source, fixture, session) ? fingerprint : null;
            long callTime = state.now();
            state.callTime = callTime;
            send(new Packet("call", state.id, source.label, caller, "", callTime, null),
                    () -> state.callTime == callTime && forwarding(source, fixture, session));
            return;
        }
        boolean wasRinging = state.ringing;
        if (wasRinging) endCall(state);
        if (callEvent || wasRinging || source == PhoneState.Source.PHONE) {
            state.replyToken = "";
            return;
        }

        Notification.MessagingStyle.Message message = lastMessage(extras);
        Notification.Action action = replyAction(notification);
        boolean messageStyle = "android.app.Notification$MessagingStyle".equals(extras.getString(Notification.EXTRA_TEMPLATE));
        boolean attachment = extras.containsKey(Notification.EXTRA_PICTURE) || extras.containsKey("android.pictureIcon");
        boolean social = source == PhoneState.Source.FACEBOOK && (notification.flags & Notification.FLAG_ONGOING_EVENT) == 0;
        if (message == null && !messageStyle && !Notification.CATEGORY_MESSAGE.equals(notification.category)
                && action == null && !attachment && !social) {
            state.replyToken = "";
            return;
        }
        if (message != null && message.getSenderPerson() == null) {
            // MessagingStyle uses a null sender for a message written by the local user.
            state.replyToken = "";
            return;
        }
        if (message != null && message.getText() != null) body = Packet.crop(message.getText(), 500);
        Person sender = message == null ? null : message.getSenderPerson();
        String name = sender == null ? title : Packet.crop(sender.getName(), 120);
        if (name.isEmpty()) name = title;
        if (name.equalsIgnoreCase(source.label)) name = "";
        Message summary = new Message(source, fixture, session, sbn.getPostTime(), state.now(),
                admittedAtOverload, name, body, message == null ? 0L : message.getTimestamp(),
                action == null ? null : action.actionIntent);
        Preview.Source attachmentSource = Preview.source(extras, message);
        if (attachmentSource == null) {
            publishMessage(state, revision, summary, Preview.NONE);
            return;
        }
        Runnable decode = () -> {
            Preview preview = currentPreview(state, revision, summary) ? readPreview(attachmentSource) : null;
            enqueue(() -> {
                if (state.revision != revision || connection != session) return;
                state.pendingPreview = null;
                if (preview != null && currentPreview(state, revision, summary)) {
                    publishMessage(state, revision, summary, preview);
                }
            });
        };
        state.pendingPreview = decode;
        try {
            images.execute(decode);
        } catch (RejectedExecutionException e) {
            state.pendingPreview = null;
            publishMessage(state, revision, summary, Preview.BUSY);
        }
    }

    private boolean currentPreview(State state, long revision, Message message) {
        return state.revision == revision && connection == message.connection()
                && postOverload.get() == message.admittedAtOverload()
                && message.time() + Packet.MESSAGE_TTL > System.currentTimeMillis();
    }

    private Preview readPreview(Preview.Source source) {
        try {
            return imageReader.decode(getApplicationContext(), source);
        } catch (RuntimeException e) {
            return Preview.UNREADABLE;
        }
    }

    private void publishMessage(State state, long revision, Message message, Preview image) {
        if (!allowed(message.source(), message.fixture())) return;
        String body = message.body();
        PhoneState.lastProbe = message.source().label + " · chữ: " + (body.isEmpty() ? "không thấy" : "có")
                + " · ảnh: " + image.status + " · trả lời: " + (message.replyIntent() == null ? "không thấy" : "có");
        if (image.imageHint && image.bytes == null) {
            String fallback = "Mở ảnh trên điện thoại.";
            body = body.isEmpty() ? fallback : Packet.crop(body, 480 - fallback.length()) + "\n" + fallback;
        }
        if (body.isEmpty() && image.bytes == null) {
            state.replyToken = "";
            return;
        }

        int fingerprint = Objects.hash(message.name(), body, message.messageTime(),
                Arrays.hashCode(image.bytes), message.replyIntent());
        state.postTime = message.postTime();
        if (!forwarding(message.source(), message.fixture(), message.connection())) {
            state.fingerprint = null;
            state.replyToken = "";
            return;
        }
        boolean unchanged = Objects.equals(state.fingerprint, fingerprint);
        if (unchanged && state.delivery != null && state.delivery.started) return;
        state.fingerprint = fingerprint;
        if (!unchanged && message.replyIntent() != null) state.replyToken = UUID.randomUUID().toString();
        if (message.replyIntent() == null) state.replyToken = "";
        Delivery delivery = new Delivery();
        state.delivery = delivery;
        send(new Packet("msg", state.id, message.source().label, message.name(), body,
                message.time(), image.bytes, state.replyToken),
                () -> forwarding(message.source(), message.fixture(), message.connection())
                        && (image.bytes == null || postOverload.get() == message.admittedAtOverload())
                        && state.startDelivery(revision, delivery));
    }

    private static boolean nonIncoming(String text) {
        return text.contains("missed call") || text.contains("cuộc gọi nhỡ") || text.contains("gọi nhỡ")
                || text.contains("ongoing call") || text.contains("in call") || text.contains("outgoing call")
                || text.contains("đang gọi điện") || text.contains("đang trong cuộc gọi")
                || text.contains("cuộc gọi đi") || text.contains("call ended") || text.contains("đã kết thúc");
    }

    private static boolean genericCallTitle(String title) {
        String text = title.toLowerCase(Locale.ROOT);
        return text.contains("incoming call") || text.contains("cuộc gọi") || text.equals("phone")
                || text.equals("điện thoại");
    }

    private static String announcedCaller(String line) {
        String lower = line.toLowerCase(Locale.ROOT);
        for (String prefix : new String[]{"incoming call from ", "cuộc gọi đến từ "}) {
            if (lower.startsWith(prefix)) return Packet.crop(line.substring(prefix.length()), 120);
        }
        for (String suffix : new String[]{" is calling you", " đang gọi cho bạn"}) {
            if (lower.endsWith(suffix)) return Packet.crop(line.substring(0, line.length() - suffix.length()), 120);
        }
        return "";
    }

    private static Notification.MessagingStyle.Message lastMessage(Bundle extras) {
        Parcelable[] history = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (history == null) return null;
        Notification.MessagingStyle.Message newest = null;
        for (Notification.MessagingStyle.Message message : Notification.MessagingStyle.Message.getMessagesFromBundleArray(history)) {
            if (newest == null || message.getTimestamp() >= newest.getTimestamp()) newest = message;
        }
        return newest;
    }

    private static Notification.Action replyAction(Notification notification) {
        Notification.Action phoneAction = replyAction(notification.actions);
        if (phoneAction != null) return phoneAction;
        return replyAction(new Notification.WearableExtender(notification).getActions().toArray(new Notification.Action[0]));
    }

    private static Notification.Action replyAction(Notification.Action[] actions) {
        if (actions == null) return null;
        Notification.Action fallback = null;
        for (Notification.Action action : actions) {
            if (action == null || action.actionIntent == null || freeForm(action) == null) continue;
            if (Build.VERSION.SDK_INT >= 31 && (action.actionIntent.isActivity()
                    || action.actionIntent.isImmutable() || action.isAuthenticationRequired())) continue;
            if (action.getSemanticAction() == Notification.Action.SEMANTIC_ACTION_REPLY) return action;
            if (action.getSemanticAction() == Notification.Action.SEMANTIC_ACTION_NONE && fallback == null) {
                String label = Packet.crop(action.title, 100).toLowerCase(Locale.ROOT);
                if (label.contains("reply") || label.contains("trả lời") || label.contains("phản hồi")
                        || label.equals("답장")) fallback = action;
            }
        }
        return fallback;
    }

    private static RemoteInput freeForm(Notification.Action action) {
        RemoteInput[] inputs = action.getRemoteInputs();
        if (inputs != null) {
            for (RemoteInput input : inputs) if (input.getAllowFreeFormInput()) return input;
        }
        return null;
    }

    static void reply(Packet request, Consumer<String> callback) {
        BridgeListener listener = connected;
        if (listener == null || !listener.enqueue(() -> callback.accept(listener.deliverReply(request)))) {
            callback.accept(Packet.UNAVAILABLE);
        }
    }

    private String deliverReply(Packet request) {
        long now = System.currentTimeMillis();
        Long acceptedUntil = acceptedReplies.get(request.id);
        if (acceptedUntil != null && acceptedUntil > now) return Packet.ACCEPTED;
        if (connected != this || request.expires() <= now) return Packet.UNAVAILABLE;
        try {
            for (StatusBarNotification sbn : getActiveNotifications()) {
                State state = items.get(sbn.getKey());
                if (state == null || !request.id.equals(state.replyToken) || state.postTime != sbn.getPostTime()
                        || state.lastTime + Packet.MESSAGE_TTL <= now || !forwarding(sbn)) continue;
                Notification.Action action = replyAction(sbn.getNotification());
                if (action == null || (Build.VERSION.SDK_INT >= 31 && action.isAuthenticationRequired())) return Packet.UNAVAILABLE;
                RemoteInput input = freeForm(action);
                Bundle result = new Bundle();
                result.putCharSequence(input.getResultKey(), request.text);
                Intent fillIn = new Intent();
                RemoteInput.addResultsToIntent(new RemoteInput[]{input}, fillIn, result);
                RemoteInput.setResultsSource(fillIn, RemoteInput.SOURCE_FREE_FORM_INPUT);
                action.actionIntent.send(this, 0, fillIn);
                acceptedReplies.put(request.id, state.lastTime + Packet.MESSAGE_TTL);
                return Packet.ACCEPTED;
            }
            return Packet.UNAVAILABLE;
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            return Packet.FAILED;
        }
    }
}
