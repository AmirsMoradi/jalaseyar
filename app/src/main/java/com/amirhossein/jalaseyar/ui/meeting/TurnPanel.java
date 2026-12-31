package com.amirhossein.jalaseyar.ui.meeting;

import android.view.View;

import androidx.lifecycle.ViewModelProvider;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.VoiceMatch;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;
import com.amirhossein.jalaseyar.data.local.SpeechTurn;
import com.amirhossein.jalaseyar.databinding.PanelTurnsBinding;
import com.amirhossein.jalaseyar.databinding.RowShareBinding;
import com.amirhossein.jalaseyar.databinding.RowTurnBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class TurnPanel {
    private static final int PAGE = 8;
    private final MeetingActivity host;
    private final PanelTurnsBinding b;
    private final TurnModel model;
    private final Map<Long, String> names = new LinkedHashMap<>();
    private final List<RowTurnBinding> rows = new ArrayList<>();
    private List<SpeechTurn> turns = Collections.emptyList();
    private boolean ready, enabled, loaded, hasProfiles;
    private int playing = -1;

    TurnPanel(MeetingActivity host, PanelTurnsBinding b, long id) {
        this.host = host;
        this.b = b;
        model = new ViewModelProvider(host).get(TurnModel.class);
        b.getRoot().setVisibility(View.GONE);
        b.analyze.setOnClickListener(v -> {
            if (model.busy()) model.cancel();
            else if (turns.isEmpty()) model.start(id, false);
            else new MaterialAlertDialogBuilder(host).setTitle(R.string.turn_repeat)
                    .setMessage(R.string.turn_replace).setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.turn_repeat, (dialog, button) -> model.start(id, false)).show();
        });
        b.previous.setOnClickListener(v -> page(-1));
        b.next.setOnClickListener(v -> page(1));
        model.dao.watchAttendees(id).observe(host, people -> {
            names.clear();
            hasProfiles = false;
            for (SpeakerEntity person : people) {
                String code = person.personnelCode == null ? "#" + person.id : person.personnelCode;
                names.put(person.id, person.fullName + " · " + code);
                hasProfiles |= VoiceMatch.valid(person.voiceEmbedding);
            }
            ready = true;
            refresh();
        });
        model.dao.turns(id).observe(host, data -> {
            turns = data;
            loaded = true;
            refresh();
        });
        model.progress.observe(host, value -> {
            host.analysisState(model.busy());
            if (!model.busy()) refresh();
            else status();
        });
    }

    boolean busy() { return model.busy(); }

    void available(boolean show) {
        b.getRoot().setVisibility(show ? View.VISIBLE : View.GONE);
    }

    void playback(boolean enabled, int start) {
        this.enabled = enabled;
        playing = start;
        for (int i = 0; i < rows.size(); i++) {
            RowTurnBinding row = rows.get(i);
            boolean active = start == turns.get(model.page * PAGE + i).startMs;
            row.play.setEnabled(enabled);
            row.play.setImageResource(active ? R.drawable.ic_pause : R.drawable.ic_turn_play);
            row.play.setContentDescription(host.getString(active ? R.string.pause_playback : R.string.turn_play));
        }
    }

    private void status() {
        boolean busy = model.busy() && !model.writing && !model.reporting;
        b.analyze.setEnabled(ready && loaded && (!model.busy() || busy));
        b.analyze.setText(busy ? R.string.cancel : turns.isEmpty() ? R.string.turn_start : R.string.turn_repeat);
        b.progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        b.getRoot().setKeepScreenOn(busy);
        if (busy) {
            b.progress.setProgress(model.progress.getValue());
            b.hint.setText(host.getString(R.string.turn_progress, model.progress.getValue()));
        } else {
            String hint = host.getString(hasProfiles ? R.string.turn_help : R.string.turn_none);
            b.hint.setText(model.message == 0 || model.writing || model.reporting ? hint : host.getString(model.message) + "\n" + hint);
        }
        for (RowTurnBinding row : rows) row.edit.setEnabled(!model.busy() && !names.isEmpty());
    }

    private String label(Long id) {
        return names.getOrDefault(id, host.getString(R.string.turn_unknown));
    }

    private void refresh() {
        b.amounts.removeAllViews();
        b.share.setVisibility(turns.isEmpty() ? View.GONE : View.VISIBLE);
        b.timeline.setVisibility(turns.isEmpty() ? View.GONE : View.VISIBLE);
        b.timeline.setText(host.getString(R.string.turn_timeline, turns.size()));
        Map<Long, Integer> totals = new LinkedHashMap<>();
        for (Long id : names.keySet()) totals.put(id, 0);
        int total = 0;
        for (SpeechTurn turn : turns) {
            int length = turn.endMs - turn.startMs;
            Long key = names.containsKey(turn.speakerId) ? turn.speakerId : null;
            totals.merge(key, length, Integer::sum);
            total += length;
        }
        if (total > 0) {
            b.share.setText(host.getString(R.string.turn_share, time(total)));
            for (Map.Entry<Long, Integer> entry : totals.entrySet()) {
                RowShareBinding row = RowShareBinding.inflate(host.getLayoutInflater(), b.amounts, false);
                row.name.setText(label(entry.getKey()));
                double ratio = entry.getValue() / (double) total;
                row.duration.setText(host.getString(R.string.turn_amount, time(entry.getValue()), ratio * 100));
                row.bar.setIndicatorColor(host.getColor(entry.getKey() == null ? R.color.warm : R.color.brand));
                row.bar.setProgress((int) Math.round(ratio * 1000));
                b.amounts.addView(row.getRoot());
            }
        }
        page(0);
    }

    private String time(int ms) {
        return MeetingUi.time(host, ms) + String.format(MeetingUi.locale(host), ".%03d", ms % 1000);
    }

    private void page(int delta) {
        int count = Math.max(1, (turns.size() + PAGE - 1) / PAGE);
        model.page = Math.max(0, Math.min(count - 1, model.page + delta));
        b.pages.setVisibility(count > 1 ? View.VISIBLE : View.GONE);
        b.previous.setEnabled(model.page > 0);
        b.next.setEnabled(model.page + 1 < count);
        b.page.setText(host.getString(R.string.turn_page, model.page + 1, count));
        b.rows.removeAllViews();
        rows.clear();
        int first = model.page * PAGE;
        for (int i = first; i < Math.min(first + PAGE, turns.size()); i++) {
            SpeechTurn turn = turns.get(i);
            RowTurnBinding row = RowTurnBinding.inflate(host.getLayoutInflater(), b.rows, false);
            String name = label(turn.speakerId);
            row.person.setText(turn.manual ? host.getString(R.string.turn_manual, name) : name);
            row.person.setTextColor(host.getColor(turn.speakerId == null ? R.color.warm : R.color.ink));
            row.time.setText(String.format(MeetingUi.locale(host), "%s – %s", time(turn.startMs), time(turn.endMs)));
            row.play.setOnClickListener(v -> host.playTurn(turn));
            row.edit.setOnClickListener(v -> edit(turn));
            rows.add(row);
            b.rows.addView(row.getRoot());
        }
        playback(enabled, playing);
        status();
        if (delta != 0) b.timeline.post(() -> b.timeline.requestRectangleOnScreen(
                new android.graphics.Rect(0, 0, b.timeline.getWidth(), b.timeline.getHeight())));
    }

    private void edit(SpeechTurn turn) {
        List<Long> ids = new ArrayList<>(names.keySet());
        ids.add(null);
        String[] labels = new String[ids.size()];
        for (int i = 0; i < ids.size(); i++) labels[i] = label(ids.get(i));
        new MaterialAlertDialogBuilder(host).setTitle(R.string.turn_label)
                .setSingleChoiceItems(labels, ids.indexOf(turn.speakerId), (dialog, which) -> {
                    Long id = ids.get(which);
                    if (!Objects.equals(id, turn.speakerId)) model.assign(turn, id);
                    dialog.dismiss();
                }).setNegativeButton(R.string.cancel, null).show();
    }
}
