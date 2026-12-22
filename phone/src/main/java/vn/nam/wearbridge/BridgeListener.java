package vn.nam.wearbridge;

import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.telecom.DisconnectCause;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
import java.util.function.Function;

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
    private final Function<Context, MessengerConnectionService.Platform> telecomPlatform;
    private final Handler telecomTimer = new Handler(Looper.getMainLooper());
    private final SharedPreferences.OnSharedPreferenceChangeListener telecomSettings = (prefs, key) -> {
        if ((key == null || PhoneState.MESSENGER_TELECOM.equals(key) || "probe_only".equals(key)
                || PhoneState.Source.MESSENGER.packages[0].equals(key))
                && !PhoneState.messengerTelecomEnabled(this)) enqueue(this::closeTelecomCalls);
    };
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
        this(imageReader, packetSender, MessengerConnectionService::platform);
    }

    BridgeListener(ImageReader imageReader, PacketSender packetSender,
            Function<Context, MessengerConnectionService.Platform> telecomPlatform) {
        this.telecomPlatform = telecomPlatform;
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
            long time, long admittedAtOverload, long epoch, String name, String body,
            long sourceTime, SenderId senderId, ReplyTarget reply,
            String conversation, boolean direct) {}

    private record SenderId(String key, String uri) {
        static SenderId from(Person person) {
            return person == null ? new SenderId(null, null)
                    : new SenderId(identity(person.getKey()), identity(person.getUri()));
        }

        private static String identity(String value) {
            return value == null || value.trim().isEmpty() ? null : signature(value);
        }

        boolean distinctFrom(SenderId other) {
            if (key != null && other.key != null) return !key.equals(other.key);
            return uri != null && other.uri != null && !uri.equals(other.uri);
        }

        boolean hasIdentity() { return key != null || uri != null; }
    }

    private static String signature(String value) {
        try {
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private record ReplyTarget(PendingIntent intent, RemoteInput input) {
        static ReplyTarget from(Notification.Action action) {
            return action == null ? null : new ReplyTarget(action.actionIntent, freeForm(action));
        }

        boolean matches(ReplyTarget other) {
            return other != null && intent.equals(other.intent)
                    && input.getResultKey().equals(other.input.getResultKey())
                    && input.getEditChoicesBeforeSending() == other.input.getEditChoicesBeforeSending()
                    && input.getAllowedDataTypes().equals(other.input.getAllowedDataTypes())
                    && TextUtils.equals(input.getLabel(), other.input.getLabel())
                    && Arrays.equals(input.getChoices(), other.input.getChoices())
                    && input.getExtras().isEmpty() == other.input.getExtras().isEmpty();
        }
    }

    private static final class Delivery {
        volatile boolean started;
    }

    private static final class MessageSlot {
        final String id = UUID.randomUUID().toString();
        long sourceTime;
        SenderId sender;
        volatile long revision;
        Integer fingerprint;
        Delivery delivery;
        String replyToken = "";
        ReplyTarget reply;
        long postTime, replyUntil, replySourceTime;
        SenderId replySender;
        String replyText;
        boolean replyHasPreview;

        MessageSlot(long sourceTime, SenderId sender) {
            this.sourceTime = sourceTime;
            this.sender = sender;
        }

        synchronized long advance() { return ++revision; }
        synchronized boolean startDelivery(long expectedRevision, Delivery attempt) {
            if (revision != expectedRevision) return false;
            attempt.started = true;
            return true;
        }
    }

    private record CallActions(PendingIntent answer, PendingIntent decline, long sourceTime,
            String caller, String callerKey, String callerUri) {
        static CallActions from(StatusBarNotification sbn) {
            PhoneState.Source source = PhoneState.Source.from(sbn.getPackageName());
            if (source == null || source == PhoneState.Source.FIXTURE) return null;
            Notification notification = sbn.getNotification();
            if (notification == null || notification.extras == null
                    || (notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0
                    || notification.extras.getInt(Notification.EXTRA_CALL_TYPE)
                            != Notification.CallStyle.CALL_TYPE_INCOMING) return null;
            Bundle extras = notification.extras;
            Object answer = extras.get(Notification.EXTRA_ANSWER_INTENT);
            Object decline = extras.get(Notification.EXTRA_DECLINE_INTENT);
            if (!(answer instanceof PendingIntent accept) || !(decline instanceof PendingIntent reject)
                    || accept.equals(reject) || !ownedBy(accept, sbn) || !ownedBy(reject, sbn)) return null;
            Person caller = extras.get(Notification.EXTRA_CALL_PERSON) instanceof Person person ? person : null;
            return new CallActions(accept, reject, notification.when,
                    caller == null ? "" : Objects.toString(caller.getName(), ""),
                    caller == null ? null : caller.getKey(), caller == null ? null : caller.getUri());
        }

        private static boolean ownedBy(PendingIntent action, StatusBarNotification sbn) {
            return sbn.getPackageName().equals(action.getCreatorPackage()) && sbn.getUid() == action.getCreatorUid();
        }
    }

    private record CallControl(String token, long postTime, CallActions actions) {
        boolean matches(long activePostTime, CallActions activeActions) {
            if (!actions.equals(activeActions)) return false;
            // Reposts can change postTime without changing the ringing call.
            return postTime == activePostTime || (actions.sourceTime() > 0
                    && actions.sourceTime() <= postTime && (!actions.caller().isEmpty()
                    || (actions.callerKey() != null && !actions.callerKey().isBlank())
                    || (actions.callerUri() != null && !actions.callerUri().isBlank())));
        }
    }

    private record TrialIdentity(String pkg, int uid, PendingIntent answer, PendingIntent decline, long start) {
        TrialIdentity(StatusBarNotification sbn, CallActions actions) {
            this(sbn.getPackageName(), sbn.getUid(), actions.answer(), actions.decline(), actions.sourceTime());
        }
    }

    private static final class Trial {
        final String key;
        final State owner;
        final CallControl original;
        final long until = SystemClock.elapsedRealtime() + Packet.CALL_TTL;
        MessengerConnectionService.Call telecom;
        boolean used, answerSent, ongoing;

        Trial(String key, State owner, CallControl original) {
            this.key = key;
            this.owner = owner;
            this.original = original;
        }
    }

    // Remember attempts briefly across removal/repost, including aliases with identical native intents.
    private final Map<TrialIdentity, Trial> trials = new HashMap<>();

    private static final class State {
        boolean ringing;
        volatile long callTime;
        Integer callFingerprint;
        CallControl callControl;
        boolean callActionUsed;
        Trial trial;
        final String id = UUID.randomUUID().toString();
        long lastTime;
        volatile long messageEpoch;
        volatile MessageSlot latest;
        final Map<MessageSlot, Runnable> pendingPreviews = new HashMap<>();
        final Map<SenderId, String> displayIdentities = new LinkedHashMap<>();
        final List<SenderId> previousSenders = new ArrayList<>();

        String displayIdentity(SenderId sender) {
            if (!sender.hasIdentity()) return "";
            String identity = displayIdentities.computeIfAbsent(sender, unused -> UUID.randomUUID().toString());
            if (displayIdentities.size() > 32) displayIdentities.remove(displayIdentities.keySet().iterator().next());
            return identity;
        }

        long now() { return lastTime = Math.max(System.currentTimeMillis(), lastTime + 1); }
        synchronized void advanceMessageEpoch() { messageEpoch++; }
        synchronized boolean startMessage(long epoch, MessageSlot slot, long revision, Delivery delivery) {
            return messageEpoch == epoch && slot.startDelivery(revision, delivery);
        }

        MessageSlot observe(long time, SenderId sender) {
            if (latest == null) return latest = new MessageSlot(time, sender);
            if (time == 0) return previousSenders.isEmpty() ? latest : null;
            if (latest.sourceTime == 0) {
                latest.sourceTime = time;
                latest.sender = sender;
                return latest;
            }
            if (time < latest.sourceTime) return null;
            if (time > latest.sourceTime) {
                previousSenders.clear();
                return latest = new MessageSlot(time, sender);
            }
            for (SenderId previous : previousSenders) {
                // With multiple proven senders at the same time, an ambiguous replay must stay out.
                if (!sender.distinctFrom(previous)) return null;
            }
            if (!sender.distinctFrom(latest.sender)) {
                if (!latest.sender.hasIdentity()) latest.sender = sender;
                return latest;
            }
            if (previousSenders.size() >= 16) return null;
            previousSenders.add(latest.sender);
            return latest = new MessageSlot(time, sender);
        }
    }

    @Override public void onListenerConnected() {
        connection = new Object();
        connected = this;
        PhoneState.config(this).registerOnSharedPreferenceChangeListener(telecomSettings);
    }
    @Override public void onListenerDisconnected() {
        connection = null;
        if (connected == this) connected = null;
        PhoneState.config(this).unregisterOnSharedPreferenceChangeListener(telecomSettings);
        enqueue(() -> {
            closeTelecomCalls();
            trials.clear();
            items.values().forEach(this::retire);
            items.clear();
        });
    }
    @Override public void onDestroy() {
        connection = null;
        if (connected == this) connected = null;
        PhoneState.config(this).unregisterOnSharedPreferenceChangeListener(telecomSettings);
        telecomTimer.removeCallbacksAndMessages(null);
        enqueue(() -> {
            closeTelecomCalls();
            trials.clear();
        });
        events.shutdown();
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

    private long invalidatePreview(State state, MessageSlot slot) {
        long revision = slot.advance();
        Runnable pending = state.pendingPreviews.remove(slot);
        if (pending != null) images.remove(pending);
        return revision;
    }

    private void invalidateMessages(State state) {
        state.advanceMessageEpoch();
        state.pendingPreviews.values().forEach(images::remove);
        state.pendingPreviews.clear();
        if (state.latest != null) {
            state.latest.replyToken = "";
            state.latest.reply = null;
            state.latest.delivery = null;
        }
    }

    private void retire(State state) {
        invalidateMessages(state);
        closeTrial(state);
        if (state.ringing) endCall(state);
    }

    private void endCall(State state) {
        state.callTime = 0;
        state.ringing = false;
        state.callFingerprint = null;
        state.callControl = null;
        state.callActionUsed = false;
        send(new Packet("clear", state.id, "", "", "", state.now(), null), () -> true);
    }

    private void handle(StatusBarNotification sbn, PhoneState.Source source, boolean fixture, Object session,
            long admittedAtOverload) {
        Notification notification = sbn.getNotification();
        if (notification == null || notification.extras == null
                || (notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
            if (source == PhoneState.Source.MESSENGER) {
                State previous = items.get(sbn.getKey());
                if (previous != null) closeTrial(previous);
            }
            return;
        }
        Bundle extras = notification.extras;
        State state = items.computeIfAbsent(sbn.getKey(), key -> new State());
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
            CallActions sourceActions = CallActions.from(sbn);
            if (source == PhoneState.Source.MESSENGER && sourceActions != null) {
                caller = messengerCaller(sourceActions, title);
            }
            PhoneState.lastProbe = source.label + " · Cuộc gọi đến · tên/số: "
                    + (caller.isEmpty() ? "không thấy" : "có") + " · nút nhận/từ chối: "
                    + (sourceActions == null ? "không có cặp nút hợp lệ" : "có");
            boolean canForward = forwarding(source, fixture, session);
            CallActions actions = canForward && !state.callActionUsed ? sourceActions : null;
            if (source == PhoneState.Source.MESSENGER) observeTrial(sbn, state, sourceActions, caller, canForward);
            if (state.trial != null && state.trial.used) actions = null;
            int fingerprint = Objects.hash("call", caller);
            CallControl current = state.callControl;
            boolean sameControl = actions == null ? current == null
                    : current != null && current.matches(sbn.getPostTime(), actions);
            if (state.ringing && Objects.equals(state.callFingerprint, fingerprint) && sameControl && canForward) return;
            invalidateMessages(state);
            state.ringing = true;
            state.callFingerprint = canForward ? fingerprint : null;
            long callTime = state.now();
            state.callTime = callTime;
            state.callControl = actions == null ? null
                    : new CallControl(UUID.randomUUID().toString(), sbn.getPostTime(), actions);
            String token = state.callControl == null ? "" : state.callControl.token();
            send(new Packet("call", state.id, source.label, caller, "", callTime, null, "", "", token).withRequestResponse(),
                    () -> state.callTime == callTime && forwarding(source, fixture, session));
            return;
        }
        boolean wasRinging = state.ringing;
        if (state.trial != null) {
            Trial trial = state.trial;
            if (trial.key.equals(sbn.getKey()) && trial.answerSent && ongoingHangup(sbn, trial) != null) {
                trial.ongoing = true;
                MessengerConnectionService.activate(trial.telecom);
            } else {
                closeTrial(state);
                state.trial = null;
            }
        }
        if (wasRinging) endCall(state);
        if (callEvent || wasRinging || source == PhoneState.Source.PHONE) {
            invalidateMessages(state);
            return;
        }

        MessageParts parts = latestMessageParts(extras);
        Notification.MessagingStyle.Message message = parts.latest();
        Notification.Action action = replyAction(notification);
        boolean messageStyle = "android.app.Notification$MessagingStyle".equals(extras.getString(Notification.EXTRA_TEMPLATE));
        boolean attachment = extras.containsKey(Notification.EXTRA_PICTURE) || extras.containsKey("android.pictureIcon");
        boolean social = source == PhoneState.Source.FACEBOOK && (notification.flags & Notification.FLAG_ONGOING_EVENT) == 0;
        if (message == null && !messageStyle && !Notification.CATEGORY_MESSAGE.equals(notification.category)
                && action == null && !attachment && !social) {
            invalidateMessages(state);
            return;
        }
        if (message != null && message.getSenderPerson() == null) {
            // MessagingStyle uses a null sender for a message written by the local user.
            invalidateMessages(state);
            return;
        }
        long sourceTime = sourceTime(message);
        SenderId senderId = senderId(message);
        MessageSlot slot = state.observe(sourceTime, senderId);
        if (slot == null) return;
        long revision = invalidatePreview(state, slot);
        if (message != null && message.getText() != null) body = Packet.crop(message.getText(), 500);
        Person sender = message == null ? null : message.getSenderPerson();
        String name = sender == null ? title : Packet.crop(sender.getName(), 120);
        if (name.isEmpty()) name = title;
        if (name.equalsIgnoreCase(source.label)) name = "";
        boolean group = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION);
        String conversation = group ? Packet.crop(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE), 120) : "";
        boolean direct = message != null && extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION) && !group;
        Message summary = new Message(source, fixture, session, sbn.getPostTime(), state.now(),
                admittedAtOverload, state.messageEpoch, name, body, sourceTime, senderId,
                ReplyTarget.from(action), conversation, direct);
        Preview.Source attachmentSource = Preview.source(extras, message, parts.preceding());
        if (attachmentSource == null) {
            publishMessage(state, slot, revision, summary, Preview.missing(message, parts.hasOtherImage()));
            return;
        }
        Runnable decode = () -> {
            Preview preview = currentPreview(state, slot, revision, summary) ? readPreview(attachmentSource) : null;
            enqueue(() -> {
                if (!currentMessage(state, slot, revision, summary)) return;
                state.pendingPreviews.remove(slot);
                if (preview != null && currentPreview(state, slot, revision, summary)) {
                    publishMessage(state, slot, revision, summary, preview);
                }
            });
        };
        state.pendingPreviews.put(slot, decode);
        try {
            images.execute(decode);
        } catch (RejectedExecutionException e) {
            state.pendingPreviews.remove(slot);
            publishMessage(state, slot, revision, summary, Preview.BUSY);
        }
    }

    private boolean currentMessage(State state, MessageSlot slot, long revision, Message message) {
        return state.messageEpoch == message.epoch() && slot.revision == revision && connection == message.connection();
    }

    private boolean currentPreview(State state, MessageSlot slot, long revision, Message message) {
        return currentMessage(state, slot, revision, message)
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

    private void publishMessage(State state, MessageSlot slot, long revision, Message message, Preview image) {
        if (!allowed(message.source(), message.fixture())) return;
        String body = message.body();
        boolean latest = state.latest == slot;
        if (latest) {
            PhoneState.lastProbe = message.source().label + " · chữ: " + (body.isEmpty() ? "không thấy" : "có")
                    + " · ảnh: " + image.status + " · trả lời: " + (message.reply() == null ? "không thấy" : "có");
        }
        if (image.imageHint && image.bytes == null) {
            String fallback = "Mở ảnh trên điện thoại.";
            body = body.isEmpty() ? fallback : Packet.crop(body, 480 - fallback.length()) + "\n" + fallback;
        }
        if (body.isEmpty() && image.bytes == null) {
            slot.replyToken = "";
            return;
        }

        ReplyTarget reply = latest ? message.reply() : null;
        if (!forwarding(message.source(), message.fixture(), message.connection())) {
            slot.fingerprint = null;
            slot.replyToken = "";
            slot.reply = null;
            return;
        }

        int fingerprint = Objects.hash(message.name(), body, Arrays.hashCode(image.bytes),
                reply == null ? null : reply.intent());
        String replyText = reply == null ? null : signature(message.name().length() + ":" + message.name() + body);
        boolean sameAction = reply == null ? slot.reply == null : reply.matches(slot.reply);
        boolean unchanged = sameAction && Objects.equals(slot.fingerprint, fingerprint)
                && Objects.equals(slot.replyText, replyText) && slot.replyHasPreview == (image.bytes != null);
        boolean verifiedReply = reply != null && sameAction && !slot.replyToken.isEmpty()
                && message.time() < slot.replyUntil && message.sourceTime() > 0
                && message.sourceTime() == slot.replySourceTime && message.senderId().hasIdentity()
                && message.senderId().equals(slot.replySender) && replyText.equals(slot.replyText)
                && reply.input().getExtras().isEmpty();
        if (unchanged && slot.delivery != null && slot.delivery.started) {
            if (reply == null || slot.postTime == message.postTime()) return;
            if (verifiedReply) {
                slot.postTime = message.postTime();
                return;
            }
            // The visible card needs a fresh token for this unverified Android repost.
        }

        // A picture added to an already published message can keep its open reply and original expiry.
        boolean keepReply = verifiedReply && (unchanged || (!slot.replyHasPreview && image.bytes != null));
        slot.fingerprint = fingerprint;
        if (reply == null) slot.replyToken = "";
        else if (!keepReply) {
            slot.replyToken = UUID.randomUUID().toString();
            slot.replyUntil = message.time() + Packet.MESSAGE_TTL;
        }
        slot.postTime = message.postTime();
        slot.replySourceTime = message.sourceTime();
        slot.replySender = message.senderId();
        slot.reply = reply;
        slot.replyText = replyText;
        slot.replyHasPreview = image.bytes != null;
        Delivery delivery = new Delivery();
        slot.delivery = delivery;
        send(new Packet("msg", slot.id, message.source().label, message.name(), body,
                message.time(), image.bytes, slot.replyToken, state.id)
                .withConversation(state.displayIdentity(message.senderId()), message.conversation(), message.direct())
                .withRequestResponse(),
                () -> forwarding(message.source(), message.fixture(), message.connection())
                        && (image.bytes == null || postOverload.get() == message.admittedAtOverload())
                        && state.startMessage(message.epoch(), slot, revision, delivery));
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

    private record MessageParts(Notification.MessagingStyle.Message latest,
            Notification.MessagingStyle.Message preceding, boolean hasOtherImage) {}

    private static long sourceTime(Notification.MessagingStyle.Message message) {
        return message == null ? 0 : Math.max(0, message.getTimestamp());
    }

    private static SenderId senderId(Notification.MessagingStyle.Message message) {
        return SenderId.from(message == null ? null : message.getSenderPerson());
    }

    private static MessageParts latestMessageParts(Bundle extras) {
        Parcelable[] history = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (history == null) return new MessageParts(null, null, false);
        Notification.MessagingStyle.Message newest = null;
        Notification.MessagingStyle.Message preceding = null;
        Notification.MessagingStyle.Message previous = null;
        boolean hasOtherImage = false;
        var messages = Notification.MessagingStyle.Message.getMessagesFromBundleArray(history);
        for (Notification.MessagingStyle.Message message : messages) {
            if (newest == null || message.getTimestamp() >= newest.getTimestamp()) {
                hasOtherImage |= Preview.imageUri(newest) != null;
                newest = message;
                preceding = previous;
            } else {
                hasOtherImage |= Preview.imageUri(message) != null;
            }
            previous = message;
        }
        // Parsing can skip invalid entries, so adjacency is reliable only if every part parsed.
        return new MessageParts(newest, messages.size() == history.length ? preceding : null, hasOtherImage);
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

    static void controlCall(Packet request, Consumer<String> callback) {
        BridgeListener listener = connected;
        if (listener == null || !listener.enqueue(() -> callback.accept(listener.deliverCallAction(request)))) {
            callback.accept(unavailableCall("Bộ xử lý thông báo chưa sẵn sàng."));
        }
    }

    private void observeTrial(StatusBarNotification sbn, State state, CallActions actions, String caller,
            boolean canForward) {
        boolean eligible = canForward && actions != null && isCallStyle(sbn.getNotification())
                && PhoneState.messengerTelecomEnabled(this);
        Trial previous = state.trial;
        if (previous != null && previous.key.equals(sbn.getKey())) {
            if (!eligible || previous.ongoing || !previous.original.matches(sbn.getPostTime(), actions)) closeTrial(state);
            else MessengerConnectionService.updateCaller(previous.telecom, caller);
        }
        if (!eligible) return;
        TrialIdentity identity = new TrialIdentity(sbn, actions);
        long now = SystemClock.elapsedRealtime();
        trials.values().removeIf(trial -> trial.until <= now
                && items.values().stream().noneMatch(item -> item.trial == trial));
        // Treat ambiguous changes under one notification key as the same ringing lifecycle.
        if (previous != null && state.ringing) return;
        Trial duplicate = trials.get(identity);
        if (duplicate != null) {
            state.trial = duplicate;
            return;
        }
        if (state.callActionUsed || trials.size() >= 128) return;
        Trial trial = new Trial(sbn.getKey(), state, new CallControl("", sbn.getPostTime(), actions));
        trials.put(identity, trial);
        state.trial = trial;
        trial.telecom = MessengerConnectionService.offer(getApplicationContext(), caller,
                action -> enqueue(() -> deliverTelecomAction(trial, action)), telecomPlatform.apply(this));
        if (trial.telecom != null) {
            telecomTimer.postDelayed(() -> enqueue(() ->
                    MessengerConnectionService.close(trial.telecom, DisconnectCause.CANCELED)),
                    Math.max(0, trial.telecom.expires - SystemClock.elapsedRealtime()));
        }
    }

    private static String messengerCaller(CallActions actions, String title) {
        String caller = Packet.crop(actions.caller(), 120);
        if (!caller.isEmpty() && !isNumericCaller(caller)) return caller;
        String name = announcedCaller(title);
        if (name.isEmpty()) {
            String lower = title.toLowerCase(Locale.ROOT);
            if (!title.equalsIgnoreCase(PhoneState.Source.MESSENGER.label) && !genericCallTitle(title)
                    && !nonIncoming(lower) && !lower.equals("voice call") && !lower.equals("video call")) {
                name = title;
            }
        }
        // Display only. Matching the call still uses the source Person and PendingIntents.
        if (caller.isEmpty() || name.codePoints().anyMatch(Character::isLetter)) return name;
        return caller;
    }

    static boolean isNumericCaller(String caller) {
        return caller.codePoints().anyMatch(Character::isDigit)
                && caller.codePoints().allMatch(c -> Character.isDigit(c) || Character.isWhitespace(c)
                        || "+-().".indexOf(c) >= 0);
    }

    private void closeTelecomCalls() {
        for (State state : items.values()) closeTrial(state);
    }

    private void closeTrial(State state) {
        if (state.trial != null && state.trial.owner == state) {
            MessengerConnectionService.close(state.trial.telecom, DisconnectCause.CANCELED);
        }
    }

    private static PendingIntent ongoingHangup(StatusBarNotification sbn, Trial trial) {
        Notification notification = sbn.getNotification();
        if (notification == null || notification.extras == null || !isCallStyle(notification)
                || (notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0
                || notification.extras.getInt(Notification.EXTRA_CALL_TYPE)
                        != Notification.CallStyle.CALL_TYPE_ONGOING) return null;
        CallActions original = trial.original.actions();
        if (original.sourceTime() <= 0 || notification.when != original.sourceTime()
                || !(notification.extras.get(Notification.EXTRA_CALL_PERSON) instanceof Person person)) return null;
        // A display name alone cannot prove that this is the same call.
        if (original.callerKey() != null && !original.callerKey().trim().isEmpty()
                ? !original.callerKey().equals(person.getKey())
                : original.callerUri() == null || original.callerUri().trim().isEmpty()
                        || !original.callerUri().equals(person.getUri())) return null;
        Object hangup = notification.extras.get(Notification.EXTRA_HANG_UP_INTENT);
        return hangup instanceof PendingIntent intent && CallActions.ownedBy(intent, sbn) ? intent : null;
    }

    private static boolean isCallStyle(Notification notification) {
        return Build.VERSION.SDK_INT >= 31 && notification != null && notification.extras != null
                && Notification.CallStyle.class.getName().equals(notification.extras.getString(Notification.EXTRA_TEMPLATE));
    }

    private void deliverTelecomAction(Trial trial, MessengerConnectionService.Action command) {
        if (connected != this || !MessengerConnectionService.live(trial.telecom)) return;
        State state = items.get(trial.key);
        if (state == null || state.trial != trial) return;
        try {
            for (StatusBarNotification sbn : getActiveNotifications(new String[]{trial.key})) {
                if (!trial.key.equals(sbn.getKey()) || !forwarding(sbn)) continue;
                if (trial.ongoing) {
                    if (command != MessengerConnectionService.Action.DISCONNECT) return;
                    PendingIntent hangup = ongoingHangup(sbn, trial);
                    if (hangup == null || !telecomActionAllowed(sbn, hangup)
                            || !MessengerConnectionService.live(trial.telecom)) return;
                    try {
                        hangup.send();
                    } finally {
                        MessengerConnectionService.close(trial.telecom, DisconnectCause.LOCAL);
                    }
                    return;
                }
                CallControl control = state.callControl;
                if (control == null || !state.ringing || state.callTime + Packet.CALL_TTL <= System.currentTimeMillis()
                        || state.callActionUsed || trial.used) return;
                CallActions actions = CallActions.from(sbn);
                if (!isCallStyle(sbn.getNotification()) || !trial.original.matches(sbn.getPostTime(), actions)
                        || !control.matches(sbn.getPostTime(), actions)) break;
                boolean answering = command == MessengerConnectionService.Action.ANSWER;
                if (!telecomActionAllowed(sbn, answering ? actions.answer() : actions.decline())
                        || !MessengerConnectionService.live(trial.telecom)) {
                    PhoneState.lastTelecom = "Telecom: thao tác cần mở khóa hoặc xác minh nút nguồn.";
                    return;
                }
                sendCallAction(state, actions, answering);
                PhoneState.lastTelecom = "Telecom: đã gửi thao tác đến nguồn.";
                return;
            }
            MessengerConnectionService.close(trial.telecom, DisconnectCause.CANCELED);
        } catch (PendingIntent.CanceledException | RuntimeException ignored) {
            MessengerConnectionService.close(trial.telecom, DisconnectCause.ERROR);
        }
    }

    private boolean telecomActionAllowed(StatusBarNotification sbn, PendingIntent intent) {
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        if (keyguard == null) return false;
        if (!keyguard.isKeyguardLocked() && !keyguard.isDeviceLocked()) return true;
        if (Build.VERSION.SDK_INT < 31 || intent.isActivity() || sbn.getNotification().actions == null) return false;
        int matches = 0;
        for (Notification.Action action : sbn.getNotification().actions) {
            if (!intent.equals(action.actionIntent)) continue;
            if (action.isAuthenticationRequired()) return false;
            matches++;
        }
        return matches == 1;
    }

    private void sendCallAction(State state, CallActions actions, boolean answering)
            throws PendingIntent.CanceledException {
        // Both surfaces enter on the event executor and claim before sending, including canceled intents.
        state.callActionUsed = true;
        state.callControl = null;
        Trial trial = state.trial;
        if (trial != null) trial.used = true;
        PendingIntent action = answering ? actions.answer() : actions.decline();
        try {
            ActivityOptions options = callActivityOptions(answering, action);
            if (options == null) action.send();
            else action.send(this, 0, null, null, null, null, options.toBundle());
            if (trial != null) trial.answerSent = answering;
        } finally {
            if (trial != null && (!answering || !trial.answerSent)) {
                MessengerConnectionService.close(trial.telecom, answering ? DisconnectCause.ERROR : DisconnectCause.REJECTED);
            }
        }
    }

    private String deliverCallAction(Packet request) {
        long now = System.currentTimeMillis();
        if (connected != this) return unavailableCall("Truy cập thông báo đã ngắt.");
        if (request.expires() <= now) return unavailableCall("Yêu cầu từ Watch8 đã hết hạn.");
        if (!Packet.isCallAction(request.text)) return unavailableCall("Nút gọi không hợp lệ.");
        try {
            for (StatusBarNotification sbn : getActiveNotifications()) {
                State state = items.get(sbn.getKey());
                CallControl control = state == null ? null : state.callControl;
                if (control == null || !control.token().equals(request.id)) continue;
                if (!state.ringing || state.callActionUsed || (state.trial != null && state.trial.used)) {
                    return unavailableCall("Cuộc gọi đã đổi trạng thái hoặc đã có thao tác.");
                }
                if (state.callTime + Packet.CALL_TTL <= now) {
                    return unavailableCall("Thẻ gọi trên Watch8 đã hết hạn.");
                }
                CallActions actions = CallActions.from(sbn);
                if (connected != this || !forwarding(sbn)) {
                    return unavailableCall("Nguồn gọi hoặc truy cập thông báo đã tắt.");
                }
                if (!control.matches(sbn.getPostTime(), actions)) {
                    return unavailableCall("Thông báo đang reo hoặc nút nguồn không còn khớp.");
                }
                sendCallAction(state, actions, Packet.ANSWER.equals(request.text));
                PhoneState.lastCallCheck = "Nút gọi Watch8: đã chuyển đến ứng dụng gốc.";
                return Packet.ACCEPTED;
            }
            return unavailableCall("Không còn thông báo đang reo khớp với thẻ Watch8.");
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            PhoneState.lastCallCheck = "Nút gọi Watch8: không chuyển được thao tác đến ứng dụng gốc.";
            return Packet.FAILED;
        }
    }

    private static String unavailableCall(String reason) {
        PhoneState.lastCallCheck = "Nút gọi Watch8: " + reason;
        return Packet.UNAVAILABLE;
    }

    static ActivityOptions callActivityOptions(boolean answering, PendingIntent action) {
        if (Build.VERSION.SDK_INT < 36 || !answering || !action.isActivity()) return null;
        // Android grants launch privileges only while Wear Bridge is visible on the phone.
        return ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE);
    }

    private String deliverReply(Packet request) {
        long now = System.currentTimeMillis();
        Long acceptedUntil = acceptedReplies.get(request.id);
        if (acceptedUntil != null && acceptedUntil > now) return Packet.ACCEPTED;
        if (connected != this || request.expires() <= now) return Packet.UNAVAILABLE;
        try {
            for (StatusBarNotification sbn : getActiveNotifications()) {
                State state = items.get(sbn.getKey());
                MessageSlot slot = state == null ? null : state.latest;
                if (slot == null || !request.id.equals(slot.replyToken) || slot.postTime != sbn.getPostTime()
                        || slot.replyUntil <= now || !forwarding(sbn)) continue;
                Notification active = sbn.getNotification();
                if (active == null || active.extras == null) continue;
                Notification.MessagingStyle.Message latest = latestMessageParts(active.extras).latest();
                if (slot.replySourceTime != sourceTime(latest) || !slot.replySender.equals(senderId(latest))
                        || (latest != null && latest.getSenderPerson() == null)) continue;
                ReplyTarget reply = ReplyTarget.from(replyAction(active));
                if (reply == null || !reply.matches(slot.reply)) return Packet.UNAVAILABLE;
                RemoteInput input = reply.input();
                Bundle result = new Bundle();
                result.putCharSequence(input.getResultKey(), request.text);
                Intent fillIn = new Intent();
                RemoteInput.addResultsToIntent(new RemoteInput[]{input}, fillIn, result);
                RemoteInput.setResultsSource(fillIn, RemoteInput.SOURCE_FREE_FORM_INPUT);
                if (connected != this || !forwarding(sbn)) return Packet.UNAVAILABLE;
                reply.intent().send(this, 0, fillIn);
                acceptedReplies.put(request.id, slot.replyUntil);
                return Packet.ACCEPTED;
            }
            return Packet.UNAVAILABLE;
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            return Packet.FAILED;
        }
    }
}
