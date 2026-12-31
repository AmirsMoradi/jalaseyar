package com.amirhossein.jalaseyar.ui.meeting;

import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.ViewModelProvider;

import com.amirhossein.jalaseyar.BuildConfig;
import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.Transcript;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;
import com.amirhossein.jalaseyar.data.local.SpeechTurn;
import com.amirhossein.jalaseyar.data.local.TranscriptLine;
import com.amirhossein.jalaseyar.databinding.PanelTranscriptBinding;
import com.amirhossein.jalaseyar.databinding.RowTranscriptBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class TranscriptPanel {
    private static final int PAGE = 6;
    private final MeetingActivity host;
    private final PanelTranscriptBinding b;
    private final TurnModel model;
    private final Map<Long, String> people = new LinkedHashMap<>();
    private List<TranscriptLine> lines = Collections.emptyList();
    private List<SpeechTurn> turns = Collections.emptyList();
    private final List<TranscriptLine> filtered = new ArrayList<>();
    private final List<RowTranscriptBinding> rows = new ArrayList<>();
    private boolean loaded, enabled;
    private int playing = -1;
    private final long meetingId;

    TranscriptPanel(MeetingActivity host, PanelTranscriptBinding b, long id) {
        this.host = host;
        this.b = b;
        model = new ViewModelProvider(host).get(TurnModel.class);
        meetingId = id;
        model.connect(id);
        b.asrMode.setOnClickListener(v -> AsrMode.choose(host, id, mode -> status()));
        available(false);
        b.asrAnalyze.setOnClickListener(v -> {
            if (model.busy()) model.cancel();
            else if (lines.isEmpty()) model.start(id, true);
            else new MaterialAlertDialogBuilder(host).setTitle(R.string.asr_redo)
                    .setMessage(R.string.asr_confirm).setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.asr_redo, (d, i) -> model.start(id, true)).show();
        });
        b.search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                model.transcriptPage = 0;
                filter();
            }
        });
        b.asrPrevious.setOnClickListener(v -> page(-1));
        b.asrNext.setOnClickListener(v -> page(1));
        model.dao.watchAttendees(id).observe(host, data -> {
            people.clear();
            for (SpeakerEntity person : data) {
                String code = person.personnelCode == null ? "#" + person.id : person.personnelCode;
                people.put(person.id, person.fullName + " · " + code);
            }
            filter();
        });
        model.dao.turns(id).observe(host, data -> {
            turns = data;
            filter();
        });
        model.dao.lines(id).observe(host, data -> {
            loaded = true;
            lines = data;
            filter();
        });
        model.progress.observe(host, value -> {
            if (model.busy()) status();
            else page(0);
        });
    }

    void available(boolean show) {
        b.getRoot().setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void status() {
        boolean active = model.busy() && model.writing;
        AsrMode mode = AsrMode.selected(host, meetingId);
        b.asrMode.setText(host.getString(R.string.mode_selected, host.getString(mode.label)));
        b.asrMode.setEnabled(!model.busy());
        b.asrMode.setVisibility(BuildConfig.BUNDLED_ASR ? View.VISIBLE : View.GONE);
        b.asrProgress.setVisibility(active ? View.VISIBLE : View.GONE);
        b.asrAnalyze.setEnabled(loaded && BuildConfig.BUNDLED_ASR && (!model.busy() || active));
        b.asrAnalyze.setText(active ? R.string.cancel : lines.isEmpty() ? R.string.asr_start : R.string.asr_redo);
        if (active) {
            int value = model.progress.getValue();
            b.asrProgress.setProgress(value);
            String step = host.getString(value < 20 ? R.string.asr_wait : R.string.asr_work, value);
            if (model.windows > 0) {
                step += "\n" + host.getString(R.string.asr_chunks, model.completed, model.windows);
                if (model.remainingMs > 0) step += "\n" + host.getString(R.string.asr_eta,
                        MeetingUi.time(host, model.remainingMs));
            } else if (value == 20) step = host.getString(R.string.minutes_loading);
            String instructions = step + "\n" + host.getString(R.string.asr_stay);
            b.asrHint.setText(instructions);
        } else {
            String hint = host.getString(lines.isEmpty() ? R.string.asr_intro : R.string.asr_tip);
            if (mode == AsrMode.DRAFT) hint = host.getString(R.string.mode_warning) + "\n" + hint;
            if (!BuildConfig.BUNDLED_ASR) hint = host.getString(R.string.asr_missing);
            if (model.writing && model.message != 0) {
                String result = host.getString(model.message);
                if (model.message == R.string.asr_saved && model.elapsedMs > 0) {
                    result += "\n" + host.getString(R.string.asr_elapsed, MeetingUi.time(host, model.elapsedMs));
                }
                hint = result + "\n" + hint;
            }
            b.asrHint.setText(hint);
        }
        for (RowTranscriptBinding row : rows) {
            row.edit.setEnabled(!model.busy());
            row.speaker.setEnabled(!model.busy() && !people.isEmpty());
        }
    }

    private String name(Long id) {
        return people.getOrDefault(id, host.getString(R.string.turn_unknown));
    }

    private void filter() {
        String query = Transcript.key(b.search.getText().toString());
        filtered.clear();
        for (TranscriptLine line : lines) {
            if (query.isEmpty() || Transcript.key(line.text).contains(query)
                    || Transcript.key(name(Transcript.speaker(line, turns))).contains(query)) filtered.add(line);
        }
        b.search.setVisibility(lines.isEmpty() ? View.GONE : View.VISIBLE);
        b.count.setVisibility(lines.isEmpty() ? View.GONE : View.VISIBLE);
        b.count.setText(host.getString(R.string.asr_count, filtered.size(), lines.size()));
        page(0);
    }

    private void page(int delta) {
        int count = Math.max(1, (filtered.size() + PAGE - 1) / PAGE);
        int page = Math.max(0, Math.min(count - 1, model.transcriptPage + delta));
        model.transcriptPage = page;
        b.asrPages.setVisibility(count > 1 ? View.VISIBLE : View.GONE);
        b.asrPrevious.setEnabled(page > 0);
        b.asrNext.setEnabled(page + 1 < count);
        b.asrPage.setText(host.getString(R.string.turn_page, page + 1, count));
        b.asrRows.removeAllViews();
        rows.clear();
        for (int i = page * PAGE; i < Math.min(filtered.size(), (page + 1) * PAGE); i++) {
            TranscriptLine line = filtered.get(i);
            RowTranscriptBinding row = RowTranscriptBinding.inflate(host.getLayoutInflater(), b.asrRows, false);
            Long speaker = Transcript.speaker(line, turns);
            String label = name(speaker);
            row.speaker.setText(line.manualSpeaker ? host.getString(R.string.turn_manual, label) : label);
            row.speaker.setOnClickListener(v -> choose(line));
            row.time.setText(MeetingUi.time(host, line.startMs));
            row.words.setText(line.text);
            row.words.setOnClickListener(v -> host.playTurn(new SpeechTurn(line.meetingId, line.startMs,
                    line.endMs, speaker)));
            row.edit.setOnClickListener(v -> edit(line));
            rows.add(row);
            b.asrRows.addView(row.getRoot());
        }
        playback(enabled, playing);
        status();
        if (delta != 0) b.count.post(() -> b.count.requestRectangleOnScreen(
                new android.graphics.Rect(0, 0, b.count.getWidth(), b.count.getHeight())));
    }

    void playback(boolean enabled, int start) {
        playing = start;
        this.enabled = enabled;
        for (int i = 0; i < rows.size(); i++) {
            RowTranscriptBinding row = rows.get(i);
            boolean active = start == filtered.get(model.transcriptPage * PAGE + i).startMs;
            row.words.setEnabled(enabled);
            row.words.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    active ? R.drawable.ic_pause : R.drawable.ic_turn_play, 0, 0, 0);
        }
    }

    private void edit(TranscriptLine line) {
        EditText text = new EditText(host);
        text.setMinLines(3);
        text.setMaxLines(10);
        text.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8000)});
        text.setText(line.text);
        AlertDialog dialog = new MaterialAlertDialogBuilder(host).setTitle(R.string.asr_edit)
                .setView(text).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = text.getText().toString().trim();
            if (value.isEmpty()) {
                text.setError(host.getString(R.string.asr_edit));
                return;
            }
            model.edit(line, value, null, false);
            dialog.dismiss();
        });
    }

    private void choose(TranscriptLine line) {
        List<Long> ids = new ArrayList<>(people.keySet());
        ids.add(null);
        String[] labels = new String[ids.size() + 1];
        labels[0] = host.getString(R.string.asr_auto);
        for (int i = 0; i < ids.size(); i++) labels[i + 1] = name(ids.get(i));
        int selected = line.manualSpeaker ? ids.indexOf(line.speakerId) + 1 : 0;
        new MaterialAlertDialogBuilder(host).setTitle(R.string.turn_label)
                .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                    model.edit(line, null, index == 0 ? null : ids.get(index - 1), index != 0);
                    dialog.dismiss();
                }).setNegativeButton(R.string.cancel, null).show();
    }
}
