package com.amirhossein.jalaseyar.ui.speakers;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.audio.AudioRecordingService;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;
import com.amirhossein.jalaseyar.databinding.ActivityEnrollSpeakerBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.IOException;
import java.util.Objects;

public final class EnrollSpeakerActivity extends AppCompatActivity {
    private ActivityEnrollSpeakerBinding b;
    private EnrollmentModel model;
    private MediaPlayer player;
    private boolean filled;
    private boolean restoreFields;
    private boolean wasRecording;
    private final ActivityResultLauncher<String> mic = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), allowed -> {
                if (allowed) model.record();
                else toast(R.string.denied);
            });
    private final ActivityResultLauncher<String> picker = registerForActivityResult(
            new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) model.selectPhoto(uri);
            });

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityEnrollSpeakerBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        model = new ViewModelProvider(this).get(EnrollmentModel.class);
        long id = getIntent().getLongExtra("id", 0);
        restoreFields = state != null && state.getBoolean("filled");
        b.heading.setText(id == 0 ? R.string.add : R.string.edit);
        b.delete.setVisibility(id == 0 ? View.GONE : View.VISIBLE);
        b.back.setOnClickListener(v -> finish());
        b.photo.setOnClickListener(v -> picker.launch("image/*"));
        b.clearPhoto.setOnClickListener(v -> model.clearPhoto());
        b.record.setOnClickListener(v -> toggleRecord());
        b.play.setOnClickListener(v -> togglePlayback());
        b.save.setOnClickListener(v -> save());
        b.delete.setOnClickListener(v -> {
            stopPlayback();
            new MaterialAlertDialogBuilder(this)
                    .setMessage(R.string.confirm)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.delete, (dialog, which) -> model.submit(null))
                    .show();
        });
        model.load(id);
        model.changes.observe(this, ignored -> render());
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("filled", filled);
        super.onSaveInstanceState(out);
    }

    private void render() {
        if (model.message != 0) {
            if (model.message == R.string.duplicate) b.code.setError(getString(model.message));
            else toast(model.message);
            model.message = 0;
        }
        if (model.done) {
            finish();
            return;
        }
        if (!filled && model.original != null) {
            filled = true;
            if (!restoreFields) {
                b.name.setText(model.original.fullName);
                b.code.setText(model.original.personnelCode);
                b.role.setText(model.original.role);
                b.dept.setText(model.original.department);
            }
        }
        boolean recording = model.recorder != null;
        if (recording && !wasRecording) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(b.name.getWindowToken(), 0);
            b.passage.post(() -> {
                if (model.recorder != null) {
                    View card = (View) b.passage.getParent();
                    b.getRoot().smoothScrollTo(0, card.getTop() - b.voice.getHeight());
                }
            });
        }
        if (recording != wasRecording) b.record.setIconResource(recording ? R.drawable.ic_stop : R.drawable.ic_mic);
        wasRecording = recording;
        if (recording) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        for (View view : new View[]{b.photo, b.clearPhoto, b.save, b.delete, b.name, b.code, b.role, b.dept}) {
            view.setEnabled(!model.busy && filled);
        }
        if (!Objects.equals(b.avatar.getTag(), model.photo)) Personnel.avatar(b.avatar, model.photo);
        b.clearPhoto.setVisibility(model.photo == null ? View.GONE : View.VISIBLE);
        boolean hasSample = !recording && Personnel.exists(model.sample);
        b.record.setEnabled(filled && (!model.busy || recording));
        b.record.setText(recording ? R.string.cancel_record : hasSample ? R.string.again : R.string.record);
        b.play.setVisibility(hasSample ? View.VISIBLE : View.GONE);
        b.play.setEnabled(!model.busy);
        b.progress.setVisibility(recording ? View.VISIBLE : View.GONE);
        b.progress.setProgress(model.ticks);
        if (recording) {
            b.status.setText(getString(R.string.remaining, 15 - model.ticks / 10));
        } else {
            b.status.setText(hasSample ? R.string.ready : R.string.missing);
        }
    }

    private void toggleRecord() {
        if (AudioRecordingService.active() != null) {
            Toast.makeText(this, R.string.active_notice, Toast.LENGTH_LONG).show();
            return;
        }
        stopPlayback();
        if (model.recorder != null) model.cancel();
        else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            model.record();
        } else {
            mic.launch(Manifest.permission.RECORD_AUDIO);
        }
    }

    private void togglePlayback() {
        if (AudioRecordingService.active() != null) {
            Toast.makeText(this, R.string.active_notice, Toast.LENGTH_LONG).show();
            return;
        }
        if (player != null) {
            stopPlayback();
            return;
        }
        try {
            player = new MediaPlayer();
            player.setOnCompletionListener(mp -> stopPlayback());
            player.setOnErrorListener((mp, what, extra) -> {
                stopPlayback();
                toast(R.string.play_error);
                return true;
            });
            player.setDataSource(model.sample);
            player.setOnPreparedListener(mp -> {
                if (mp == player) mp.start();
            });
            player.prepareAsync();
            b.play.setIconResource(R.drawable.ic_stop);
            b.play.setText(R.string.stop);
        } catch (IOException | RuntimeException e) {
            stopPlayback();
            toast(R.string.play_error);
        }
    }

    private void stopPlayback() {
        if (player != null) {
            player.release();
            player = null;
            b.play.setIconResource(R.drawable.ic_play);
            b.play.setText(R.string.play);
        }
    }

    private String value(EditText input) {
        String text = input.getText().toString().trim();
        return text.isEmpty() ? null : text;
    }

    private void save() {
        stopPlayback();
        String name = value(b.name);
        if (name == null) {
            b.name.setError(getString(R.string.required));
            b.name.requestFocus();
            return;
        }
        SpeakerEntity person = new SpeakerEntity(name);
        person.role = value(b.role);
        person.department = value(b.dept);
        String code = value(b.code);
        person.personnelCode = code == null ? null : Personnel.normalize(code);
        person.photoPath = model.photo;
        person.sampleAudioPath = model.sample;
        model.submit(person);
    }

    private void toast(int message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopPlayback();
        model.cancel();
    }
}
