package com.amirhossein.jalaseyar.ui.meeting;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.audio.AudioRecordingService;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.MeetingEntity;
import com.amirhossein.jalaseyar.data.local.MeetingRow;
import com.amirhossein.jalaseyar.databinding.ActivityArchiveBinding;
import com.amirhossein.jalaseyar.databinding.RowMeetingBinding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public final class ArchiveActivity extends AppCompatActivity {
    private ActivityArchiveBinding b;
    private List<MeetingRow> rows = Collections.emptyList();
    private final ArchiveAdapter adapter = new ArchiveAdapter();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityArchiveBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        b.back.setOnClickListener(v -> finish());
        b.create.setOnClickListener(v -> NewMeetingActivity.open(this));
        b.list.setLayoutManager(new LinearLayoutManager(this));
        b.list.setAdapter(adapter);
        b.filters.setOnCheckedStateChangeListener((group, ids) -> filter());
        b.search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            public void onTextChanged(CharSequence text, int start, int before, int count) {}
            public void afterTextChanged(Editable text) { filter(); }
        });
        AppDatabase.getInstance(this).meetings().archive().observe(this, data -> {
            rows = data;
            filter();
        });
        AudioRecordingService.live().observe(this, recording -> {
            int label = recording != null && !recording.done ? R.string.go_live : R.string.new_meeting;
            if (!getString(label).contentEquals(b.create.getText())) b.create.setText(label);
        });
    }

    private static String normalize(String s) {
        return s.trim().replace('ي', 'ی').replace('ك', 'ک').toLowerCase(Locale.ROOT);
    }

    private void filter() {
        String q = normalize(b.search.getText().toString());
        List<MeetingRow> result = new ArrayList<>();
        for (MeetingRow row : rows) {
            MeetingEntity m = row.meeting;
            if (b.marked.isChecked() && !MeetingUi.hasMarks(m)) continue;
            if (b.broken.isChecked() && !"INTERRUPTED".equals(m.status)) continue;
            if (b.fa.isChecked() && !"fa".equals(m.language)) continue;
            if (b.en.isChecked() && !"en".equals(m.language)) continue;
            if (b.both.isChecked() && !"mixed".equals(m.language)) continue;
            String text = m.title + " " + Objects.toString(m.subject, "") + " "
                    + Objects.toString(m.location, "") + " " + Objects.toString(row.names, "");
            if (normalize(text).contains(q)) result.add(row);
        }
        adapter.submitList(result);
        b.empty.setText(rows.isEmpty() ? R.string.archive_empty : R.string.archive_none);
        b.empty.setVisibility(result.isEmpty() ? View.VISIBLE : View.GONE);
        b.count.setText(getString(R.string.meeting_count, result.size()));
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final RowMeetingBinding row;
        Holder(RowMeetingBinding row) {
            super(row.getRoot());
            this.row = row;
        }
    }

    private final class ArchiveAdapter extends ListAdapter<MeetingRow, Holder> {
        ArchiveAdapter() {
            super(new DiffUtil.ItemCallback<MeetingRow>() {
                @Override public boolean areItemsTheSame(@NonNull MeetingRow x, @NonNull MeetingRow y) {
                    return x.meeting.id == y.meeting.id;
                }

                @Override public boolean areContentsTheSame(@NonNull MeetingRow x, @NonNull MeetingRow y) {
                    MeetingEntity a = x.meeting, c = y.meeting;
                    return a.title.equals(c.title) && a.status.equals(c.status) && a.durationMs == c.durationMs
                            && Objects.equals(a.markers, c.markers) && Objects.equals(x.names, y.names);
                }
            });
        }

        @NonNull @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Holder(RowMeetingBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
            MeetingRow item = getItem(position);
            MeetingEntity m = item.meeting;
            RowMeetingBinding row = holder.row;
            row.title.setText(m.title);
            row.duration.setText(MeetingUi.time(ArchiveActivity.this, m.durationMs));
            String meta = MeetingUi.date(ArchiveActivity.this, m.createdAt);
            if (m.language != null) meta += "  ·  " + getString(MeetingUi.language(m));
            row.meta.setText(meta);
            row.names.setText(item.names == null ? getString(R.string.no_names) : item.names);
            String state = getString(MeetingUi.status(m));
            if (MeetingUi.hasMarks(m)) state += "  ·  " + getString(R.string.mark_count, m.markers.split(",").length);
            row.state.setText(state);
            row.getRoot().setOnClickListener(v -> {
                if (m.active() && AudioRecordingService.active() != null) {
                    RecordActivity.open(ArchiveActivity.this, AudioRecordingService.active());
                } else MeetingActivity.open(ArchiveActivity.this, m.id);
            });
        }
    }
}
