package com.amirhossein.jalaseyar;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.amirhossein.jalaseyar.ai.VoiceMatch;
import com.amirhossein.jalaseyar.audio.AudioRecordingService;
import com.amirhossein.jalaseyar.ui.meeting.ArchiveActivity;
import com.amirhossein.jalaseyar.ui.meeting.NewMeetingActivity;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;
import com.amirhossein.jalaseyar.data.repository.MeetingRepository;
import com.amirhossein.jalaseyar.databinding.ActivityMainBinding;
import com.amirhossein.jalaseyar.databinding.RowSpeakerBinding;
import com.amirhossein.jalaseyar.ui.speakers.EnrollSpeakerActivity;
import com.amirhossein.jalaseyar.ui.speakers.IdentifyActivity;
import com.amirhossein.jalaseyar.ui.speakers.SpeakersActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivityMainBinding binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.newMeeting.setOnClickListener(v -> NewMeetingActivity.open(this));
        binding.meetingsRow.setOnClickListener(v -> startActivity(new Intent(this, ArchiveActivity.class)));
        AudioRecordingService.live().observe(this, state -> {
            boolean running = state != null && !state.done;
            int label = running ? R.string.go_live : R.string.new_meeting;
            if (!getString(label).contentEquals(binding.newMeeting.getText())) binding.newMeeting.setText(label);
            int title = !running ? R.string.meeting_hub : state.paused ? R.string.paused : R.string.active_record;
            if (!getString(title).contentEquals(binding.meetingTitle.getText())) binding.meetingTitle.setText(title);
            binding.identify.setEnabled(!running);
        });
        binding.language.setOnClickListener(v -> chooseLanguage());
        binding.manage.setOnClickListener(v -> startActivity(new Intent(this, SpeakersActivity.class)));
        binding.identify.setOnClickListener(v -> startActivity(new Intent(this, IdentifyActivity.class)));
        MeetingRepository repository = new MeetingRepository(this);
        NumberFormat numbers = NumberFormat.getIntegerInstance(getResources().getConfiguration().getLocales().get(0));
        binding.add.setOnClickListener(v -> editPerson(0));
        repository.meetingCount().observe(this, count -> {
            binding.meetingsCount.setText(numbers.format(count));
        });
        AppDatabase.getInstance(this).speakers().observeAll().observe(this, people -> {
            int prepared = 0;
            for (SpeakerEntity person : people) {
                if (VoiceMatch.valid(person.voiceEmbedding)) prepared++;
            }
            binding.speakersCount.setText(numbers.format(people.size()));
            binding.readyCount.setText(numbers.format(prepared));
            binding.empty.setVisibility(people.isEmpty() ? View.VISIBLE : View.GONE);
            binding.recentList.removeAllViews();
            List<SpeakerEntity> recent = new ArrayList<>(people);
            recent.sort(Comparator.comparingLong((SpeakerEntity p) -> p.createdAt).reversed());
            for (int i = 0; i < Math.min(3, recent.size()); i++) {
                SpeakerEntity person = recent.get(i);
                RowSpeakerBinding row = RowSpeakerBinding.inflate(getLayoutInflater(), binding.recentList, true);
                SpeakersActivity.bindPerson(row, person, v -> editPerson(person.id));
            }
        });
    }

    private void editPerson(long id) {
        startActivity(new Intent(this, EnrollSpeakerActivity.class).putExtra("id", id));
    }

    private void chooseLanguage() {
        LocaleListCompat current = AppCompatDelegate.getApplicationLocales();
        Locale locale = current.isEmpty() ? null : current.get(0);
        int selected = locale == null ? 0 : "fa".equals(locale.getLanguage()) ? 2 : 1;
        String[] labels = {getString(R.string.system_language), getString(R.string.english),
                getString(R.string.persian)};
        String[] tags = {"", "en", "fa"};
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.language)
                .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                    dialog.dismiss();
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags[index]));
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
