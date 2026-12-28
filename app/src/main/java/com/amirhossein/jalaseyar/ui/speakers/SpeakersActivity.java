package com.amirhossein.jalaseyar.ui.speakers;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.VoiceMatch;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;
import com.amirhossein.jalaseyar.databinding.ActivitySpeakersBinding;
import com.amirhossein.jalaseyar.databinding.RowSpeakerBinding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.StringJoiner;

public final class SpeakersActivity extends AppCompatActivity {
    private ActivitySpeakersBinding binding;
    private List<SpeakerEntity> people = Collections.emptyList();
    private final List<SpeakerEntity> visible = new ArrayList<>();
    private final PeopleAdapter adapter = new PeopleAdapter();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        binding = ActivitySpeakersBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.back.setOnClickListener(v -> finish());
        binding.add.setOnClickListener(v -> open(0));
        binding.list.setLayoutManager(new LinearLayoutManager(this));
        binding.list.setAdapter(adapter);
        binding.search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) { filter(); }
        });
        AppDatabase.getInstance(this).speakers().observeAll().observe(this, rows -> {
            people = rows;
            filter();
        });
    }

    private void open(long id) {
        startActivity(new Intent(this, EnrollSpeakerActivity.class).putExtra("id", id));
    }

    private static String details(SpeakerEntity person) {
        StringJoiner text = new StringJoiner("  ·  ");
        for (String part : new String[]{person.role, person.department, person.personnelCode}) {
            if (part != null && !part.isEmpty()) text.add(part);
        }
        return text.toString();
    }

    private void filter() {
        String query = Personnel.normalize(binding.search.getText().toString());
        visible.clear();
        for (SpeakerEntity person : people) {
            if (Personnel.normalize(person.fullName + " " + details(person)).contains(query)) {
                visible.add(person);
            }
        }
        adapter.notifyDataSetChanged();
        binding.empty.setText(people.isEmpty() ? R.string.empty : R.string.none);
        binding.empty.setVisibility(visible.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final RowSpeakerBinding row;

        Holder(RowSpeakerBinding row) {
            super(row.getRoot());
            this.row = row;
        }
    }

    private final class PeopleAdapter extends RecyclerView.Adapter<Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Holder(RowSpeakerBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            SpeakerEntity person = visible.get(position);
            RowSpeakerBinding row = holder.row;
            row.person.setText(person.fullName);
            String details = details(person);
            row.details.setText(details);
            row.details.setVisibility(details.isEmpty() ? View.GONE : View.VISIBLE);
            row.status.setText(VoiceMatch.valid(person.voiceEmbedding) ? R.string.prepared_voice :
                    Personnel.exists(person.sampleAudioPath) ? R.string.ready : R.string.missing);
            Personnel.avatar(row.avatar, person.photoPath);
            row.getRoot().setOnClickListener(v -> open(person.id));
        }

        @Override
        public int getItemCount() { return visible.size(); }
    }
}
