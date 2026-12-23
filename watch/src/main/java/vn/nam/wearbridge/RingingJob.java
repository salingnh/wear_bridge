package vn.nam.wearbridge;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;

/**
 * Keeps the process awake while a call rings on a locked watch. Without it Android freezes the process
 * after a few seconds and holds back the unlock broadcast. It ends with the call, at most RING_TTL later.
 */
public final class RingingJob extends JobService {
    private static final int ID = 1;
    private static RingingJob running;
    private static JobParameters job;

    static void start(Context context) {
        if (running != null) return;
        JobInfo.Builder info = new JobInfo.Builder(ID, new ComponentName(context, RingingJob.class));
        if (Build.VERSION.SDK_INT >= 31) info.setExpedited(true);
        else info.setOverrideDeadline(0);
        context.getSystemService(JobScheduler.class).schedule(info.build());
    }

    static void finish() {
        if (running == null) return;
        running.jobFinished(job, false);
        running = null;
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (!CallBanner.waiting()) return false;
        running = this;
        job = params;
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        running = null;
        return false;
    }
}
