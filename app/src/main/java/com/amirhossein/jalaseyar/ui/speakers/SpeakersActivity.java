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
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.VoiceMatch;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;
import com.amirhossein.jalaseyar.databinding.ActivitySpeakersBinding;
import com.amirhossein.jalaseyar.databinding.RowSpeakerBinding;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;

public final class SpeakersActivity extends AppCompatActivity {
    private ActivitySpeakersBinding binding;
    private List<SpeakerEntity> people = Collections.emptyList();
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

    public static void bindPerson(RowSpeakerBinding row, SpeakerEntity person, View.OnClickListener open) {
        row.person.setText(person.fullName);
        String description = details(person);
        row.details.setText(description);
        row.details.setVisibility(description.isEmpty() ? View.GONE : View.VISIBLE);
        boolean ready = VoiceMatch.valid(person.voiceEmbedding);
        boolean saved = !ready && Personnel.exists(person.sampleAudioPath);
        row.status.setText(ready ? R.string.voice_ok : saved ? R.string.voice_wait : R.string.voice_no);
        row.status.setBackgroundResource(ready ? R.drawable.bg_tint :
                saved ? R.drawable.bg_lavender : R.drawable.bg_amber);
        row.status.setTextColor(row.getRoot().getContext().getColor(ready ? R.color.brand :
                saved ? R.color.iris : R.color.warm));
        Personnel.avatar(row.avatar, person.photoPath);
        row.getRoot().setOnClickListener(open);
    }

    private static String details(SpeakerEntity person) {
        StringJoiner text = new StringJoiner("  ·  ");
        for (String part : new String[]{person.role, person.department, person.personnelCode}) {
            if (part != null && !part.isEmpty()) text.add(part);
        }
        return text.toString();
    }

    private void filter() {
        List<SpeakerEntity> visible = new ArrayList<>();
        String query = Personnel.normalize(binding.search.getText().toString());
        for (SpeakerEntity person : people) {
            if (Personnel.normalize(person.fullName + " " + details(person)).contains(query)) {
                visible.add(person);
            }
        }
        adapter.submitList(visible);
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

    private final class PeopleAdapter extends ListAdapter<SpeakerEntity, Holder> {
        PeopleAdapter() {
            super(new DiffUtil.ItemCallback<SpeakerEntity>() {
                @Override
                public boolean areItemsTheSame(@NonNull SpeakerEntity a, @NonNull SpeakerEntity b) {
                    return a.id == b.id;
                }

                @Override
                public boolean areContentsTheSame(@NonNull SpeakerEntity a, @NonNull SpeakerEntity b) {
                    return a.fullName.equals(b.fullName) && details(a).equals(details(b))
                            && Objects.equals(a.photoPath, b.photoPath)
                            && Objects.equals(a.sampleAudioPath, b.sampleAudioPath)
                            && Arrays.equals(a.voiceEmbedding, b.voiceEmbedding);
                }
            });
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Holder(RowSpeakerBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            SpeakerEntity person = getItem(position);
            bindPerson(holder.row, person, v -> open(person.id));
        }
    }
}
