package com.amirhossein.jalaseyar.audio;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.NotificationCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.MeetingDao;
import com.amirhossein.jalaseyar.data.local.MeetingEntity;
import com.amirhossein.jalaseyar.ui.meeting.RecordActivity;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;

public final class AudioRecordingService extends Service {
    public static final String PAUSE = "pause", RESUME = "resume", MARK = "mark", STOP = "stop";
    public static final String TOKEN = "session";
    private static final String START = "start", CHANNEL = "meeting_audio";
    private static final int NOTICE = 271;
    private static final MutableLiveData<State> LIVE = new MutableLiveData<>();
    private static volatile String current;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinkedBlockingQueue<String> commands = new LinkedBlockingQueue<>();
    private volatile boolean destroyed;
    private String token;
    private MeetingEntity meeting;
    private PowerManager.WakeLock wake;
    private int markCount;
    private long lastMark = -1;
    private boolean paused;
    private long elapsed;
    private int problem;
    private Context localized;

    public static final class State {
        public final String token, title;
        public final long id, ms, startedAt;
        public final boolean paused, done;
        public final int marks, error, peak;

        private State(String token, MeetingEntity meeting, long ms, boolean paused,
                      boolean done, int marks, int error, int peak) {
            this.token = token;
            title = meeting.title;
            startedAt = meeting.createdAt;
            id = meeting.id;
            this.ms = ms;
            this.paused = paused;
            this.done = done;
            this.marks = marks;
            this.error = error;
            this.peak = peak;
        }
    }

    public static LiveData<State> live() { return LIVE; }
    public static String active() { return current; }

    public static String begin(Context context, MeetingEntity meeting, long[] attendees) {
        if (current != null) return current;
        String key = UUID.randomUUID().toString();
        Intent start = new Intent(context, AudioRecordingService.class)
                .setAction(START).putExtra(TOKEN, key).putExtra("title", meeting.title)
                .putExtra("subject", meeting.subject).putExtra("location", meeting.location)
                .putExtra("language", meeting.language).putExtra("ids", attendees);
        current = key;
        LIVE.setValue(new State(key, meeting, 0, false, false, 0, 0, 0));
        try {
            if (context.startForegroundService(start) == null) throw new IllegalStateException();
            return key;
        } catch (RuntimeException error) {
            current = null;
            LIVE.setValue(null);
            throw error;
        }
    }

    public static void send(Context context, String key, String action) {
        if (key != null && key.equals(current)) {
            context.startService(new Intent(context, AudioRecordingService.class)
                    .setAction(action).putExtra(TOKEN, key));
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String key = intent == null ? null : intent.getStringExtra(TOKEN);
        if (key == null || !key.equals(current)) {
            if (current == null) stopSelf();
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (!START.equals(action)) {
            if (action != null && key.equals(token)) commands.offer(action);
            return START_NOT_STICKY;
        }
        if (token != null) return START_NOT_STICKY;
        token = key;
        meeting = new MeetingEntity(intent.getStringExtra("title"));
        meeting.subject = intent.getStringExtra("subject");
        meeting.location = intent.getStringExtra("location");
        meeting.language = intent.getStringExtra("language");
        meeting.markers = "";
        meeting.status = "RECORDING";
        localized = this;
        if (Build.VERSION.SDK_INT < 33 && !AppCompatDelegate.getApplicationLocales().isEmpty()) {
            android.content.res.Configuration config = new android.content.res.Configuration(
                    getResources().getConfiguration());
            config.setLocale(AppCompatDelegate.getApplicationLocales().get(0));
            localized = createConfigurationContext(config);
        }
        try {
            NotificationChannel channel = new NotificationChannel(CHANNEL, localized.getString(R.string.channel_name),
                    NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
            startForeground(NOTICE, notification());
            wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                    "JalaseYar:Meeting");
            new Thread(() -> capture(intent.getLongArrayExtra("ids")), "MeetingRecorder").start();
        } catch (RuntimeException e) {
            problem = R.string.start_failed;
            finishSession();
        }
        return START_NOT_STICKY;
    }

    private Notification notification() {
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        Intent open = new Intent(this, RecordActivity.class).putExtra(TOKEN, token)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Intent end = new Intent(this, AudioRecordingService.class).setAction(STOP).putExtra(TOKEN, token);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(localized, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(localized.getString(paused ? R.string.paused : R.string.recording))
                .setContentText(meeting.title)
                .setContentIntent(PendingIntent.getActivity(this, token.hashCode(), open, flags))
                .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .addAction(R.drawable.ic_stop, localized.getString(R.string.finish_meeting),
                        PendingIntent.getService(this, token.hashCode(), end, flags));
        if (!paused) builder.setWhen(System.currentTimeMillis() - elapsed).setUsesChronometer(true);
        else builder.setShowWhen(false);
        return builder.build();
    }

    private void publish(int peak) {
        LIVE.postValue(new State(token, meeting, elapsed, paused, false, markCount, problem, peak));
    }

    private void capture(long[] ids) {
        MeetingDao dao = null;
        File path = new File(getFilesDir(), "meeting_" + token + ".wav");
        try {
            dao = AppDatabase.getInstance(this).meetings();
            if (path.getParentFile().getUsableSpace() <= MeetingWav.RESERVE) {
                problem = R.string.storage_low;
                return;
            }
            List<Long> selected = new ArrayList<>();
            for (long id : ids) selected.add(id);
            meeting.audioPath = path.getAbsolutePath();
            meeting.id = dao.createWithAttendees(meeting, selected);
            try (MeetingWav wav = new MeetingWav(path)) {
                record(dao, wav, path);
            }
        } catch (IOException | RuntimeException e) {
            problem = meeting.id == 0 ? R.string.start_failed : R.string.record_problem;
        } finally {
            if (wake != null && wake.isHeld()) wake.release();
            if (destroyed && problem == 0) problem = R.string.record_problem;
            if (dao != null && meeting.id > 0) {
                try {
                    if (elapsed == 0 && path.length() <= 44) {
                        dao.delete(meeting);
                        path.delete();
                        meeting.id = 0;
                        if (problem == 0) problem = R.string.start_failed;
                    } else {
                        if (problem != 0 && path.length() > 44) {
                            try {
                                elapsed = MeetingWav.recover(path);
                            } catch (IOException e) {
                                problem = R.string.record_problem;
                            }
                        }
                        save(dao, problem == 0 ? "SAVED" : "INTERRUPTED");
                    }
                } catch (RuntimeException e) {
                    problem = R.string.record_problem;
                }
            }
            main.post(this::finishSession);
        }
    }

    private void save(MeetingDao dao, String state) {
        if (dao.progress(meeting.id, elapsed, state, meeting.markers) != 1) throw new IllegalStateException();
    }

    @SuppressLint({"MissingPermission", "WakelockTimeout"})
    private void record(MeetingDao dao, MeetingWav wav, File path) throws IOException {
        int format = AudioFormat.ENCODING_PCM_16BIT;
        int channel = AudioFormat.CHANNEL_IN_MONO;
        int buffer = AudioRecord.getMinBufferSize(WavSample.RATE, channel, format);
        if (buffer < 1) throw new IOException();
        AudioRecord mic = new AudioRecord(MediaRecorder.AudioSource.MIC, WavSample.RATE,
                channel, format, Math.max(buffer * 2, 64000));
        try {
            short[] block = new short[1600];
            long checkpoint = 0;
            wake.acquire();
            mic.startRecording();
            if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IOException();
            publish(0);
            while (!destroyed) {
                String command;
                try {
                    command = paused ? commands.take() : commands.poll();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException(e);
                }
                if (STOP.equals(command)) break;
                if (MARK.equals(command) && elapsed != lastMark) {
                    wav.checkpoint();
                    meeting.markers += (markCount == 0 ? "" : ",") + elapsed;
                    markCount++;
                    lastMark = elapsed;
                    save(dao, paused ? "PAUSED" : "RECORDING");
                    publish(0);
                }
                if (PAUSE.equals(command) && !paused) {
                    mic.stop();
                    paused = true;
                    wav.checkpoint();
                    save(dao, "PAUSED");
                    wake.release();
                    startForeground(NOTICE, notification());
                    publish(0);
                } else if (RESUME.equals(command) && paused) {
                    wake.acquire();
                    mic.startRecording();
                    if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IOException();
                    paused = false;
                    save(dao, "RECORDING");
                    startForeground(NOTICE, notification());
                    publish(0);
                }
                if (paused) continue;
                int count = mic.read(block, 0, block.length);
                if (count <= 0) throw new IOException();
                wav.append(block, count);
                elapsed = wav.duration();
                int peak = 0;
                for (int i = 0; i < count; i++) peak = Math.max(peak, Math.abs((int) block[i]));
                publish(peak);
                if (wav.full() || elapsed - checkpoint >= 3000) {
                    wav.checkpoint();
                    save(dao, "RECORDING");
                    checkpoint = elapsed;
                    if (wav.full() || path.getParentFile().getUsableSpace() <= MeetingWav.RESERVE) {
                        problem = wav.full() ? R.string.wav_limit : R.string.storage_low;
                        break;
                    }
                    if (Build.VERSION.SDK_INT >= 29) {
                        android.media.AudioRecordingConfiguration cfg = mic.getActiveRecordingConfiguration();
                        if (cfg != null && cfg.isClientSilenced()) {
                            problem = R.string.mic_busy;
                            break;
                        }
                    }
                }
            }
        } finally {
            mic.release();
        }
    }

    private void finishSession() {
        if (!token.equals(current)) return;
        current = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        LIVE.setValue(new State(token, meeting, elapsed, false, true, markCount, problem, 0));
        if (problem != 0) android.widget.Toast.makeText(localized, problem, android.widget.Toast.LENGTH_LONG).show();
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        commands.offer(STOP);
        super.onDestroy();
    }
}
