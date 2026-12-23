package vn.nam.wearbridge;

import android.app.ActivityOptions;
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
import android.text.TextUtils;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BridgeListener extends NotificationListenerService {
    static final int PENDING_IMAGES = 2;
    private static final int MAX_UNSEEN = 7;
    private static final Pattern GENERIC_CALL = Pattern.compile("cuộc gọi|gọi thoại|gọi video|gọi nhỡ"
            + "|\\b(incoming|missed|ongoing|outgoing|voice|video|audio|group|whatsapp|telegram|zalo|viber|messenger)\\b.*\\bcall\\b"
            + "|^(in call|call ended|phone|_+)$"
            + "|수신 전화|음성 ?통화|영상 ?통화|보이스톡|페이스톡");
    /** Zalo's own texts while a call rings. Its other call states say "Đang gọi..." or "Calling...". */
    private static final Pattern ZALO_RINGING = Pattern.compile("đang gọi (video )?đến|incoming (voice|video) call");
    private static final Pattern ZALO_GROUP = Pattern.compile("cuộc gọi nhóm|group call");
    private static final Pattern ZALO_INVITE = Pattern.compile("(.+) (mời bạn vào|invites you to join)");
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
    /** Outlives the source notifications, but never the process. Keys are digests. */
    private final LinkedHashMap<String, Conversation> conversations = new LinkedHashMap<>(40, .75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Conversation> entry) {
            return size() > 128;
        }
    };
    private record AcceptedReply(String text, long until) {}
    private final LinkedHashMap<String, AcceptedReply> acceptedReplies = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, AcceptedReply> entry) {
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
            long time, long admittedAtOverload, long epoch, String name, String body,
            long sourceTime, SenderId senderId, ReplyTarget reply,
            String conversation, boolean direct, byte[] avatar) {}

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
        /** The notification whose action the token stands for. */
        State owner;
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

    private static final class State {
        boolean ringing;
        volatile long callTime;
        Integer callFingerprint;
        CallControl callControl;
        boolean callActionUsed;
        final String id = UUID.randomUUID().toString();
        volatile long messageEpoch;
        volatile Conversation conversation = new Conversation();
        String conversationKey;
        String title;
        boolean missedCall;
        final Map<MessageSlot, Runnable> pendingPreviews = new HashMap<>();

        long now() { return conversation.now(); }
        synchronized void advanceMessageEpoch() { messageEpoch++; }
        synchronized boolean startMessage(long epoch, MessageSlot slot, long revision, Delivery delivery) {
            return messageEpoch == epoch && slot.startDelivery(revision, delivery);
        }
    }

    private static final class SentReply {
        final String text;
        final long time = System.currentTimeMillis();
        long sourceTime;

        SentReply(String text) { this.text = text; }
    }

    private static final class Conversation {
        final String scope = UUID.randomUUID().toString();
        long lastTime;
        volatile MessageSlot latest;
        final Map<SenderId, String> displayIdentities = new LinkedHashMap<>();
        final List<SenderId> previousSenders = new ArrayList<>();
        /** Name on the last incoming message. */
        String peer;
        private final List<SentReply> sentReplies = new ArrayList<>();

        void sent(String text) {
            sentReplies.add(new SentReply(signature(text)));
            if (sentReplies.size() > 8) sentReplies.remove(0);
        }

        /** Each reply from the watch accounts for one message, however often the source repeats it. */
        boolean isSentReply(Notification.MessagingStyle.Message message) {
            String text = signature(Packet.crop(message.getText(), 500));
            long time = message.getTimestamp();
            for (SentReply reply : sentReplies) {
                if (reply.text.equals(text) && reply.sourceTime == time) return true;
            }
            for (SentReply reply : sentReplies) {
                // Sources may round the time down to a second.
                if (reply.sourceTime == 0 && reply.text.equals(text) && time >= reply.time - 1_000
                        && time <= reply.time + 60_000) {
                    reply.sourceTime = time;
                    return true;
                }
            }
            return false;
        }

        long now() { return lastTime = Math.max(System.currentTimeMillis(), lastTime + 1); }

        String displayIdentity(SenderId sender) {
            if (!sender.hasIdentity()) return "";
            String identity = displayIdentities.computeIfAbsent(sender, unused -> UUID.randomUUID().toString());
            if (displayIdentities.size() > 32) displayIdentities.remove(displayIdentities.keySet().iterator().next());
            return identity;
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
        MessageSlot latest = state.conversation.latest;
        if (latest != null && latest.owner == state) {
            latest.replyToken = "";
            latest.reply = null;
            latest.delivery = null;
        }
    }

    private void retire(State state) {
        invalidateMessages(state);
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
        if (notification == null || notification.extras == null) return;
        Bundle extras = notification.extras;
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
                || (source == PhoneState.Source.ZALO && callType == 0
                        // Zalo uses the call category for outgoing and answered calls too, so the text must say it rings.
                        && (callCategory || notification.fullScreenIntent != null)
                        && (zaloRinging(title, body) || incomingText && !nonIncoming(callText)))
                || (allowLegacyCallDetection && source != PhoneState.Source.ZALO && callType == 0
                        && (callCategory || (source != PhoneState.Source.SMS
                        && source != PhoneState.Source.FACEBOOK && incomingText
                        && notification.fullScreenIntent != null))
                        && !nonIncoming(callText));
        boolean summary = (notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
        // A summary is a call only if the source says so. WhatsApp rings with one.
        if (summary && callType == 0) incoming = false;
        if (!incoming) CallLog.log(this, source, notification, false, false);
        State posted = items.get(sbn.getKey());
        if (summary && callType == 0 && (posted == null || !posted.ringing)) return;
        State state = items.computeIfAbsent(sbn.getKey(), key -> new State());
        if (incoming) {
            Object person = Build.VERSION.SDK_INT >= 34 ? extras.get(Notification.EXTRA_CALL_PERSON) : null;
            String caller = person instanceof Person ? Packet.crop(((Person) person).getName(), 120) : "";
            if (caller.isEmpty()) caller = announcedCaller;
            if (allowLegacyCallDetection && caller.isEmpty() && !title.equalsIgnoreCase(source.label)
                    && !genericCallTitle(title)) caller = title;
            CallActions sourceActions = CallActions.from(sbn);
            if (source.requiresExplicitIncomingCall() || source == PhoneState.Source.ZALO
                    || source == PhoneState.Source.MESSENGER && sourceActions != null) {
                caller = callerName(caller, title);
                if (caller.isEmpty() && source == PhoneState.Source.ZALO) caller = zaloInviter(body);
            }
            CallLog.log(this, source, notification, true, !caller.isEmpty());
            PhoneState.lastProbe = source.label + " · Cuộc gọi đến · tên/số: "
                    + (caller.isEmpty() ? "không thấy" : "có") + " · nút nhận/từ chối: "
                    + (sourceActions == null ? "không có cặp nút hợp lệ" : "có");
            boolean canForward = forwarding(source, fixture, session);
            CallActions actions = canForward && !state.callActionUsed ? sourceActions : null;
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
            send(new Packet("call", state.id, source.label, caller, "", callTime, null, "", "", token)
                    .withAvatar(avatar(notification, person instanceof Person ? (Person) person : null, true))
                    .withRequestResponse(),
                    () -> state.callTime == callTime && forwarding(source, fixture, session));
            return;
        }
        boolean wasRinging = state.ringing;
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
        if (message != null) {
            Conversation known = conversations.get(conversationKey(sbn, message));
            if (isOwn(message, extras, known == null ? state.conversation : known)) {
                afterOwnMessage(state, sbn, action);
                return;
            }
        }
        joinConversation(state, sbn, message, title);
        for (Unseen earlier : unseenMessages(state, extras, message)) {
            // A picture outside the messages array belongs to the newest message only.
            forwardMessage(state, sbn, source, fixture, session, admittedAtOverload, earlier.message(), null, title,
                    "", Preview.source(Bundle.EMPTY, earlier.message(), earlier.preceding()), Preview.NONE);
        }
        forwardMessage(state, sbn, source, fixture, session, admittedAtOverload, message, action, title, body,
                Preview.source(extras, message, parts.preceding()), Preview.missing(message, parts.hasOtherImage()));
    }

    /**
     * MessagingStyle marks the local user with no sender, but sources also repeat a sent reply under the user's own
     * Person. WhatsApp gives neither side a key or URI, so then only names are left. A name counts only if the chat
     * partner has another one, because a contact can share the user's name.
     */
    private static boolean isOwn(Notification.MessagingStyle.Message message, Bundle extras, Conversation known) {
        Person sender = message.getSenderPerson();
        if (sender == null) return true;
        Person self = extras.get(Notification.EXTRA_MESSAGING_PERSON) instanceof Person user ? user : null;
        SenderId id = SenderId.from(sender), own = SenderId.from(self);
        if (id.key() != null && own.key() != null || id.uri() != null && own.uri() != null) return !id.distinctFrom(own);
        String name = Packet.crop(sender.getName(), 120);
        String ownName = Packet.crop(self != null && self.getName() != null ? self.getName()
                : extras.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME), 120);
        if (name.isEmpty()) return false;
        boolean named = name.equals(ownName);
        boolean otherName = known.peer != null ? !name.equals(known.peer) : hasOtherName(extras, name);
        if (named && otherName) return true;
        boolean direct = extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)
                && !extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION);
        return (named || direct && otherName && !id.hasIdentity()) && known.isSentReply(message);
    }

    private static boolean hasOtherName(Bundle extras, String name) {
        Parcelable[] history = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (history == null) return false;
        for (var message : Notification.MessagingStyle.Message.getMessagesFromBundleArray(history)) {
            Person sender = message.getSenderPerson();
            if (sender != null && !name.equals(Packet.crop(sender.getName(), 120))) return true;
        }
        return false;
    }

    private static Notification.MessagingStyle.Message latestIncoming(Bundle extras, Conversation known) {
        Parcelable[] history = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        Notification.MessagingStyle.Message latest = null;
        if (history == null) return null;
        for (var message : Notification.MessagingStyle.Message.getMessagesFromBundleArray(history)) {
            if ((latest == null || message.getTimestamp() >= latest.getTimestamp()) && !isOwn(message, extras, known)) {
                latest = message;
            }
        }
        return latest;
    }

    /** An own message does not answer for the watch: the last incoming one stays open while its action is the same. */
    private void afterOwnMessage(State state, StatusBarNotification sbn, Notification.Action action) {
        MessageSlot slot = state.conversation.latest;
        ReplyTarget reply = ReplyTarget.from(action);
        var incoming = latestIncoming(sbn.getNotification().extras, state.conversation);
        if (slot != null && slot.owner == state && !slot.replyToken.isEmpty() && slot.replySourceTime > 0
                && incoming != null && incoming.getTimestamp() == slot.replySourceTime
                && senderId(incoming).equals(slot.replySender) && reply != null && reply.matches(slot.reply)) {
            slot.postTime = sbn.getPostTime();
        } else {
            invalidateMessages(state);
        }
    }

    /** Finds the conversation of this post. Without proof that it is a known one, the post gets its own. */
    private void joinConversation(State state, StatusBarNotification sbn, Notification.MessagingStyle.Message message,
            String title) {
        String key = conversationKey(sbn, message);
        // Some sources count unread messages in the title.
        String shared = Packet.crop(sbn.getNotification().extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE), 120);
        String name = signature((shared.isEmpty() ? title : shared).replaceFirst("\\s*\\(\\d[^)]*\\)$", ""));
        MessageSlot latest = state.conversation.latest;
        boolean same = latest == null ? key == null : key != null ? key.equals(state.conversationKey)
                : state.conversationKey == null && (name.equals(state.title) || contains(sbn, latest));
        state.title = name;
        // A missed call has its own action, so it must not share a card or a reply with the chat.
        boolean missedCall = message == null
                && Notification.CATEGORY_MISSED_CALL.equals(sbn.getNotification().category);
        same &= state.missedCall == missedCall;
        state.missedCall = missedCall;
        if (same) return;
        invalidateMessages(state);
        state.conversationKey = key;
        state.conversation = key == null ? new Conversation()
                : conversations.computeIfAbsent(key, unused -> new Conversation());
        MessageSlot known = state.conversation.latest;
        // A message without a time cannot be told apart from an earlier one.
        if (known != null && known.sourceTime == 0) state.conversation.latest = null;
    }

    private static String conversationKey(StatusBarNotification sbn, Notification.MessagingStyle.Message message) {
        if (message == null) return null;
        Notification notification = sbn.getNotification();
        Bundle extras = notification.extras;
        SenderId peer = senderId(message);
        boolean direct = extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)
                && !extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION);
        boolean knownPeer = direct && peer.hasIdentity();
        String shortcut = notification.getShortcutId();
        boolean hasShortcut = shortcut != null && !shortcut.isBlank();
        if (!hasShortcut && !knownPeer) return null;
        // The same person can also have a second chat, such as a secret one, so a peer needs the notification key too.
        return signature(sbn.getUser().hashCode() + "\n" + sbn.getPackageName() + "\n"
                + (hasShortcut ? "shortcut\n" + shortcut : "key\n" + sbn.getKey())
                + (knownPeer ? "\n" + peer.key() + "\n" + peer.uri() : ""));
    }

    private static boolean contains(StatusBarNotification sbn, MessageSlot known) {
        Parcelable[] history = sbn.getNotification().extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (history == null || known.sourceTime == 0 || !known.sender.hasIdentity()) return false;
        for (var message : Notification.MessagingStyle.Message.getMessagesFromBundleArray(history)) {
            if (message.getTimestamp() == known.sourceTime && known.sender.equals(senderId(message))) return true;
        }
        return false;
    }

    private record Unseen(Notification.MessagingStyle.Message message, Notification.MessagingStyle.Message preceding) {}

    /** One post can carry several new messages, such as a photo followed by its text. */
    private static List<Unseen> unseenMessages(State state, Bundle extras, Notification.MessagingStyle.Message newest) {
        Parcelable[] history = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (newest == null || history == null || history.length < 2) return List.of();
        MessageSlot latest = state.conversation.latest;
        long after = latest == null ? System.currentTimeMillis() - Packet.MESSAGE_TTL : latest.sourceTime;
        if (after <= 0) return List.of();
        List<Unseen> unseen = new ArrayList<>();
        Notification.MessagingStyle.Message previous = null;
        for (var message : Notification.MessagingStyle.Message.getMessagesFromBundleArray(history)) {
            // An equal timestamp can be the photo half of the newest message, which is handled with its caption.
            if (message.getTimestamp() > after
                    && message.getTimestamp() < newest.getTimestamp()
                    && !isOwn(message, extras, state.conversation)) unseen.add(new Unseen(message, previous));
            previous = message;
        }
        unseen.sort(Comparator.comparingLong(entry -> entry.message().getTimestamp()));
        return unseen.subList(Math.max(0, unseen.size() - MAX_UNSEEN), unseen.size());
    }

    private void forwardMessage(State state, StatusBarNotification sbn, PhoneState.Source source, boolean fixture,
            Object session, long admittedAtOverload, Notification.MessagingStyle.Message message,
            Notification.Action action, String title, String body, Preview.Source attachmentSource, Preview missing) {
        Notification notification = sbn.getNotification();
        Bundle extras = notification.extras;
        long sourceTime = sourceTime(message);
        SenderId senderId = senderId(message);
        MessageSlot slot = state.conversation.observe(sourceTime, senderId);
        if (slot == null) return;
        long revision = invalidatePreview(state, slot);
        if (message != null && message.getText() != null) body = Packet.crop(message.getText(), 500);
        Person sender = message == null ? null : message.getSenderPerson();
        String name = sender == null ? title : Packet.crop(sender.getName(), 120);
        if (name.isEmpty()) name = title;
        if (name.equalsIgnoreCase(source.label)) name = "";
        if (sender != null && !Packet.crop(sender.getName(), 120).isEmpty()) state.conversation.peer = Packet.crop(sender.getName(), 120);
        boolean group = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION);
        String conversation = group ? Packet.crop(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE), 120) : "";
        boolean direct = message != null && extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION) && !group;
        Message summary = new Message(source, fixture, session, sbn.getPostTime(), state.now(),
                admittedAtOverload, state.messageEpoch, name, body, sourceTime, senderId,
                ReplyTarget.from(action), conversation, direct,
                avatar(notification, sender, message == null || direct));
        if (attachmentSource == null) {
            publishMessage(state, slot, revision, summary, missing);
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
        boolean latest = state.conversation.latest == slot;
        if (latest) {
            PhoneState.lastProbe = message.source().label + " · chữ: " + (body.isEmpty() ? "không thấy" : "có")
                    + " · ảnh: " + image.status + " · trả lời: " + (message.reply() == null ? "không thấy" : "có");
        }
        if (image.imageHint && image.bytes == null) {
            String fallback = "Mở ảnh trên điện thoại.";
            body = body.isEmpty() ? fallback : Packet.crop(body, 480 - fallback.length()) + "\n" + fallback;
        }
        ReplyTarget reply = latest ? message.reply() : null;
        // Skipping the newest message would leave the card on an older one whose reply no longer works.
        if (body.isEmpty() && image.bytes == null && reply != null && message.sourceTime() > 0) {
            body = "Mở tin nhắn trên điện thoại.";
        }
        if (body.isEmpty() && image.bytes == null) {
            slot.replyToken = "";
            return;
        }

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
        slot.owner = state;
        slot.postTime = message.postTime();
        slot.replySourceTime = message.sourceTime();
        slot.replySender = message.senderId();
        slot.reply = reply;
        slot.replyText = replyText;
        slot.replyHasPreview = image.bytes != null;
        Delivery delivery = new Delivery();
        slot.delivery = delivery;
        send(new Packet("msg", slot.id, message.source().label, message.name(), body,
                message.time(), image.bytes, slot.replyToken, state.conversation.scope)
                .withConversation(state.conversation.displayIdentity(message.senderId()), message.conversation(), message.direct())
                .withAvatar(message.avatar()).withRequestResponse(),
                () -> forwarding(message.source(), message.fixture(), message.connection())
                        && (image.bytes == null || postOverload.get() == message.admittedAtOverload())
                        && state.startMessage(message.epoch(), slot, revision, delivery));
    }

    /** A large icon belongs to the shown name only outside groups, where it can be the group picture. */
    private byte[] avatar(Notification notification, Person person, boolean largeIconIsPerson) {
        byte[] picture = person == null ? null : Preview.avatar(this, person.getIcon());
        return picture == null && largeIconIsPerson ? Preview.avatar(this, notification.getLargeIcon()) : picture;
    }

    static boolean nonIncoming(String text) {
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

    private static boolean zaloRinging(String title, String body) {
        return ZALO_RINGING.matcher(visible(body).toLowerCase(Locale.ROOT)).matches()
                || ZALO_GROUP.matcher(visible(title).toLowerCase(Locale.ROOT)).matches() && !zaloInviter(body).isEmpty();
    }

    private static String zaloInviter(String body) {
        Matcher invite = ZALO_INVITE.matcher(visible(body));
        return invite.matches() ? invite.group(1) : "";
    }

    /** Display only. Matching the call still uses the source Person and PendingIntents. */
    private static String callerName(String person, String title) {
        String caller = genericCallText(person) ? "" : person;
        if (!caller.isEmpty() && !isNumericCaller(caller)) return caller;
        String name = announcedCaller(title);
        if (name.isEmpty() && !genericCallText(title)) name = title;
        return caller.isEmpty() || name.codePoints().anyMatch(Character::isLetter) ? name : caller;
    }

    /** Sources wrap names and numbers in invisible direction marks. */
    private static String visible(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC).replaceAll("\\p{Cf}", "").trim();
    }

    static boolean isAppName(String text) {
        String name = visible(text);
        for (PhoneState.Source source : PhoneState.Source.values()) if (name.equalsIgnoreCase(source.label)) return true;
        return false;
    }

    private static boolean genericCallText(String text) {
        return isAppName(text) || GENERIC_CALL.matcher(visible(text).toLowerCase(Locale.ROOT)).find();
    }

    private static boolean isNumericCaller(String caller) {
        String number = visible(caller);
        return number.codePoints().anyMatch(Character::isDigit)
                && number.codePoints().allMatch(c -> Character.isDigit(c) || Character.isWhitespace(c)
                        || "+-().".indexOf(c) >= 0);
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
                if (!state.ringing || state.callActionUsed) {
                    return unavailableCall("Cuộc gọi đã đổi trạng thái hoặc đã có thao tác.");
                }
                if (state.callTime + Packet.RING_TTL <= now) {
                    return unavailableCall("Thẻ gọi trên Watch8 đã hết hạn.");
                }
                CallActions actions = CallActions.from(sbn);
                if (connected != this || !forwarding(sbn)) {
                    return unavailableCall("Nguồn gọi hoặc truy cập thông báo đã tắt.");
                }
                if (!control.matches(sbn.getPostTime(), actions)) {
                    return unavailableCall("Thông báo đang reo hoặc nút nguồn không còn khớp.");
                }
                // A tap authorizes at most one source action, even if its outcome cannot be confirmed.
                state.callActionUsed = true;
                state.callControl = null;
                boolean answering = Packet.ANSWER.equals(request.text);
                PendingIntent action = answering ? actions.answer() : actions.decline();
                ActivityOptions options = callActivityOptions(answering, action);
                if (options == null) action.send();
                else action.send(this, 0, null, null, null, null, options.toBundle());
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
        AcceptedReply accepted = acceptedReplies.get(request.id);
        if (accepted != null && accepted.until() > now) {
            // A retry of the same text was already sent. Other text was not, so it must not be reported as sent.
            return accepted.text().equals(signature(request.text)) ? Packet.ACCEPTED : Packet.UNAVAILABLE;
        }
        if (connected != this || request.expires() <= now) return Packet.UNAVAILABLE;
        try {
            for (StatusBarNotification sbn : getActiveNotifications()) {
                State state = items.get(sbn.getKey());
                MessageSlot slot = state == null ? null : state.conversation.latest;
                if (slot == null || slot.owner != state || !request.id.equals(slot.replyToken) || slot.postTime != sbn.getPostTime()
                        || slot.replyUntil <= now || !forwarding(sbn)) continue;
                Notification active = sbn.getNotification();
                if (active == null || active.extras == null) continue;
                // The owner may have written since; the reply still belongs to the last incoming message.
                Notification.MessagingStyle.Message latest = latestIncoming(active.extras, state.conversation);
                if (slot.replySourceTime != sourceTime(latest) || !slot.replySender.equals(senderId(latest))) continue;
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
                acceptedReplies.put(request.id, new AcceptedReply(signature(request.text), slot.replyUntil));
                state.conversation.sent(request.text);
                return Packet.ACCEPTED;
            }
            return Packet.UNAVAILABLE;
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            return Packet.FAILED;
        }
    }
}
