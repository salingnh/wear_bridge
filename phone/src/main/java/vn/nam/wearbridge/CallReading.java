package vn.nam.wearbridge;

import android.app.Notification;
import android.app.Person;
import android.os.Build;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a notification says about a call.
 *
 * @param ringing an incoming call rings now
 * @param callEvent the notification is about a call in any state
 * @param plainSummary a group summary that does not declare a call
 * @param announced the caller, when a sentence such as "Cuộc gọi đến từ ..." names one
 */
record CallReading(boolean ringing, boolean callEvent, boolean plainSummary, String announced) {
    private static final Pattern GENERIC_CALL = Pattern.compile("cuộc gọi|gọi thoại|gọi video|gọi nhỡ"
            + "|\\b(incoming|missed|ongoing|outgoing|voice|video|audio|group|whatsapp|telegram|zalo|viber|messenger)\\b.*\\bcall\\b"
            + "|^(in call|call ended|phone|_+)$"
            + "|수신 전화|음성 ?통화|영상 ?통화|보이스톡|페이스톡");
    /** Zalo's own texts while a call rings. Its other call states say "Đang gọi..." or "Calling...". */
    private static final Pattern ZALO_RINGING = Pattern.compile("đang gọi (video )?đến|incoming (voice|video) call");
    private static final Pattern ZALO_GROUP = Pattern.compile("cuộc gọi nhóm|group call");
    private static final Pattern ZALO_INVITE = Pattern.compile("(.+) (mời bạn vào|invites you to join)");

    static CallReading from(PhoneState.Source source, Notification notification, String title, String body) {
        int type = Build.VERSION.SDK_INT >= 34 ? notification.extras.getInt(Notification.EXTRA_CALL_TYPE) : 0;
        boolean category = Notification.CATEGORY_CALL.equals(notification.category);
        // A summary is a call only if the source says so. WhatsApp rings with one.
        boolean plainSummary = type == 0 && (notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
        boolean readsText = !source.requiresExplicitIncomingCall();
        String announced = readsText ? announcedCaller(title) : "";
        if (readsText && announced.isEmpty()) announced = announcedCaller(body);
        boolean ringing = type == 0
                ? readsText && !plainSummary && ringsByText(source, notification, category, title, body, !announced.isEmpty())
                : Build.VERSION.SDK_INT >= 34 && type == Notification.CallStyle.CALL_TYPE_INCOMING;
        return new CallReading(ringing, category || type != 0, plainSummary, announced);
    }

    /** For sources that may ring without declaring a call type. */
    private static boolean ringsByText(PhoneState.Source source, Notification notification, boolean category,
            String title, String body, boolean announced) {
        String text = (title + " " + body).toLowerCase(Locale.ROOT);
        boolean incomingText = text.contains("incoming call") || text.contains("cuộc gọi đến") || announced;
        boolean fullScreen = notification.fullScreenIntent != null;
        if (source == PhoneState.Source.ZALO) {
            // Zalo uses the call category for outgoing and answered calls too, so the text must say it rings.
            return (category || fullScreen) && (zaloRinging(title, body) || incomingText && !nonIncoming(text));
        }
        boolean announcedByScreen = source != PhoneState.Source.SMS && source != PhoneState.Source.FACEBOOK
                && incomingText && fullScreen;
        return (category || announcedByScreen) && !nonIncoming(text);
    }

    /** Display only, empty when unknown. Matching the call still uses the source Person and PendingIntents. */
    String caller(PhoneState.Source source, Person person, boolean hasActions, String title, String body) {
        String caller = person == null ? "" : Packet.crop(person.getName(), 120);
        if (caller.isEmpty()) caller = announced;
        if (!source.requiresExplicitIncomingCall() && caller.isEmpty() && !title.equalsIgnoreCase(source.label)
                && !genericTitle(title)) caller = title;
        if (source.requiresExplicitIncomingCall() || source == PhoneState.Source.ZALO
                || source == PhoneState.Source.MESSENGER && hasActions) {
            caller = nameOrNumber(caller, title);
            if (caller.isEmpty() && source == PhoneState.Source.ZALO) caller = zaloInviter(body);
        }
        return caller;
    }

    static boolean nonIncoming(String text) {
        return text.contains("missed call") || text.contains("cuộc gọi nhỡ") || text.contains("gọi nhỡ")
                || text.contains("ongoing call") || text.contains("in call") || text.contains("outgoing call")
                || text.contains("đang gọi điện") || text.contains("đang trong cuộc gọi")
                || text.contains("cuộc gọi đi") || text.contains("call ended") || text.contains("đã kết thúc");
    }

    static boolean isAppName(String text) {
        String name = visible(text);
        for (PhoneState.Source source : PhoneState.Source.values()) if (name.equalsIgnoreCase(source.label)) return true;
        return false;
    }

    private static boolean genericTitle(String title) {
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

    /** Prefers a name over a number and never returns an app name or a generic call text. */
    private static String nameOrNumber(String person, String title) {
        String caller = genericText(person) ? "" : person;
        if (!caller.isEmpty() && !isNumber(caller)) return caller;
        String name = announcedCaller(title);
        if (name.isEmpty() && !genericText(title)) name = title;
        return caller.isEmpty() || name.codePoints().anyMatch(Character::isLetter) ? name : caller;
    }

    private static boolean genericText(String text) {
        return isAppName(text) || GENERIC_CALL.matcher(visible(text).toLowerCase(Locale.ROOT)).find();
    }

    private static boolean isNumber(String caller) {
        String number = visible(caller);
        return number.codePoints().anyMatch(Character::isDigit)
                && number.codePoints().allMatch(c -> Character.isDigit(c) || Character.isWhitespace(c)
                        || "+-().".indexOf(c) >= 0);
    }

    /** Sources wrap names and numbers in invisible direction marks. */
    private static String visible(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC).replaceAll("\\p{Cf}", "").trim();
    }
}
