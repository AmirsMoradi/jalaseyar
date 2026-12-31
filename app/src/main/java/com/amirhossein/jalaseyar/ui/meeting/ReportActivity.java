package com.amirhossein.jalaseyar.ui.meeting;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.Minutes;
import com.amirhossein.jalaseyar.databinding.ActivityReportBinding;
import com.amirhossein.jalaseyar.databinding.DialogEntryBinding;
import com.amirhossein.jalaseyar.databinding.RowMinutesBinding;
import com.amirhossein.jalaseyar.databinding.SectionMinutesBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class ReportActivity extends AppCompatActivity {
    private ActivityReportBinding b;
    private ReportModel model;
    private ReportData report;
    private DialogEntryBinding pending;
    private int pendingType, pendingIndex;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityReportBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        model = new ViewModelProvider(this).get(ReportModel.class);
        model.load(getIntent().getLongExtra("id", -1));
        b.back.setOnClickListener(v -> leave());
        b.save.setOnClickListener(v -> save(false));
        b.preview.setOnClickListener(v -> save(true));
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                leave();
            }
        });
        model.state.observe(this, status -> {
            boolean busy = status == ReportModel.BUSY;
            b.progress.setVisibility(busy ? View.VISIBLE : View.INVISIBLE);
            b.scroll.setVisibility(busy ? View.INVISIBLE : View.VISIBLE);
            b.preview.setEnabled(!busy);
            b.save.setEnabled(!busy);
            if (busy) return;
            if (model.report == null) {
                toast(R.string.error);
                finish();
                return;
            }
            if (report == null) {
                report = model.report;
                b.title.setText(model.meeting.title);
                if (state == null || !state.getBoolean("fields")) {
                    b.organization.setText(report.organization);
                    b.reference.setText(report.reference);
                    b.chair.setText(report.chair);
                    b.secretary.setText(report.secretary);
                }
                render();
                if (state != null && state.containsKey("type")) {
                    int index = state.getInt("index");
                    if (index < 0 || index < report.entries.size()) {
                        edit(state.getInt("type"), index < 0 ? null : report.entries.get(index));
                        pending.content.setText(state.getString("text"));
                        pending.owner.setText(state.getString("owner"));
                        pending.due.setText(state.getString("due"));
                    }
                }
            }
            boolean stale = !model.source.equals(report.signature);
            b.hint.setText(stale ? R.string.paper_stale : R.string.paper_intro);
            b.hint.setTextColor(getColor(stale ? R.color.warm : R.color.muted));
            if (status == ReportModel.READY) return;
            model.state.setValue(ReportModel.READY);
            if (status == ReportModel.PREVIEW) {
                startActivity(new Intent(this, PdfPreviewActivity.class).putExtra("file", model.pdf.getName()));
            } else {
                toast(status);
                if (status == R.string.minutes_saved) finish();
            }
        });
    }

    private void toast(int message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private static String text(TextView view) {
        return view.getText().toString().trim();
    }

    private boolean dirty() {
        return model.changed || !report.organization.equals(text(b.organization))
                || !report.reference.equals(text(b.reference)) || !report.chair.equals(text(b.chair))
                || !report.secretary.equals(text(b.secretary));
    }

    private void leave() {
        if (model.state.getValue() == ReportModel.BUSY) return;
        if (report == null || !dirty()) {
            finish();
            return;
        }
        new MaterialAlertDialogBuilder(this).setTitle(R.string.paper_discard)
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.paper_leave, (d, i) -> finish())
                .setPositiveButton(R.string.save, (d, i) -> save(false)).show();
    }

    private void save(boolean preview) {
        if (report.entries.isEmpty()) {
            toast(R.string.paper_empty);
            return;
        }
        model.changed = dirty();
        report.organization = text(b.organization);
        report.reference = text(b.reference);
        report.chair = text(b.chair);
        report.secretary = text(b.secretary);
        model.save(preview, model.changed);
    }

    private static int heading(int type) {
        return type == Minutes.MARKED ? R.string.paper_marks : MinutesPanel.HEADINGS[type];
    }

    private void render() {
        b.sections.removeAllViews();
        for (int type = 0; type < MinutesPanel.HEADINGS.length; type++) {
            SectionMinutesBinding section = SectionMinutesBinding.inflate(getLayoutInflater(), b.sections, false);
            section.heading.setText(heading(type));
            section.empty.setVisibility(View.GONE);
            section.more.setText(R.string.paper_add);
            int group = type;
            section.more.setOnClickListener(v -> edit(group, null));
            for (Minutes.Entry item : report.entries) {
                if (item.type != type) continue;
                RowMinutesBinding row = RowMinutesBinding.inflate(getLayoutInflater(), section.items, false);
                row.content.setText(item.text);
                row.content.setTextIsSelectable(false);
                row.assignment.setVisibility(type == Minutes.TASK ? View.VISIBLE : View.GONE);
                String unknown = getString(R.string.minutes_unknown);
                row.assignment.setText(getString(R.string.minutes_assignment,
                        item.owner.isEmpty() ? unknown : item.owner, item.due.isEmpty() ? unknown : item.due));
                row.listen.setText(R.string.paper_modify);
                View.OnClickListener open = v -> edit(group, item);
                row.getRoot().setOnClickListener(open);
                row.content.setOnClickListener(open);
                row.listen.setOnClickListener(open);
                section.items.addView(row.getRoot());
            }
            b.sections.addView(section.getRoot());
        }
    }

    private void edit(int type, Minutes.Entry old) {
        DialogEntryBinding form = DialogEntryBinding.inflate(getLayoutInflater());
        pending = form;
        pendingType = type;
        pendingIndex = report.entries.indexOf(old);
        form.assignment.setVisibility(type == Minutes.TASK ? View.VISIBLE : View.GONE);
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this)
                .setTitle(heading(type)).setView(form.getRoot())
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.save, null);
        if (old != null) {
            form.content.setText(old.text);
            form.owner.setText(old.owner);
            form.due.setText(old.due);
            builder.setNeutralButton(R.string.paper_remove, null);
        }
        AlertDialog dialog = builder.create();
        dialog.setOnDismissListener(d -> pending = null);
        dialog.show();
        if (old != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                new MaterialAlertDialogBuilder(this).setMessage(R.string.paper_confirm)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.paper_remove, (d, i) -> {
                            report.entries.remove(old);
                            model.changed = true;
                            dialog.dismiss();
                            render();
                        }).show());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = text(form.content);
            if (value.isEmpty()) {
                form.content.setError(getString(R.string.paper_required));
                return;
            }
            Minutes.Entry item = new Minutes.Entry(type, old == null ? -1 : old.start, old == null ? -1 : old.end,
                    value, text(form.owner), text(form.due));
            if (old == null) report.entries.add(item);
            else report.entries.set(report.entries.indexOf(old), item);
            model.changed = true;
            dialog.dismiss();
            render();
        });
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("fields", report != null);
        if (pending != null) {
            out.putInt("type", pendingType);
            out.putInt("index", pendingIndex);
            out.putString("text", pending.content.getText().toString());
            out.putString("owner", pending.owner.getText().toString());
            out.putString("due", pending.due.getText().toString());
        }
        super.onSaveInstanceState(out);
    }
}
