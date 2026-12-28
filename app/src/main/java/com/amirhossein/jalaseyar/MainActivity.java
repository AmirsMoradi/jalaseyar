package com.amirhossein.jalaseyar;

import android.os.Bundle;
import android.content.Intent;
import com.amirhossein.jalaseyar.ui.speakers.SpeakersActivity;
import com.amirhossein.jalaseyar.ui.speakers.IdentifyActivity;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import com.amirhossein.jalaseyar.data.repository.MeetingRepository;
import com.amirhossein.jalaseyar.databinding.ActivityMainBinding;

import java.text.NumberFormat;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivityMainBinding binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.language.setOnClickListener(v -> chooseLanguage());
        binding.manage.setOnClickListener(v -> startActivity(new Intent(this, SpeakersActivity.class)));
        binding.identify.setOnClickListener(v -> startActivity(new Intent(this, IdentifyActivity.class)));
        MeetingRepository repository = new MeetingRepository(this);
        NumberFormat numbers = NumberFormat.getIntegerInstance(getResources().getConfiguration().getLocales().get(0));
        repository.meetingCount().observe(this, count ->
                binding.meetingsCount.setText(numbers.format(count)));
        repository.speakerCount().observe(this, count ->
                binding.speakersCount.setText(numbers.format(count)));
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
