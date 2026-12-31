package com.amirhossein.jalaseyar.ui.meeting;

import android.app.ActivityManager;
import android.content.Context;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.MeetingAnalyzer;
import com.amirhossein.jalaseyar.ai.Transcript;
import com.amirhossein.jalaseyar.ai.TranscriptCheckpoint;
import com.amirhossein.jalaseyar.ai.VoiceMatch;
import com.amirhossein.jalaseyar.ai.VoiceProfiles;
import com.amirhossein.jalaseyar.ai.WhisperTranscriber;
import com.amirhossein.jalaseyar.audio.AudioRecordingService;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.MeetingDao;
import com.amirhossein.jalaseyar.data.local.MeetingEntity;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;
import com.amirhossein.jalaseyar.data.local.SpeechTurn;
import com.amirhossein.jalaseyar.data.local.TranscriptLine;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

final class SpeechJob {
    interface Listener {
        void update(int percent, int done, int total, long remaining, boolean live);
    }

    private final Context app;
    private final MeetingDao dao;
    private final long id;
    private final AsrMode mode;
    private final Listener listener;
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final ActivityManager memory;
    private final PowerManager power;
    private final BatteryManager battery;
    private volatile WhisperTranscriber engine;
    private volatile int reason = R.string.turn_cancelled;
    private long checked;
    private File audio;

    SpeechJob(Context context, long id, AsrMode mode, Listener listener) {
        app = context.getApplicationContext();
        dao = AppDatabase.getInstance(app).meetings();
        this.id = id;
        this.mode = mode;
        this.listener = listener;
        memory = app.getSystemService(ActivityManager.class);
        power = app.getSystemService(PowerManager.class);
        battery = app.getSystemService(BatteryManager.class);
    }

    void cancel(int message) {
        if (running.compareAndSet(true, false)) {
            reason = message;
            WhisperTranscriber current = engine;
            if (current != null) current.cancel();
        }
    }

    private boolean stopped() {
        if (!running.get()) return true;
        long now = SystemClock.elapsedRealtime();
        if (checked != 0 && now - checked < 1500) return false;
        checked = now;
        int heat = Build.VERSION.SDK_INT >= 29 ? power.getCurrentThermalStatus() : 0;
        int percent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        memory.getMemoryInfo(info);
        if (Build.VERSION.SDK_INT >= 29 && heat >= PowerManager.THERMAL_STATUS_SEVERE) cancel(R.string.asr_hot);
        else if (percent >= 0 && percent <= 10 && !battery.isCharging()) cancel(R.string.asr_low);
        else if (info.lowMemory) cancel(R.string.asr_memory);
        WhisperTranscriber current = engine;
        if (current != null) {
            boolean limit = power.isPowerSaveMode() || (Build.VERSION.SDK_INT >= 29
                    && heat >= PowerManager.THERMAL_STATUS_MODERATE);
            current.threads(limit ? 2 : AudioRecordingService.active() != null ? 3 : 4);
        }
        return !running.get();
    }

    int run() {
        if (!TurnModel.decoder.tryAcquire()) return R.string.asr_busy;
        try {
            MeetingEntity meeting = dao.find(id);
            if (meeting == null || meeting.audioPath == null) return R.string.audio_unavailable;
            audio = new File(meeting.audioPath);
            boolean live = meeting.active();
            List<SpeechTurn> turns = dao.savedTurns(id);
            Map<Long, byte[]> profiles = new HashMap<>();
            if (turns.isEmpty()) {
                for (SpeakerEntity person : dao.attendees(id)) {
                    if (VoiceMatch.valid(person.voiceEmbedding)) profiles.put(person.id, person.voiceEmbedding);
                }
                if (!profiles.isEmpty() && !VoiceProfiles.installed(app)) return R.string.model_missing;
                if (!live) {
                    turns = MeetingAnalyzer.analyze(app, id, audio, meeting.language, profiles, this::stopped,
                            value -> listener.update(value / 5, 0, 0, 0, false));
                    if (stopped()) return reason;
                    if (turns.isEmpty()) return R.string.turn_empty;
                    dao.replaceTurns(id, turns);
                }
            }
            if (stopped()) return reason;
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            memory.getMemoryInfo(info);
            int needed = (mode == AsrMode.DRAFT ? 650 : 1100) + (live ? 300 : 0);
            if (info.availMem < needed * 1024L * 1024) return R.string.asr_memory;
            listener.update(20, 0, 0, 0, live);
            List<TranscriptLine> lines;
            try (WhisperTranscriber whisper = new WhisperTranscriber(app.getAssets(), mode.beam, mode == AsrMode.DRAFT);
                 Transcript.Session session = new Transcript.Session(whisper, id, audio, meeting.language,
                         app.getNoBackupFilesDir(), mode.key, this::stopped)) {
                engine = whisper;
                checked = 0;
                if (stopped()) return reason;
                if (live) {
                    turns = MeetingAnalyzer.analyze(app, id, audio, meeting.language, profiles, this::stopped,
                            value -> {}, (read, pending) -> follow(session, read, pending));
                    meeting = dao.find(id);
                    if (stopped()) return reason;
                    if (meeting == null || meeting.active()) return R.string.audio_unavailable;
                    if (turns.isEmpty()) return R.string.turn_empty;
                    dao.replaceTurns(id, turns);
                }
                long start = SystemClock.elapsedRealtime();
                lines = session.finish(turns, (int) meeting.durationMs, (done, total, processed) -> {
                    long elapsed = SystemClock.elapsedRealtime() - start;
                    long eta = processed < 2 ? 0 : elapsed * (total - done) / processed;
                    listener.update(20 + 79 * done / Math.max(1, total), done, total, eta, false);
                });
            } finally {
                engine = null;
            }
            if (!running.compareAndSet(true, false)) return reason;
            if (!lines.isEmpty()) dao.replaceLines(id, lines);
            TranscriptCheckpoint.clear(app.getNoBackupFilesDir(), id);
            return lines.isEmpty() ? R.string.asr_empty : R.string.asr_saved;
        } catch (IOException | InterruptedException | RuntimeException | LinkageError e) {
            return running.get() ? R.string.asr_failed : reason;
        } finally {
            TurnModel.decoder.release();
        }
    }

    private int follow(Transcript.Session session, int read, List<SpeechTurn> turns)
            throws IOException, InterruptedException {
        if (read > 0 && !turns.isEmpty()) {
            int done = session.follow(turns, read / 16);
            listener.update(20, done, 0, 0, true);
        }
        while (!stopped()) {
            MeetingEntity row = dao.find(id);
            if (row == null) throw new IOException();
            if (!row.active()) {
                try (DataInputStream input = new DataInputStream(new FileInputStream(audio))) {
                    return -MeetingAnalyzer.readHeader(input, audio.length());
                }
            }
            if (AudioRecordingService.active() == null) throw new IOException();
            int limit = (int) (row.durationMs * 16) - 512;
            if (limit >= read + 512) return limit;
            Thread.sleep(1000);
        }
        throw new InterruptedException();
    }
}
