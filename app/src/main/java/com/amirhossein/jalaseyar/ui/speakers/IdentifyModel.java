package com.amirhossein.jalaseyar.ui.speakers;

import android.app.Application;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.VoiceMatch;
import com.amirhossein.jalaseyar.ai.VoiceProfiles;
import com.amirhossein.jalaseyar.audio.SampleRecorder;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class IdentifyModel extends AndroidViewModel {
    final MutableLiveData<Integer> changes = new MutableLiveData<>(0);
    final Set<Long> selected = new HashSet<>();
    final List<SpeakerEntity> people = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean closed;
    SampleRecorder recorder;
    boolean preparing;
    int ticks;
    Message result;

    public IdentifyModel(@NonNull Application application) {
        super(application);
    }

    boolean busy() {
        return preparing || recorder != null;
    }

    static final class Message {
        final int id;
        final Object[] args;

        Message(int id, Object... args) {
            this.id = id;
            this.args = args;
        }
    }

    static String label(SpeakerEntity person) {
        String code = person.personnelCode;
        return person.fullName + "  ·  " + (code == null ? "#" + person.id : code);
    }

    void update(List<SpeakerEntity> rows) {
        people.clear();
        people.addAll(rows);
        Set<Long> ready = new HashSet<>();
        for (SpeakerEntity person : people) {
            if (VoiceMatch.valid(person.voiceEmbedding)) ready.add(person.id);
        }
        selected.retainAll(ready);
        changes.setValue(0);
    }

    void prepare(Uri uri) {
        if (busy() || closed) return;
        preparing = true;
        result = new Message(R.string.working);
        changes.setValue(0);
        Personnel.io.execute(() -> {
            try {
                if (uri != null) VoiceProfiles.install(getApplication(), uri);
                int errors = VoiceProfiles.prepare(getApplication());
                completed(null, errors == 0 ? new Message(R.string.prepared_voice) :
                        new Message(R.string.partial_failure, errors));
            } catch (IOException | RuntimeException | LinkageError e) {
                completed(null, new Message(uri == null ? R.string.model_error : R.string.import_failed));
            }
        });
    }

    void start() {
        if (closed || busy() || selected.isEmpty()) return;
        Map<Long, byte[]> candidates = new HashMap<>();
        Map<Long, String> labels = new HashMap<>();
        for (SpeakerEntity person : people) {
            if (selected.contains(person.id) && VoiceMatch.valid(person.voiceEmbedding)) {
                candidates.put(person.id, person.voiceEmbedding);
                labels.put(person.id, label(person));
            }
        }
        if (candidates.isEmpty()) return;
        SampleRecorder active = new SampleRecorder();
        recorder = active;
        ticks = 0;
        result = new Message(R.string.remaining, 5);
        changes.setValue(0);
        Personnel.io.execute(() -> {
            try {
                short[] pcm = active.record(5, count -> main.post(() -> {
                    if (recorder != active) return;
                    ticks = count;
                    result = count >= 50 ? new Message(R.string.analyzing) : new Message(R.string.remaining, 5 - count / 10);
                    changes.setValue(count);
                }));
                long id;
                try {
                    id = VoiceProfiles.identify(getApplication(), pcm, candidates);
                } catch (IOException | RuntimeException | LinkageError error) {
                    completed(active, new Message(R.string.model_error));
                    return;
                }
                completed(active, id == VoiceMatch.UNKNOWN ? new Message(R.string.unknown) :
                        new Message(R.string.recognized, labels.get(id)));
            } catch (SampleRecorder.Silent e) {
                completed(active, new Message(R.string.silent));
            } catch (IOException | RuntimeException | LinkageError e) {
                completed(active, new Message(R.string.audio_error));
            }
        });
    }

    private void completed(SampleRecorder active, Message message) {
        main.post(() -> {
            if (closed || recorder != active) return;
            recorder = null;
            preparing = false;
            result = message;
            changes.setValue(0);
        });
    }

    void cancel() {
        if (recorder == null) return;
        recorder.cancel();
        recorder = null;
        result = null;
        changes.setValue(0);
    }

    @Override
    protected void onCleared() {
        closed = true;
        cancel();
    }
}
