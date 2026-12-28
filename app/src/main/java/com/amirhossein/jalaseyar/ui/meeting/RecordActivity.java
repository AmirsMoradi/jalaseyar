package com.amirhossein.jalaseyar.ui.meeting;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.Formatter;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.audio.AudioRecordingService;
import com.amirhossein.jalaseyar.databinding.ActivityRecordBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class RecordActivity extends AppCompatActivity {
    private ActivityRecordBinding b;
    private String key;
    private boolean ending;
    private boolean paused;
    private long lastSecond = -1;
    private int marks = -1;

    public static void open(Context context, String token) {
        context.startActivity(new Intent(context, RecordActivity.class)
                .putExtra(AudioRecordingService.TOKEN, token)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        key = getIntent().getStringExtra(AudioRecordingService.TOKEN);
        if (key == null || !key.equals(AudioRecordingService.active())) {
            startActivity(new Intent(this, ArchiveActivity.class));
            finish();
            return;
        }
        b = ActivityRecordBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        b.back.setOnClickListener(v -> {
            if (isTaskRoot()) startActivity(new Intent(this, com.amirhossein.jalaseyar.MainActivity.class));
            finish();
        });
        b.pause.setOnClickListener(v -> send(paused ? AudioRecordingService.RESUME : AudioRecordingService.PAUSE));
        b.mark.setOnClickListener(v -> send(AudioRecordingService.MARK));
        b.end.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setMessage(R.string.end_question)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.finish_meeting, (d, w) -> {
                    ending = true;
                    b.state.setText(R.string.finishing);
                    b.end.setEnabled(false);
                    b.mark.setEnabled(false);
                    b.pause.setEnabled(false);
                    send(AudioRecordingService.STOP);
                }).show());
        AudioRecordingService.live().observe(this, this::render);
    }

    private void send(String action) {
        try {
            AudioRecordingService.send(this, key, action);
        } catch (RuntimeException error) {
            ending = false;
            b.end.setEnabled(true);
            Toast.makeText(this, R.string.error, Toast.LENGTH_LONG).show();
        }
    }

    private void render(AudioRecordingService.State s) {
        if (s == null || !key.equals(s.token)) {
            finish();
            return;
        }
        if (s.done) {
            if (s.id > 0) MeetingActivity.open(this, s.id);
            finish();
            return;
        }
        if (ending) return;
        boolean ready = s.id > 0;
        if (lastSecond < 0 || paused != s.paused || b.pause.isEnabled() != ready) {
            paused = s.paused;
            b.title.setText(s.title);
            b.heading.setText(R.string.meeting_audio);
            b.date.setText(getString(R.string.meeting_date, MeetingUi.date(this, s.startedAt)));
            b.state.setText(!ready ? R.string.starting : paused ? R.string.paused : R.string.recording);
            b.pause.setText(paused ? R.string.resume_meeting : R.string.pause_meeting);
            b.pause.setIconResource(paused ? R.drawable.ic_play : R.drawable.ic_pause);
            b.pause.setEnabled(ready);
            b.mark.setEnabled(ready && !paused);
        }
        if (marks != s.marks) {
            marks = s.marks;
            b.markers.setText(getString(R.string.mark_count, marks));
            if (marks > 0) b.markers.announceForAccessibility(b.markers.getText());
        }
        if (lastSecond != s.ms / 1000) {
            lastSecond = s.ms / 1000;
            b.timer.setText(MeetingUi.time(this, s.ms));
            b.storage.setText(getString(R.string.space_available,
                    Formatter.formatFileSize(this, getFilesDir().getUsableSpace())));
        }
        if (!paused) b.wave.push(s.peak);
    }
}
