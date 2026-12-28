package com.amirhossein.jalaseyar;

import android.os.Bundle;
import android.content.Intent;
import com.amirhossein.jalaseyar.ui.speakers.SpeakersActivity;
import com.amirhossein.jalaseyar.ui.speakers.IdentifyActivity;

import androidx.appcompat.app.AppCompatActivity;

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

        binding.manage.setOnClickListener(v -> startActivity(new Intent(this, SpeakersActivity.class)));
        binding.identify.setOnClickListener(v -> startActivity(new Intent(this, IdentifyActivity.class)));
        MeetingRepository repository = new MeetingRepository(this);
        NumberFormat numbers = NumberFormat.getIntegerInstance(Locale.forLanguageTag("fa-IR"));
        repository.meetingCount().observe(this, count ->
                binding.meetingsCount.setText(numbers.format(count)));
        repository.speakerCount().observe(this, count ->
                binding.speakersCount.setText(numbers.format(count)));
    }
}
