package com.cybereun.softschedule;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebView;

/** 앱을 닫아 둔 동안의 동기화. 화면 없이 같은 웹 페이지를 열어 맞추고 끝낸다. */
public final class SyncJob extends JobService {
    private static final int HOURLY = 1, DIRTY = 2;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable LATE = SyncJob::finish;
    private static SyncJob running;
    private static volatile boolean dirty;
    private JobParameters job;
    private WebView web;

    private static JobInfo.Builder job(Context c, int id) {
        return new JobInfo.Builder(id, new ComponentName(c, SyncJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true);
    }

    static void hourly(Context c, boolean on) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (on) s.schedule(job(c, HOURLY).setPeriodic(3600_000).build()); else s.cancel(HOURLY);
    }

    static void dirty(Context c, boolean on) {
        MAIN.post(() -> {
            dirty = on;
            if (running != null && running.job.getJobId() == DIRTY) return; // 지금 도는 작업이 끝날 때 다시 할지 정한다
            JobScheduler s = c.getSystemService(JobScheduler.class);
            if (on) s.schedule(job(c, DIRTY).setMinimumLatency(10_000).build()); else s.cancel(DIRTY);
        });
    }

    @Override public boolean onStartJob(JobParameters p) {
        if (running != null) return false;
        job = p;
        running = this;
        if (p.getJobId() == DIRTY) dirty = true;
        MAIN.postDelayed(LATE, 90_000);
        MainActivity open = MainActivity.live;
        if (open != null) open.sync(); // 창이 살아 있으면 두 화면이 일정을 따로 고치지 않게 그쪽에 맡긴다
        else Page.open(this, web = new WebView(this), new Page.Host(getApplicationContext()));
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) {
        if (running == this) close();
        return true;
    }

    @Override public void onNetworkChanged(JobParameters p) { }

    static void done() { MAIN.post(LATE); }

    /** 창이 열리면 창 쪽에서 맞추므로 여기서는 그만둔다. */
    static void finish() {
        if (running == null) return;
        SyncJob j = running;
        j.close();
        j.jobFinished(j.job, j.job.getJobId() == DIRTY && dirty);
    }

    private void close() {
        MAIN.removeCallbacks(LATE);
        running = null;
        if (web != null) { web.destroy(); web = null; }
    }
}
