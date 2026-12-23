package vn.nam.wearbridge;

import android.content.Context;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Decodes message pictures one at a time, away from calls and text. Use it from the event thread. */
final class ImageQueue {
    static final int CAPACITY = 2;

    interface Reader {
        Preview decode(Context context, Preview.Source source);
    }

    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(0, 1, 10L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(CAPACITY), action -> new Thread(action, "wear-bridge-images"));

    /** Returns false when the queue is full. */
    boolean add(SourceItem item, MessageSlot slot, Runnable decode) {
        item.pendingPreviews.put(slot, decode);
        try {
            worker.execute(decode);
            return true;
        } catch (RejectedExecutionException e) {
            item.pendingPreviews.remove(slot);
            return false;
        }
    }

    void finished(SourceItem item, MessageSlot slot) {
        item.pendingPreviews.remove(slot);
    }

    void cancel(SourceItem item, MessageSlot slot) {
        Runnable pending = item.pendingPreviews.remove(slot);
        if (pending != null) worker.remove(pending);
    }

    void cancelAll(SourceItem item) {
        item.pendingPreviews.values().forEach(worker::remove);
        item.pendingPreviews.clear();
    }

    void stop() {
        worker.shutdownNow();
    }
}
