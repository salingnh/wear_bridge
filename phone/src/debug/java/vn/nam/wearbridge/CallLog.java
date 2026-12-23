package vn.nam.wearbridge;

import android.app.Notification;
import android.app.Person;
import android.content.Context;
import android.util.Log;
import java.util.Locale;

/** Shows how a source describes its calls. Flags only: never log a name, text, number or id here. */
final class CallLog {
    static void log(Context context, PhoneState.Source source, Notification notification, boolean incoming,
            boolean named) {
        if (notification == null || notification.extras == null) return;
        var extras = notification.extras;
        int type = extras.getInt(Notification.EXTRA_CALL_TYPE);
        boolean call = Notification.CATEGORY_CALL.equals(notification.category);
        boolean missed = Notification.CATEGORY_MISSED_CALL.equals(notification.category);
        boolean service = (notification.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0;
        boolean fullScreen = notification.fullScreenIntent != null;
        if (!call && !missed && type == 0 && !service && !fullScreen) return;
        boolean summary = (notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
        boolean enabled = PhoneState.enabled(context, source);
        String title = Packet.crop(extras.getCharSequence(Notification.EXTRA_TITLE), 120);
        String text = (title + " " + Packet.crop(extras.getCharSequence(Notification.EXTRA_TEXT), 500))
                .toLowerCase(Locale.ROOT);
        String typeName = switch (type) {
            case 0 -> "none";
            case Notification.CallStyle.CALL_TYPE_INCOMING -> "incoming";
            case Notification.CallStyle.CALL_TYPE_ONGOING -> "ongoing";
            case Notification.CallStyle.CALL_TYPE_SCREENING -> "screening";
            default -> "other";
        };
        String reason = incoming ? "matched"
                : !enabled ? "source_off"
                : type != 0 ? "type_" + typeName
                : missed ? "missed_call"
                : summary ? "summary_without_type"
                : source.requiresExplicitIncomingCall() ? "needs_call_type"
                : BridgeListener.nonIncoming(text) ? "text_ended_or_outgoing"
                : !call ? "no_call_category"
                : "no_incoming_text";
        Person person = extras.get(Notification.EXTRA_CALL_PERSON) instanceof Person caller ? caller : null;
        int actions = notification.actions == null ? 0 : notification.actions.length;
        Log.i("WearBridgeCall", "source=" + source.name()
                + " enabled=" + enabled
                + " relay=" + (enabled && !PhoneState.probeOnly(context))
                + " summary=" + summary
                + " category=" + (call ? "call" : missed ? "missed_call" : notification.category == null ? "none" : "other")
                + " type=" + typeName
                + " person=" + (person != null)
                + " personName=" + (person != null && !Packet.crop(person.getName(), 1).isEmpty())
                + " answer=" + (extras.get(Notification.EXTRA_ANSWER_INTENT) != null)
                + " decline=" + (extras.get(Notification.EXTRA_DECLINE_INTENT) != null)
                + " actions=" + (actions == 0 ? "none" : actions == 1 ? "one" : actions == 2 ? "two" : "more")
                + " fullScreen=" + fullScreen
                + " service=" + service
                + " titleIsApp=" + BridgeListener.isAppName(title)
                + " incoming=" + incoming
                + " named=" + named
                + " reason=" + reason);
    }
}
