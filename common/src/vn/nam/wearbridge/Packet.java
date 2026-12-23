package vn.nam.wearbridge;

import java.util.Base64;
import org.json.JSONException;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;

final class Packet {
    static final String PATH = "/wear-bridge/v2", REPLY_PATH = "/wear-bridge/v2/reply";
    static final String ACTION_REQUEST_PATH = "/wear-bridge/v2/action";
    static final String CAPABILITY = "wear_bridge_receiver_v2";
    static final String CALL_ACTION = "call-action", CALL_RECEIPT = "call-receipt";
    static final String ANSWER = "answer", DECLINE = "decline";
    static final String ACCEPTED = "accepted", UNAVAILABLE = "unavailable", FAILED = "failed";
    static final int LIMIT = 48_000, MAX_IMAGE = 28_000, MAX_AVATAR = 3_000;
    static final int MAX_PREVIEW_EDGE = 320;
    /** How long a call alert, a request or its receipt may take to arrive. */
    static final long CALL_TTL = 30_000L;
    /**
     * How long a call may ring from its first alert. It normally ends with "clear"; this only bounds a lost one.
     * App calls usually give up within a minute, so 90 s keeps a real call and drops a stale one soon after.
     */
    static final long RING_TTL = 90_000L;
    static final long MESSAGE_TTL = 300_000L;
    final String kind, id, app, sender, text, scope;
    final long time;
    final byte[] jpeg;
    final String replyToken, callToken;
    final boolean requestResponse;
    final String senderIdentity, conversation;
    final boolean direct;
    final byte[] avatar;
    Packet(String kind, String id, String app, String sender, String text, long time, byte[] jpeg) {
        this(kind, id, app, sender, text, time, jpeg, "");
    }
    Packet(String kind, String id, String app, String sender, String text, long time, byte[] jpeg, String replyToken) {
        this(kind, id, app, sender, text, time, jpeg, replyToken, "");
    }
    Packet(String kind, String id, String app, String sender, String text, long time, byte[] jpeg, String replyToken,
            String scope) {
        this(kind, id, app, sender, text, time, jpeg, replyToken, scope, "");
    }
    Packet(String kind, String id, String app, String sender, String text, long time, byte[] jpeg, String replyToken,
            String scope, String callToken) {
        this(kind, id, app, sender, text, time, jpeg, replyToken, scope, callToken, false, "", "", false, null);
    }
    private Packet(String kind, String id, String app, String sender, String text, long time, byte[] jpeg,
            String replyToken, String scope, String callToken, boolean requestResponse,
            String senderIdentity, String conversation, boolean direct, byte[] avatar) {
        this.kind = kind;
        this.id = crop(id, 100);
        this.app = crop(app, 40);
        this.sender = crop(sender, 120);
        this.text = crop(text, 500);
        this.time = time;
        this.jpeg = jpeg != null && jpeg.length <= MAX_IMAGE ? jpeg : null;
        this.replyToken = replyToken;
        this.scope = scope;
        this.callToken = callToken;
        this.requestResponse = requestResponse;
        this.senderIdentity = senderIdentity;
        this.conversation = crop(conversation, 120);
        this.direct = direct;
        this.avatar = avatar != null && avatar.length <= MAX_AVATAR ? avatar : null;
    }
    Packet withRequestResponse() {
        if (replyToken.isEmpty() && callToken.isEmpty()) return this;
        return new Packet(kind, id, app, sender, text, time, jpeg, replyToken, scope, callToken, true,
                senderIdentity, conversation, direct, avatar);
    }
    Packet withConversation(String senderIdentity, String conversation, boolean direct) {
        return new Packet(kind, id, app, sender, text, time, jpeg, replyToken, scope, callToken, requestResponse,
                senderIdentity, conversation, direct, avatar);
    }
    Packet withAvatar(byte[] avatar) {
        return new Packet(kind, id, app, sender, text, time, jpeg, replyToken, scope, callToken, requestResponse,
                senderIdentity, conversation, direct, avatar);
    }
    static String crop(CharSequence s, int limit) {
        if (s == null) return "";
        String text = s.toString().trim();
        if (text.length() <= limit) return text;
        int end = Character.isHighSurrogate(text.charAt(limit - 1)) ? limit - 1 : limit;
        return text.substring(0, end);
    }
    long expires() {
        return time + switch (kind) {
            case "msg" -> MESSAGE_TTL;
            // A late "clear" still matters for as long as its card can be up.
            case "clear" -> RING_TTL;
            default -> CALL_TTL;
        };
    }
    long ringsUntil() {
        return time + RING_TTL;
    }
    byte[] encode() throws JSONException {
        JSONObject o = new JSONObject().put("v", 2).put("kind", kind).put("id", id)
            .put("app", app).put("from", sender).put("text", text).put("at", time);
        if (jpeg != null) o.put("img", Base64.getEncoder().encodeToString(jpeg));
        if (!replyToken.isEmpty()) o.put("reply", replyToken);
        if (!callToken.isEmpty()) o.put("callToken", callToken);
        if (!scope.isEmpty()) o.put("scope", scope);
        if (!senderIdentity.isEmpty()) o.put("senderIdentity", senderIdentity);
        if (!conversation.isEmpty()) o.put("conversation", conversation);
        if (direct) o.put("direct", true);
        if (requestResponse) o.put("rpc", true);
        if (avatar != null) o.put("avatar", Base64.getEncoder().encodeToString(avatar));
        byte[] bytes = o.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > LIMIT) throw new JSONException("Too large");
        return bytes;
    }
    static Packet decode(byte[] bytes, long now) throws JSONException {
        return decode(bytes, now, false);
    }

    // The phone checks its own token expiry; the watch checks the matching pending request.
    static Packet decodeActionPacket(byte[] bytes, long now) throws JSONException {
        return decode(bytes, now, true);
    }

    private static Packet decode(byte[] bytes, long now, boolean actionOnly) throws JSONException {
        if (bytes == null || bytes.length == 0 || bytes.length > LIMIT) return null;
        JSONObject o = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        String kind = o.optString("kind"), id = o.optString("id");
        if (o.optInt("v") != 2 || id.isEmpty() || id.length() > 100) return null;
        String reply = o.optString("reply");
        String body = o.optString("text");
        String callToken = o.optString("callToken");
        if (!callToken.isEmpty() && (!"call".equals(kind) || !validToken(callToken))) return null;
        String scope = "msg".equals(kind) ? o.optString("scope") : "";
        switch (kind) {
            case "msg":
                if ((!reply.isEmpty() && !validToken(reply)) || (!scope.isEmpty() && !validToken(scope))) return null;
                break;
            case "reply":
                if (!validToken(id) || body.trim().isEmpty() || body.length() > 500 || !reply.isEmpty()) return null;
                break;
            case CALL_ACTION:
                if (!validToken(id) || !reply.isEmpty() || !isCallAction(body)) return null;
                break;
            case "receipt":
            case CALL_RECEIPT:
                if (!validToken(id) || !reply.isEmpty()
                        || !(ACCEPTED.equals(body) || UNAVAILABLE.equals(body) || FAILED.equals(body))) return null;
                break;
            case "call":
            case "clear":
                if (!reply.isEmpty()) return null;
                break;
            default:
                return null;
        }
        long at = o.optLong("at", -1);
        if (actionOnly) {
            if (at <= 0 || !("reply".equals(kind) || "receipt".equals(kind)
                    || CALL_ACTION.equals(kind) || CALL_RECEIPT.equals(kind))) return null;
            at = now;
        } else if (at < now - MESSAGE_TTL || at > now + 10_000L) {
            return null;
        }
        byte[] jpeg = "msg".equals(kind) ? image(o, "img", 38_000) : null;
        byte[] avatar = "msg".equals(kind) || "call".equals(kind) ? image(o, "avatar", 4_000) : null;
        boolean rpc = o.optBoolean("rpc") && ("call".equals(kind) && !callToken.isEmpty()
                || "msg".equals(kind) && !reply.isEmpty());
        Packet p = new Packet(kind, id, o.optString("app"), o.optString("from"), body, at, jpeg, reply, scope,
                callToken, rpc, senderIdentity(o, scope), scope.isEmpty() ? "" : o.optString("conversation"),
                !scope.isEmpty() && o.optBoolean("direct"), avatar);
        return p.expires() <= now ? null : p;
    }
    private static byte[] image(JSONObject object, String field, int limit) {
        String encoded = object.optString(field);
        if (encoded.isEmpty() || encoded.length() > limit) return null;
        try {
            return Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
    private static String senderIdentity(JSONObject object, String scope) {
        String identity = object.optString("senderIdentity");
        return !scope.isEmpty() && validToken(identity) ? identity : "";
    }
    static boolean isCallAction(String value) {
        return ANSWER.equals(value) || DECLINE.equals(value);
    }
    private static boolean validToken(String value) {
        return value.length() == 36 && value.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    }
}
