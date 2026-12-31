package com.amirhossein.jalaseyar.ui.meeting;

import android.content.Context;
import android.content.Intent;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.view.View;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.TranscriptCheckpoint;
import com.amirhossein.jalaseyar.audio.AudioRecordingService;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.MeetingDao;
import com.amirhossein.jalaseyar.data.local.MeetingEntity;
import com.amirhossein.jalaseyar.data.local.MeetingRow;
import com.amirhossein.jalaseyar.data.local.SpeechTurn;
import com.amirhossein.jalaseyar.databinding.ActivityMeetingBinding;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.io.IOException;

public final class MeetingActivity extends AppCompatActivity {
    private ActivityMeetingBinding b;
    private MeetingEntity meeting;
    private AppDatabase db;
    private MeetingDao dao;
    private MediaPlayer player;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean started, prepared, dragging, deleting;
    private int position;
    private TurnPanel panel;
    private TranscriptPanel transcript;
    private MinutesPanel minutes;
    private SpeechTurn clip;
    private boolean waiting;

    public static void open(Context context, long id) {
        context.startActivity(new Intent(context, MeetingActivity.class).putExtra("id", id));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityMeetingBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        db = AppDatabase.getInstance(this);
        dao = db.meetings();
        if (state != null) position = state.getInt("position");
        b.back.setOnClickListener(v -> finish());
        b.rename.setOnClickListener(v -> rename());
        b.delete.setOnClickListener(v -> confirmDelete());
        b.play.setOnClickListener(v -> toggle());
        b.rewind.setOnClickListener(v -> seek(position - 10000));
        b.forward.setOnClickListener(v -> seek(position + 10000));
        b.seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) { dragging = true; }
            public void onProgressChanged(SeekBar bar, int value, boolean user) {
                if (user && meeting != null) {
                    showClock(value);
                    if (!dragging) seek(value);
                }
            }
            public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                seek(bar.getProgress());
            }
        });
        minutes = new MinutesPanel(this, b.minutes, getIntent().getLongExtra("id", -1));
        transcript = new TranscriptPanel(this, b.transcript, getIntent().getLongExtra("id", -1));
        panel = new TurnPanel(this, b.turns, getIntent().getLongExtra("id", -1));
        controls(false);
        b.rename.setEnabled(false);
        b.delete.setEnabled(false);
        dao.observe(getIntent().getLongExtra("id", -1)).observe(this, this::render);
    }

    private void render(MeetingRow row) {
        if (row == null) {
            if (!deleting) finish();
            return;
        }
        meeting = row.meeting;
        b.title.setText(meeting.title);
        b.date.setText(getString(R.string.meeting_date, MeetingUi.date(this, meeting.createdAt)));
        b.names.setText(row.names == null ? getString(R.string.no_names) : row.names);
        b.subject.setVisibility(has(meeting.subject) ? View.VISIBLE : View.GONE);
        b.location.setVisibility(has(meeting.location) ? View.VISIBLE : View.GONE);
        b.language.setVisibility(has(meeting.language) ? View.VISIBLE : View.GONE);
        b.subject.setText(getString(R.string.details_subject, meeting.subject));
        b.location.setText(getString(R.string.details_place, meeting.location));
        b.language.setText(getString(R.string.details_lang, getString(MeetingUi.language(meeting))));
        b.rename.setEnabled(!meeting.active() && !deleting);
        analysisState(panel.busy());
        boolean saved = !meeting.active() && meeting.durationMs > 0 && meeting.audioPath != null;
        panel.available(saved);
        transcript.available(saved);
        minutes.show(meeting, saved);
        b.markers.removeAllViews();
        if (MeetingUi.hasMarks(meeting)) {
            for (String value : meeting.markers.split(",")) {
                try {
                    int ms = Integer.parseInt(value);
                    if (ms < 0 || ms > meeting.durationMs) continue;
                    MaterialButton mark = new MaterialButton(this);
                    mark.setText(getString(R.string.mark_label, b.markers.getChildCount() + 1, MeetingUi.time(this, ms)));
                    mark.setIconResource(R.drawable.ic_flag);
                    mark.setEnabled(prepared);
                    mark.setOnClickListener(v -> seek(ms));
                    b.markers.addView(mark);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        b.markTitle.setVisibility(b.markers.getChildCount() > 0 ? View.VISIBLE : View.GONE);
        if ("INTERRUPTED".equals(meeting.status)) notice(R.string.recovery_note);
        showClock(position);
        prepare();
    }

    private boolean has(String text) { return text != null && !text.isEmpty(); }

    private void controls(boolean enabled) {
        panel.playback(enabled, -1);
        transcript.playback(enabled, -1);
        minutes.playback(enabled, -1);
        b.play.setEnabled(enabled);
        b.forward.setEnabled(enabled);
        b.rewind.setEnabled(enabled);
        b.seek.setEnabled(enabled);
        for (int i = 0; i < b.markers.getChildCount(); i++) b.markers.getChildAt(i).setEnabled(enabled);
    }

    private void notice(int message) {
        b.notice.setVisibility(View.VISIBLE);
        b.notice.setText(message);
    }

    private void prepare() {
        if (!started || player != null || meeting == null || deleting || meeting.active()) return;
        if (meeting.audioPath == null || !new File(meeting.audioPath).isFile()) {
            notice(R.string.audio_unavailable);
            return;
        }
        try {
            player = new MediaPlayer();
            player.setOnPreparedListener(mp -> {
                if (mp != player) return;
                prepared = true;
                b.seek.setMax(mp.getDuration());
                controls(true);
                seek(position);
            });
            player.setOnSeekCompleteListener(mp -> {
                if (mp != player || !waiting || clip == null) return;
                waiting = false;
                toggle();
            });
            player.setOnCompletionListener(mp -> {
                if (mp == player) {
                    main.removeCallbacks(tick);
                    b.play.setText(R.string.play_meeting);
                    seek(0);
                }
            });
            player.setOnErrorListener((mp, what, extra) -> {
                if (mp == player) {
                    release();
                    notice(R.string.audio_unavailable);
                }
                return true;
            });
            player.setDataSource(meeting.audioPath);
            player.prepareAsync();
        } catch (IOException | RuntimeException e) {
            release();
            notice(R.string.audio_unavailable);
        }
    }

    void analysisState(boolean busy) {
        b.delete.setEnabled(!busy && !deleting && meeting != null && !meeting.active());
    }

    private void endClip() {
        waiting = false;
        clip = null;
        panel.playback(prepared, -1);
        transcript.playback(prepared, -1);
        minutes.playback(prepared, -1);
    }

    void playTurn(SpeechTurn turn) {
        if (!prepared) return;
        if (AudioRecordingService.active() != null) {
            toast(R.string.playing_not_allowed);
            return;
        }
        boolean same = clip != null && clip.startMs == turn.startMs;
        if (player.isPlaying()) toggle();
        else endClip();
        if (same) return;
        seek(turn.startMs);
        clip = turn;
        waiting = true;
        panel.playback(true, turn.startMs);
        transcript.playback(true, turn.startMs);
        minutes.playback(true, turn.startMs);
    }

    private void toggle() {
        if (!prepared) return;
        if (AudioRecordingService.active() != null) {
            toast(R.string.playing_not_allowed);
            return;
        }
        if (waiting) endClip();
        if (player.isPlaying()) {
            endClip();
            player.pause();
            main.removeCallbacks(tick);
            b.play.setText(R.string.play_meeting);
        } else {
            player.start();
            b.play.setText(R.string.pause_playback);
            main.post(tick);
        }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!prepared || !player.isPlaying()) return;
            if (!dragging) {
                position = player.getCurrentPosition();
                if (clip != null && position >= clip.endMs) {
                    toggle();
                    b.seek.setProgress(position);
                    showClock(position);
                    return;
                }
                b.seek.setProgress(position);
                showClock(position);
            }
            main.postDelayed(this, clip == null ? 250 : 35);
        }
    };

    private void seek(int ms) {
        if (!prepared) return;
        if (clip != null) endClip();
        position = Math.max(0, Math.min(ms, b.seek.getMax()));
        player.seekTo(position, MediaPlayer.SEEK_CLOSEST);
        b.seek.setProgress(position);
        showClock(position);
    }

    private void showClock(int ms) {
        b.clock.setText(getString(R.string.player_time, MeetingUi.time(this, ms), MeetingUi.time(this, meeting.durationMs)));
    }

    private void rename() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(R.string.mtitle);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        input.setText(meeting.title);
        input.selectAll();
        AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle(R.string.rename_meeting)
                .setView(input).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String title = input.getText().toString().trim();
            if (title.isEmpty()) {
                input.setError(getString(R.string.title_required));
                return;
            }
            dialog.dismiss();
            long id = meeting.id;
            db.getTransactionExecutor().execute(() -> {
                try {
                    if (dao.rename(id, title) != 1) runOnUiThread(() -> toast(R.string.error));
                } catch (RuntimeException e) {
                    runOnUiThread(() -> toast(R.string.error));
                }
            });
        });
    }

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(this).setTitle(R.string.delete_meeting)
                .setMessage(R.string.delete_confirm).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete_meeting, (d, i) -> remove()).show();
    }

    private void remove() {
        deleting = true;
        release();
        b.delete.setEnabled(false);
        b.rename.setEnabled(false);
        MeetingEntity target = meeting;
        db.getTransactionExecutor().execute(() -> {
            try {
                File audio = target.audioPath == null ? null : new File(target.audioPath);
                if (audio != null && audio.exists() && (!getFilesDir().equals(audio.getParentFile())
                        || !audio.getName().startsWith("meeting_") || !audio.delete())) throw new IOException();
                if (dao.delete(target) != 1) throw new IOException();
                TranscriptCheckpoint.clear(getNoBackupFilesDir(), target.id);
                runOnUiThread(() -> {
                    toast(R.string.removed_meeting);
                    finish();
                });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> {
                    deleting = false;
                    b.delete.setEnabled(true);
                    b.rename.setEnabled(true);
                    toast(R.string.removed_file_error);
                    prepare();
                });
            }
        });
    }

    private void toast(int res) { Toast.makeText(this, res, Toast.LENGTH_SHORT).show(); }

    private void release() {
        main.removeCallbacks(tick);
        prepared = false;
        endClip();
        controls(false);
        if (player != null) {
            player.release();
            player = null;
        }
        b.play.setText(R.string.play_meeting);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("position", position);
        super.onSaveInstanceState(out);
    }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        prepare();
    }

    @Override protected void onStop() {
        started = false;
        release();
        super.onStop();
    }
}
