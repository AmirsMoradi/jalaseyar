package com.amirhossein.jalaseyar.ui.meeting;

import android.app.Application;
import android.app.ActivityManager;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.LlamaSummarizer;
import com.amirhossein.jalaseyar.ai.Minutes;
import com.amirhossein.jalaseyar.ai.MeetingAnalyzer;
import com.amirhossein.jalaseyar.ai.Transcript;
import com.amirhossein.jalaseyar.ai.TranscriptCheckpoint;
import com.amirhossein.jalaseyar.ai.WhisperTranscriber;
import com.amirhossein.jalaseyar.data.local.TranscriptLine;
import com.amirhossein.jalaseyar.ai.VoiceMatch;
import com.amirhossein.jalaseyar.ai.VoiceProfiles;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.MeetingDao;
import com.amirhossein.jalaseyar.data.local.MeetingEntity;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;
import com.amirhossein.jalaseyar.data.local.SpeechTurn;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class TurnModel extends AndroidViewModel {
    final MutableLiveData<Integer> progress = new MutableLiveData<>(-1);
    final MeetingDao dao;
    int message;
    int completed, windows;
    long remainingMs;
    int page;
    int transcriptPage;
    boolean writing;
    boolean reporting;
    private volatile LlamaSummarizer languageModel;
    private volatile boolean cancelled;
    private volatile WhisperTranscriber engine;
    private static final java.util.concurrent.Semaphore decoder = new java.util.concurrent.Semaphore(1);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicBoolean running = new AtomicBoolean();

    public TurnModel(@NonNull Application application) {
        super(application);
        dao = AppDatabase.getInstance(application).meetings();
    }

    boolean busy() {
        return progress.getValue() >= 0;
    }

    void start(long id, boolean transcribe) {
        process(id, transcribe, false);
    }

    void report(long id) {
        process(id, false, true);
    }

    private void process(long id, boolean transcribe, boolean minutes) {
        if (busy()) return;
        writing = transcribe;
        reporting = minutes;
        cancelled = false;
        running.set(true);
        message = 0;
        completed = windows = 0;
        remainingMs = 0;
        progress.setValue(0);
        worker.execute(() -> {
            int result;
            try {
                result = minutes ? summarize(id) : transcribe ? transcribe(id) : analyze(id);
            } catch (LlamaSummarizer.StorageFull e) {
                result = R.string.minutes_space;
            } catch (InterruptedException e) {
                result = R.string.turn_cancelled;
            } catch (IOException | RuntimeException | LinkageError e) {
                result = cancelled ? R.string.turn_cancelled :
                        minutes ? R.string.minutes_failed : transcribe ? R.string.asr_failed : R.string.turn_failed;
            }
            int notice = result;
            main.post(() -> {
                running.set(false);
                if (notice == R.string.turn_saved) page = 0;
                if (notice == R.string.asr_saved) transcriptPage = 0;
                message = notice;
                progress.setValue(-1);
            });
        });
    }

    private int analyze(long id) throws IOException, InterruptedException {
        MeetingEntity meeting = dao.find(id);
        if (meeting == null || meeting.active() || meeting.audioPath == null) return R.string.audio_unavailable;
        return prepareTurns(meeting, false);
    }

    private int prepareTurns(MeetingEntity meeting, boolean firstPass) throws IOException, InterruptedException {
        long id = meeting.id;
        Map<Long, byte[]> profiles = new HashMap<>();
        for (SpeakerEntity person : dao.attendees(id)) {
            if (VoiceMatch.valid(person.voiceEmbedding)) profiles.put(person.id, person.voiceEmbedding);
        }
        if (!profiles.isEmpty() && !VoiceProfiles.installed(getApplication())) return R.string.model_missing;
        List<SpeechTurn> turns = MeetingAnalyzer.analyze(getApplication(), id, new File(meeting.audioPath),
                meeting.language, profiles, () -> !running.get(), value -> progress(firstPass ? value / 5 : value));
        if (firstPass ? !running.get() : !running.compareAndSet(true, false)) return R.string.turn_cancelled;
        if (turns.isEmpty()) return R.string.turn_empty;
        dao.replaceTurns(id, turns);
        return R.string.turn_saved;
    }

    private int transcribe(long id) throws IOException, InterruptedException {
        if (!decoder.tryAcquire()) return R.string.asr_busy;
        try {
            MeetingEntity meeting = dao.find(id);
            if (meeting == null || meeting.active() || meeting.audioPath == null) return R.string.audio_unavailable;
            List<SpeechTurn> turns = dao.savedTurns(id);
            if (turns.isEmpty()) {
                int status = prepareTurns(meeting, true);
                if (status != R.string.turn_saved) return status;
                turns = dao.savedTurns(id);
            }
            if (!running.get()) throw new InterruptedException();
            ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
            getApplication().getSystemService(ActivityManager.class).getMemoryInfo(memory);
            if (memory.lowMemory || memory.availMem < 1100L * 1024 * 1024) return R.string.asr_memory;
            progress(20);
            List<TranscriptLine> lines;
            try (WhisperTranscriber whisper = new WhisperTranscriber(getApplication().getAssets())) {
                engine = whisper;
                long start = android.os.SystemClock.elapsedRealtime();
                lines = Transcript.run(whisper, id, new File(meeting.audioPath), meeting.language, turns,
                        (int) meeting.durationMs, getApplication().getNoBackupFilesDir(),
                        () -> !running.get(), (done, count, processed) -> {
                            long elapsed = android.os.SystemClock.elapsedRealtime() - start;
                            main.post(() -> {
                                if (!running.get() || count == 0) return;
                                completed = done;
                                windows = count;
                                remainingMs = processed < 2 ? 0 : elapsed * (count - done) / processed;
                                progress.setValue(20 + 79 * done / count);
                            });
                        });
            } finally {
                engine = null;
            }
            if (!running.compareAndSet(true, false)) return R.string.turn_cancelled;
            if (!lines.isEmpty()) dao.replaceLines(id, lines);
            TranscriptCheckpoint.clear(getApplication().getNoBackupFilesDir(), id);
            if (lines.isEmpty()) return R.string.asr_empty;
            return R.string.asr_saved;
        } finally {
            decoder.release();
        }
    }

    private int summarize(long id) throws IOException, InterruptedException {
        if (!decoder.tryAcquire()) return R.string.asr_busy;
        try {
            MeetingEntity meeting = dao.find(id);
            List<TranscriptLine> lines = dao.savedLines(id);
            if (meeting == null || meeting.active() || lines.isEmpty()) return R.string.minutes_first;
            Map<Long, String> names = new HashMap<>();
            for (SpeakerEntity person : dao.attendees(id)) names.put(person.id, person.fullName);
            Minutes minutes = new Minutes(lines, dao.savedTurns(id), names, meeting.markers, meeting.language);
            ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
            getApplication().getSystemService(ActivityManager.class).getMemoryInfo(memory);
            if (memory.lowMemory || memory.availMem < 1550L * 1024 * 1024) return R.string.minutes_memory;
            List<Minutes.Entry> entries;
            try (LlamaSummarizer model = new LlamaSummarizer(getApplication(),
                    () -> !running.get(), value -> progress(value / 5))) {
                languageModel = model;
                progress(20);
                entries = minutes.generate(model, () -> !running.get(), value -> progress(20 + value * 79 / 100));
            } finally {
                languageModel = null;
            }
            ReportData draft = new ReportData();
            if (meeting.summaryReport != null) {
                try {
                    draft = new ReportData(meeting.summaryReport);
                } catch (org.json.JSONException ignored) {
                }
            }
            draft.entries.clear();
            draft.entries.addAll(entries);
            draft.signature = minutes.signature();
            draft.edited = false;
            String report = draft.encode();
            if (!running.compareAndSet(true, false)) return R.string.turn_cancelled;
            return dao.saveReport(id, meeting.summaryReport, report) == 1 ? R.string.minutes_saved : R.string.minutes_failed;
        } finally {
            decoder.release();
        }
    }

    private void progress(int value) {
        main.post(() -> {
            if (running.get()) progress.setValue(value);
        });
    }

    void edit(TranscriptLine line, String text, Long speaker, boolean manual) {
        if (busy()) return;
        worker.execute(() -> {
            try {
                int changed = text != null ? dao.editText(line.meetingId, line.startMs, text)
                        : dao.editSpeaker(line.meetingId, line.startMs, speaker, manual);
                if (changed == 1) return;
            } catch (RuntimeException ignored) {
            }
            main.post(() -> {
                if (!busy()) {
                    reporting = false;
                    writing = true;
                    message = R.string.error;
                    progress.setValue(-1);
                }
            });
        });
    }

    void cancel() {
        cancelled = true;
        running.set(false);
        LlamaSummarizer summary = languageModel;
        if (summary != null) summary.cancel();
        WhisperTranscriber current = engine;
        if (current != null) current.cancel();
    }

    void assign(SpeechTurn turn, Long id) {
        if (busy()) return;
        worker.execute(() -> {
            try {
                if (dao.correct(turn.meetingId, turn.startMs, id) == 1) return;
            } catch (RuntimeException ignored) {
            }
            main.post(() -> {
                if (!busy()) {
                    writing = reporting = false;
                    message = R.string.error;
                    progress.setValue(-1);
                }
            });
        });
    }

    @Override protected void onCleared() {
        cancel();
        worker.shutdown();
    }
}
