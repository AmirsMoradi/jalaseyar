package com.amirhossein.jalaseyar.ui.meeting;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.NotificationCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.audio.AudioRecordingService;

import java.lang.ref.WeakReference;

public final class TranscriptionService extends Service {
    static final class State {
        final long id, remaining, elapsed;
        final int percent, done, total, message;
        final boolean live;

        State(long id, int percent, int done, int total, long remaining, boolean live, int message) {
            this(id, percent, done, total, remaining, live, message, 0);
        }

        State(long id, int percent, int done, int total, long remaining, boolean live, int message, long elapsed) {
            this.id = id;
            this.elapsed = elapsed;
            this.percent = percent;
            this.done = done;
            this.total = total;
            this.remaining = remaining;
            this.live = live;
            this.message = message;
        }

        boolean busy() {
            return percent >= 0;
        }
    }

    private static final String CHANNEL = "transcription";
    private static final int NOTICE = 272;
    private static final MutableLiveData<State> state = new MutableLiveData<>();
    private static WeakReference<TranscriptionService> current = new WeakReference<>(null);
    private final Handler main = new Handler(Looper.getMainLooper());
    private SpeechJob job;
    private long id, started;
    private Context local;
    private PowerManager.WakeLock wake;
    private boolean ended;

    static LiveData<State> progress() { return state; }

    static int start(Context context, long id, boolean live) {
        State active = state.getValue();
        if (active != null && active.busy()) return R.string.asr_busy;
        state.setValue(new State(id, 0, 0, 0, 0, live, 0));
        try {
            Intent intent = new Intent(context, TranscriptionService.class).putExtra("id", id);
            if (context.startForegroundService(intent) == null) throw new IllegalStateException();
            return 0;
        } catch (RuntimeException e) {
            state.setValue(new State(id, -1, 0, 0, 0, false, R.string.asr_failed));
            return R.string.asr_failed;
        }
    }

    static void cancel(long id) {
        State active = state.getValue();
        if (active == null || !active.busy() || active.id != id) return;
        TranscriptionService service = current.get();
        if (service != null && service.job != null) service.job.cancel(R.string.turn_cancelled);
        else state.setValue(new State(id, -1, 0, 0, 0, false, R.string.turn_cancelled));
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        long requested = intent == null ? -1 : intent.getLongExtra("id", -1);
        if (intent != null && "cancel".equals(intent.getAction())) {
            cancel(requested);
            if (job == null) stopSelf();
            return START_NOT_STICKY;
        }
        if (job != null) return START_NOT_STICKY;
        State initial = state.getValue();
        if (initial == null || !initial.busy() || initial.id != requested) {
            stopSelf();
            return START_NOT_STICKY;
        }
        id = requested;
        started = SystemClock.elapsedRealtime();
        current = new WeakReference<>(this);
        local = this;
        if (Build.VERSION.SDK_INT < 33 && !AppCompatDelegate.getApplicationLocales().isEmpty()) {
            Configuration config = new Configuration(getResources().getConfiguration());
            config.setLocale(AppCompatDelegate.getApplicationLocales().get(0));
            local = createConfigurationContext(config);
        }
        try {
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                    local.getString(R.string.asr_channel), NotificationManager.IMPORTANCE_LOW));
            Notification notice = notification(initial);
            if (Build.VERSION.SDK_INT >= 35) {
                startForeground(NOTICE, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING);
            } else if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTICE, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else startForeground(NOTICE, notice);
            wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                    "JalaseYar:Transcription");
            wake.acquire(6 * 60 * 60 * 1000L);
            job = new SpeechJob(this, id, AsrMode.selected(this, id), (percent, done, total, remaining, live) -> {
                State update = new State(id, percent, done, total, remaining, live, 0);
                main.post(() -> {
                    if (ended) return;
                    State previous = state.getValue();
                    if (previous != null && previous.live == live && previous.percent == percent
                            && previous.done == done && previous.total == total) return;
                    state.setValue(update);
                    try {
                        manager.notify(NOTICE, notification(update));
                    } catch (RuntimeException ignored) {
                    }
                });
            });
            new Thread(() -> {
                Process.setThreadPriority(initial.live ? Process.THREAD_PRIORITY_BACKGROUND
                        : Process.THREAD_PRIORITY_DEFAULT);
                int result = job.run();
                main.post(() -> finish(result));
            }, "MeetingTranscript").start();
        } catch (RuntimeException e) {
            finish(R.string.asr_failed);
        }
        return START_NOT_STICKY;
    }

    private Notification notification(State update) {
        String token = AudioRecordingService.active();
        Intent intent = update.live && token != null
                ? new Intent(this, RecordActivity.class).putExtra(AudioRecordingService.TOKEN, token)
                : new Intent(this, MeetingActivity.class).putExtra("id", id);
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        Intent stop = new Intent(this, TranscriptionService.class).setAction("cancel").putExtra("id", id);
        String label = update.live ? local.getString(R.string.asr_live_progress, update.done)
                : local.getString(update.percent < 20 ? R.string.asr_wait : R.string.asr_work, update.percent);
        if (update.remaining > 0) label += " · " + local.getString(R.string.asr_eta, MeetingUi.time(local, update.remaining));
        return new NotificationCompat.Builder(local, CHANNEL).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(local.getString(R.string.asr_channel)).setContentText(label)
                .setContentIntent(PendingIntent.getActivity(this, (int) id, intent, flags))
                .addAction(R.drawable.ic_stop, local.getString(R.string.asr_stop),
                        PendingIntent.getService(this, (int) id, stop, flags))
                .setProgress(100, update.percent, update.live)
                .setOnlyAlertOnce(true).setOngoing(true).setSilent(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build();
    }

    private void finish(int result) {
        if (ended) return;
        ended = true;
        main.removeCallbacksAndMessages(null);
        current.clear();
        if (wake != null && wake.isHeld()) wake.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        state.setValue(new State(id, -1, 0, 0, 0, false, result, SystemClock.elapsedRealtime() - started));
    }

    @Override public void onTimeout(int startId, int type) {
        if (job != null) job.cancel(R.string.asr_timeout);
        finish(R.string.asr_timeout);
    }

    @Override public void onDestroy() {
        if (!ended && current.get() == this) {
            if (job != null) job.cancel(R.string.turn_cancelled);
            finish(R.string.turn_cancelled);
        }
        super.onDestroy();
    }
}
