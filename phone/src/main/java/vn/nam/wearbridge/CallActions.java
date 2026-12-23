package vn.nam.wearbridge;

import android.app.ActivityOptions;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import java.util.Objects;

/** The answer and decline actions of a ringing call, with what is needed to recognise the same call later. */
record CallActions(PendingIntent answer, PendingIntent decline, long sourceTime,
        String caller, String callerKey, String callerUri) {

    /** The actions one watch card stands for. */
    record Control(String token, long postTime, CallActions actions) {
        boolean matches(long activePostTime, CallActions activeActions) {
            if (!actions.equals(activeActions)) return false;
            // Reposts can change postTime without changing the ringing call.
            return postTime == activePostTime || (actions.sourceTime() > 0
                    && actions.sourceTime() <= postTime && (!actions.caller().isEmpty()
                    || (actions.callerKey() != null && !actions.callerKey().isBlank())
                    || (actions.callerUri() != null && !actions.callerUri().isBlank())));
        }
    }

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

    void send(Context context, boolean answering) throws PendingIntent.CanceledException {
        PendingIntent action = answering ? answer : decline;
        ActivityOptions options = activityOptions(answering, action);
        if (options == null) action.send();
        else action.send(context, 0, null, null, null, null, options.toBundle());
    }

    static ActivityOptions activityOptions(boolean answering, PendingIntent action) {
        if (Build.VERSION.SDK_INT < 36 || !answering || !action.isActivity()) return null;
        // Android grants launch privileges only while Wear Bridge is visible on the phone.
        return ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE);
    }
}
