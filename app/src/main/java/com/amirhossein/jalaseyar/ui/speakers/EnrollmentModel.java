package com.amirhossein.jalaseyar.ui.speakers;

import android.app.Application;
import android.database.sqlite.SQLiteConstraintException;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.audio.SampleRecorder;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;

import java.io.File;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public final class EnrollmentModel extends AndroidViewModel {
    final MutableLiveData<Integer> changes = new MutableLiveData<>(0);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService audio = Executors.newSingleThreadExecutor();
    private boolean started;
    private boolean closed;
    private boolean saved;
    SpeakerEntity original;
    String photo;
    String sample;
    SampleRecorder recorder;
    int ticks;
    int message;
    boolean busy;
    boolean done;

    public EnrollmentModel(@NonNull Application application) {
        super(application);
    }

    void load(long id) {
        if (started) return;
        started = true;
        busy = true;
        Personnel.io.execute(() -> {
            try {
                SpeakerEntity person = id == 0 ? new SpeakerEntity("") :
                        AppDatabase.getInstance(getApplication()).speakers().find(id);
                if (person == null) throw new IllegalStateException();
                main.post(() -> {
                    original = person;
                    photo = person.photoPath;
                    sample = person.sampleAudioPath;
                    finishTask(0);
                });
            } catch (RuntimeException e) {
                main.post(() -> {
                    done = true;
                    finishTask(R.string.error);
                });
            }
        });
    }

    private void finishTask(int notice) {
        busy = false;
        message = notice;
        changes.setValue(0);
    }

    void selectPhoto(Uri uri) {
        if (!busy && recorder == null) runFile(null, () -> Personnel.photo(getApplication(), uri));
    }

    void clearPhoto() {
        Personnel.discard(getApplication(), photo, original.photoPath);
        photo = null;
        changes.setValue(0);
    }

    void record() {
        if (busy || recorder != null) return;
        SampleRecorder active = new SampleRecorder();
        recorder = active;
        ticks = 0;
        runFile(active, () -> active.capture(getApplication().getFilesDir(), count -> main.post(() -> {
            if (recorder == active) {
                ticks = count;
                changes.setValue(count);
            }
        })));
    }

    void cancel() {
        if (recorder == null) return;
        recorder.cancel();
        recorder = null;
        finishTask(0);
    }

    private void runFile(SampleRecorder active, Callable<File> job) {
        busy = true;
        changes.setValue(0);
        (active == null ? Personnel.io : audio).execute(() -> {
            try {
                File file = job.call();
                main.post(() -> {
                    if (closed || active != recorder) {
                        file.delete();
                        return;
                    }
                    if (active == null) {
                        Personnel.discard(getApplication(), photo, original.photoPath);
                        photo = file.getAbsolutePath();
                    } else {
                        Personnel.discard(getApplication(), sample, original.sampleAudioPath);
                        sample = file.getAbsolutePath();
                        recorder = null;
                    }
                    finishTask(0);
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (closed || recorder != active) return;
                    recorder = null;
                    finishTask(active == null ? R.string.photo_error :
                            e instanceof SampleRecorder.Silent ? R.string.silent : R.string.audio_error);
                });
            }
        });
    }

    void submit(SpeakerEntity person) {
        if (busy || done) return;
        busy = true;
        changes.setValue(0);
        Personnel.io.execute(() -> {
            try {
                boolean prepared = Personnel.persist(getApplication(), original, person);
                saved = person != null;
                main.post(() -> {
                    done = true;
                    finishTask(person == null ? R.string.deleted : prepared ? R.string.saved : R.string.pending_voice);
                });
            } catch (RuntimeException e) {
                main.post(() -> finishTask(e instanceof SQLiteConstraintException ?
                        R.string.duplicate : R.string.error));
            }
        });
    }

    @Override
    protected void onCleared() {
        closed = true;
        cancel();
        audio.shutdown();
        if (original != null) Personnel.io.execute(() -> {
            if (!saved) {
                Personnel.discard(getApplication(), photo, original.photoPath);
                Personnel.discard(getApplication(), sample, original.sampleAudioPath);
            }
        });
    }
}
