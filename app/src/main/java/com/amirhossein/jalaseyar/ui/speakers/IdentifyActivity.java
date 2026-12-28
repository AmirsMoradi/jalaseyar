package com.amirhossein.jalaseyar.ui.speakers;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.VoiceMatch;
import com.amirhossein.jalaseyar.ai.VoiceProfiles;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;
import com.amirhossein.jalaseyar.databinding.ActivityIdentifyBinding;
import com.google.android.material.checkbox.MaterialCheckBox;

public final class IdentifyActivity extends AppCompatActivity {
    private ActivityIdentifyBinding b;
    private IdentifyModel model;
    private final ActivityResultLauncher<String[]> picker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) model.prepare(uri);
            });
    private final ActivityResultLauncher<String> mic = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), allowed -> {
                if (allowed) model.start();
                else Toast.makeText(this, R.string.denied, Toast.LENGTH_LONG).show();
            });

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityIdentifyBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        model = new ViewModelProvider(this).get(IdentifyModel.class);
        b.back.setOnClickListener(v -> finish());
        b.manage.setOnClickListener(v -> startActivity(new Intent(this, SpeakersActivity.class)));
        b.install.setOnClickListener(v -> picker.launch(new String[]{"*/*"}));
        b.prepare.setOnClickListener(v -> model.prepare(null));
        b.test.setOnClickListener(v -> {
            if (model.recorder != null) model.cancel();
            else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                model.start();
            } else mic.launch(Manifest.permission.RECORD_AUDIO);
        });
        model.changes.observe(this, ticks -> {
            if (ticks == 0) render();
            b.progress.setProgress(model.ticks);
            IdentifyModel.Message message = model.result;
            b.result.setText(message == null ? "" : getString(message.id, message.args));
        });
        AppDatabase.getInstance(this).speakers().observeAll().observe(this, model::update);
    }

    private void render() {
        boolean installed = VoiceProfiles.installed(this);
        boolean recording = model.recorder != null;
        b.modelState.setText(installed ? R.string.model_loaded : R.string.model_missing);
        b.filename.setVisibility(installed ? View.GONE : View.VISIBLE);
        b.install.setVisibility(installed ? View.GONE : View.VISIBLE);
        b.install.setEnabled(!model.busy());
        b.manage.setEnabled(!model.busy());
        b.progress.setVisibility(model.busy() ? View.VISIBLE : View.GONE);
        b.progress.setIndeterminate(model.preparing);
        b.test.setText(recording ? R.string.cancel_record : R.string.test_voice);
        b.test.setEnabled(installed && !model.preparing && !model.selected.isEmpty());
        b.people.removeAllViews();
        boolean pending = false;
        int available = 0;
        for (SpeakerEntity person : model.people) {
            boolean ready = VoiceMatch.valid(person.voiceEmbedding);
            if (ready) available++;
            else if (person.sampleAudioPath != null) pending = true;
            MaterialCheckBox box = new MaterialCheckBox(this);
            String label = IdentifyModel.label(person);
            box.setText(ready ? label : getString(R.string.not_ready, label));
            box.setEnabled(installed && ready && !model.busy());
            box.setChecked(model.selected.contains(person.id));
            box.setOnCheckedChangeListener((button, checked) -> {
                if (checked) model.selected.add(person.id);
                else model.selected.remove(person.id);
                b.test.setEnabled(!model.selected.isEmpty());
                model.result = null;
                b.result.setText("");
            });
            b.people.addView(box);
        }
        b.prepare.setVisibility(installed && pending ? View.VISIBLE : View.GONE);
        b.prepare.setEnabled(!model.busy());
        b.empty.setVisibility(available == 0 && !pending ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        model.cancel();
    }
}
