package com.amirhossein.jalaseyar.ui.meeting;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.MeetingAnalyzer;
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
    int page;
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

    void start(long id) {
        if (busy()) return;
        running.set(true);
        message = 0;
        progress.setValue(0);
        worker.execute(() -> {
            int result;
            try {
                result = analyze(id);
            } catch (InterruptedException e) {
                result = R.string.turn_cancelled;
            } catch (IOException | RuntimeException | LinkageError e) {
                result = R.string.turn_failed;
            }
            int notice = result;
            main.post(() -> {
                running.set(false);
                if (notice == R.string.turn_saved) page = 0;
                message = notice;
                progress.setValue(-1);
            });
        });
    }

    private int analyze(long id) throws IOException, InterruptedException {
        MeetingEntity meeting = dao.find(id);
        if (meeting == null || meeting.active() || meeting.audioPath == null) return R.string.audio_unavailable;
        Map<Long, byte[]> profiles = new HashMap<>();
        for (SpeakerEntity person : dao.attendees(id)) {
            if (VoiceMatch.valid(person.voiceEmbedding)) profiles.put(person.id, person.voiceEmbedding);
        }
        if (!profiles.isEmpty() && !VoiceProfiles.installed(getApplication())) return R.string.model_missing;
        List<SpeechTurn> turns = MeetingAnalyzer.analyze(getApplication(), id, new File(meeting.audioPath),
                meeting.language, profiles, () -> !running.get(), value -> main.post(() -> {
                    if (running.get()) progress.setValue(value);
                }));
        if (!running.compareAndSet(true, false)) return R.string.turn_cancelled;
        if (turns.isEmpty()) return R.string.turn_empty;
        dao.replaceTurns(id, turns);
        return R.string.turn_saved;
    }

    void cancel() {
        running.set(false);
    }

    void assign(SpeechTurn turn, Long id) {
        if (busy()) return;
        worker.execute(() -> {
            try {
                if (dao.correct(turn.meetingId, turn.startMs, id) == 1) return;
            } catch (RuntimeException ignored) {
            }
            main.post(() -> {
                message = R.string.error;
                if (!busy()) progress.setValue(-1);
            });
        });
    }

    @Override protected void onCleared() {
        cancel();
        worker.shutdown();
    }
}
