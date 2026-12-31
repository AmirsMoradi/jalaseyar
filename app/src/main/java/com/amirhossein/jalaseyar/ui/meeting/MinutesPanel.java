package com.amirhossein.jalaseyar.ui.meeting;

import android.content.Intent;
import android.view.View;
import android.widget.LinearLayout;

import androidx.lifecycle.ViewModelProvider;

import com.amirhossein.jalaseyar.BuildConfig;
import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.Minutes;
import com.amirhossein.jalaseyar.data.local.MeetingEntity;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;
import com.amirhossein.jalaseyar.data.local.SpeechTurn;
import com.amirhossein.jalaseyar.data.local.TranscriptLine;
import com.amirhossein.jalaseyar.databinding.PanelMinutesBinding;
import com.amirhossein.jalaseyar.databinding.RowMinutesBinding;
import com.amirhossein.jalaseyar.databinding.SectionMinutesBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class MinutesPanel {
    static final int[] HEADINGS = {R.string.minutes_summary, R.string.minutes_decisions,
            R.string.minutes_tasks, R.string.minutes_issues, R.string.minutes_marks};
    private final MeetingActivity host;
    private final PanelMinutesBinding b;
    private final TurnModel model;
    private final Map<Long, String> names = new HashMap<>();
    private final Map<RowMinutesBinding, Integer> rows = new HashMap<>();
    private List<SpeechTurn> turns = Collections.emptyList();
    private List<TranscriptLine> lines = Collections.emptyList();
    private MeetingEntity meeting;
    private ReportData report;
    private boolean expanded, enabled, stale, invalid;
    private int playing = -1;

    MinutesPanel(MeetingActivity host, PanelMinutesBinding b, long id) {
        this.host = host;
        this.b = b;
        model = new ViewModelProvider(host).get(TurnModel.class);
        b.getRoot().setVisibility(View.GONE);
        b.editReport.setOnClickListener(v -> host.startActivity(
                new Intent(host, ReportActivity.class).putExtra("id", id)));
        b.expand.setOnClickListener(v -> {
            expanded = !expanded;
            display();
        });
        b.draft.setOnClickListener(v -> {
            if (model.busy()) model.cancel();
            else if (report == null) model.report(id);
            else new MaterialAlertDialogBuilder(host).setTitle(R.string.minutes_redo)
                    .setMessage(R.string.minutes_confirm).setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.minutes_redo, (d, i) -> model.report(id)).show();
        });
        model.dao.watchAttendees(id).observe(host, people -> {
            names.clear();
            for (SpeakerEntity person : people) names.put(person.id, person.fullName);
            check();
        });
        model.dao.turns(id).observe(host, data -> {
            turns = data;
            check();
        });
        model.dao.lines(id).observe(host, data -> {
            lines = data;
            check();
        });
        model.progress.observe(host, value -> status());
    }

    void show(MeetingEntity data, boolean saved) {
        boolean changed = meeting == null || !Objects.equals(meeting.summaryReport, data.summaryReport);
        expanded = expanded || (meeting != null && changed);
        meeting = data;
        b.getRoot().setVisibility(saved ? View.VISIBLE : View.GONE);
        if (changed) {
            report = null;
            invalid = false;
            if (data.summaryReport != null) {
                try {
                    report = new ReportData(data.summaryReport);
                } catch (JSONException e) {
                    invalid = true;
                }
            }
            display();
        }
        check();
    }

    private void check() {
        stale = report != null && !report.signature.equals(
                new Minutes(lines, turns, names, meeting.markers, meeting.language).signature());
        status();
    }

    private void status() {
        boolean active = model.busy() && model.reporting;
        b.getRoot().setKeepScreenOn(active);
        b.minutesProgress.setVisibility(active ? View.VISIBLE : View.GONE);
        b.editReport.setEnabled(!model.busy() && !invalid);
        b.editReport.setText(report == null ? R.string.paper_create : R.string.paper_edit);
        b.draft.setEnabled(active || (!model.busy() && !lines.isEmpty() && BuildConfig.BUNDLED_MINUTES));
        b.draft.setText(active ? R.string.cancel : report == null ? R.string.minutes_start : R.string.minutes_redo);
        b.minutesHint.setTextColor(host.getColor(stale || invalid ? R.color.warm : R.color.muted));
        if (active) {
            int value = model.progress.getValue();
            b.minutesProgress.setProgress(value);
            b.minutesHint.setText(value < 20 ? host.getString(R.string.minutes_loading)
                    : host.getString(R.string.minutes_progress, value));
            return;
        }
        int hint = !BuildConfig.BUNDLED_MINUTES ? R.string.minutes_missing :
                invalid ? R.string.minutes_failed : stale ? R.string.minutes_stale :
                report != null ? (report.edited ? R.string.paper_edited : R.string.minutes_notice) :
                lines.isEmpty() ? R.string.minutes_first : R.string.minutes_hint;
        String message = host.getString(hint);
        if (model.reporting && model.message != 0 && model.message != R.string.minutes_saved) {
            message = host.getString(model.message) + "\n" + message;
        }
        b.minutesHint.setText(message);
    }

    private void display() {
        rows.clear();
        b.sections.removeAllViews();
        b.expand.setVisibility(report == null ? View.GONE : View.VISIBLE);
        b.expand.setText(expanded ? R.string.minutes_close : R.string.minutes_open);
        if (report == null || !expanded) return;
        for (int i = 0; i < HEADINGS.length; i++) {
            SectionMinutesBinding section = SectionMinutesBinding.inflate(host.getLayoutInflater(), b.sections, false);
            section.heading.setText(report.edited && i == Minutes.MARKED ? R.string.paper_marks : HEADINGS[i]);
            List<Minutes.Entry> entries = new ArrayList<>();
            for (Minutes.Entry item : report.entries) if (item.type == i) entries.add(item);
            section.empty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
            section.more.setOnClickListener(v -> append(section, entries));
            append(section, entries);
            b.sections.addView(section.getRoot());
        }
    }

    private void append(SectionMinutesBinding section, List<Minutes.Entry> entries) {
        LinearLayout list = section.items;
        int first = list.getChildCount();
        for (int i = first; i < Math.min(first + 5, entries.size()); i++) {
            Minutes.Entry entry = entries.get(i);
            RowMinutesBinding row = RowMinutesBinding.inflate(host.getLayoutInflater(), list, false);
            row.content.setText(entry.text);
            row.assignment.setVisibility(entry.type == Minutes.TASK ? View.VISIBLE : View.GONE);
            String unknown = host.getString(R.string.minutes_unknown);
            row.assignment.setText(host.getString(R.string.minutes_assignment,
                    entry.owner.isEmpty() ? unknown : entry.owner, entry.due.isEmpty() ? unknown : entry.due));
            row.listen.setOnClickListener(v -> host.playTurn(new SpeechTurn(meeting.id, entry.start, entry.end, null)));
            if (entry.start < 0) row.listen.setVisibility(View.GONE);
            else rows.put(row, entry.start);
            list.addView(row.getRoot());
        }
        section.more.setVisibility(list.getChildCount() < entries.size() ? View.VISIBLE : View.GONE);
        playback(enabled, playing);
    }

    void playback(boolean enabled, int start) {
        this.enabled = enabled;
        playing = start;
        for (Map.Entry<RowMinutesBinding, Integer> item : rows.entrySet()) {
            RowMinutesBinding row = item.getKey();
            row.listen.setEnabled(enabled);
            row.listen.setText(start == item.getValue() ? host.getString(R.string.pause_playback)
                    : host.getString(R.string.minutes_listen, MeetingUi.time(host, item.getValue())));
        }
    }
}
