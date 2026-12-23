package vn.nam.wearbridge;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import java.util.Arrays;
import java.util.Locale;

/** The reply action of a source notification. */
record ReplyTarget(PendingIntent intent, RemoteInput input) {
    /** Returns null when the notification has no action that can take a typed reply from the watch. */
    static ReplyTarget find(Notification notification) {
        ReplyTarget onPhone = find(notification.actions);
        if (onPhone != null) return onPhone;
        return find(new Notification.WearableExtender(notification).getActions().toArray(new Notification.Action[0]));
    }

    private static ReplyTarget find(Notification.Action[] actions) {
        if (actions == null) return null;
        ReplyTarget fallback = null;
        for (Notification.Action action : actions) {
            if (action == null || action.actionIntent == null) continue;
            RemoteInput input = freeForm(action);
            if (input == null) continue;
            if (Build.VERSION.SDK_INT >= 31 && (action.actionIntent.isActivity()
                    || action.actionIntent.isImmutable() || action.isAuthenticationRequired())) continue;
            ReplyTarget target = new ReplyTarget(action.actionIntent, input);
            if (action.getSemanticAction() == Notification.Action.SEMANTIC_ACTION_REPLY) return target;
            if (action.getSemanticAction() == Notification.Action.SEMANTIC_ACTION_NONE && fallback == null) {
                String label = Packet.crop(action.title, 100).toLowerCase(Locale.ROOT);
                if (label.contains("reply") || label.contains("trả lời") || label.contains("phản hồi")
                        || label.equals("답장")) fallback = target;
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

    boolean matches(ReplyTarget other) {
        return other != null && intent.equals(other.intent)
                && input.getResultKey().equals(other.input.getResultKey())
                && input.getEditChoicesBeforeSending() == other.input.getEditChoicesBeforeSending()
                && input.getAllowedDataTypes().equals(other.input.getAllowedDataTypes())
                && TextUtils.equals(input.getLabel(), other.input.getLabel())
                && Arrays.equals(input.getChoices(), other.input.getChoices())
                && input.getExtras().isEmpty() == other.input.getExtras().isEmpty();
    }

    Intent filledWith(String text) {
        Bundle result = new Bundle();
        result.putCharSequence(input.getResultKey(), text);
        Intent fillIn = new Intent();
        RemoteInput.addResultsToIntent(new RemoteInput[]{input}, fillIn, result);
        RemoteInput.setResultsSource(fillIn, RemoteInput.SOURCE_FREE_FORM_INPUT);
        return fillIn;
    }
}
