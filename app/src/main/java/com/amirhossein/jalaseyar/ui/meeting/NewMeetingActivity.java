package com.amirhossein.jalaseyar.ui.meeting;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationManagerCompat;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.VoiceMatch;
import com.amirhossein.jalaseyar.audio.AudioRecordingService;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.MeetingEntity;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;
import com.amirhossein.jalaseyar.databinding.ActivityNewMeetingBinding;
import com.amirhossein.jalaseyar.ui.speakers.SpeakersActivity;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class NewMeetingActivity extends AppCompatActivity {
    private ActivityNewMeetingBinding b;
    private final Set<Long> selected = new HashSet<>();
    private final Set<Long> unready = new HashSet<>();
    private boolean launching;

    private final ActivityResultLauncher<String[]> permissions = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> checkAccess());

    public static void open(Context context) {
        String active = AudioRecordingService.active();
        if (active == null) context.startActivity(new Intent(context, NewMeetingActivity.class));
        else RecordActivity.open(context, active);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityNewMeetingBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        if (state == null) {
            b.languages.check("fa".equals(MeetingUi.locale(this).getLanguage()) ? R.id.fa : R.id.en);
        } else {
            long[] saved = state.getLongArray("attendees");
            if (saved != null) for (long id : saved) selected.add(id);
        }
        b.start.setEnabled(false);
        b.back.setOnClickListener(v -> finish());
        b.people.setOnClickListener(v -> startActivity(new Intent(this, SpeakersActivity.class)));
        b.start.setOnClickListener(v -> {
            if (!valid()) return;
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                permissions.launch(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS});
            } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                permissions.launch(new String[]{Manifest.permission.RECORD_AUDIO});
            } else checkAccess();
        });
        AppDatabase.getInstance(this).speakers().observeAll().observe(this, this::render);
    }

    private boolean valid() {
        if (!b.title.getText().toString().trim().isEmpty()) return true;
        b.title.setError(getString(R.string.title_required));
        b.title.requestFocus();
        return false;
    }

    private void checkAccess() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            new MaterialAlertDialogBuilder(this).setMessage(R.string.meet_permissions)
                    .setPositiveButton(R.string.settings_button, (d, i) -> startActivity(
                            new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))))
                    .setNegativeButton(R.string.cancel, null).show();
        } else if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            new MaterialAlertDialogBuilder(this).setMessage(R.string.notifications_off)
                    .setPositiveButton(R.string.record_meeting, (d, i) -> begin())
                    .setNegativeButton(R.string.cancel, null).show();
        } else begin();
    }

    private void begin() {
        if (launching || !valid()) return;
        launching = true;
        MeetingEntity meeting = new MeetingEntity(b.title.getText().toString().trim());
        meeting.subject = b.subject.getText().toString().trim();
        meeting.location = b.location.getText().toString().trim();
        meeting.language = b.en.isChecked() ? "en" : b.both.isChecked() ? "mixed" : "fa";
        try {
            String token = AudioRecordingService.begin(this, meeting, ids());
            RecordActivity.open(this, token);
            finish();
        } catch (RuntimeException error) {
            launching = false;
            Toast.makeText(this, R.string.start_failed, Toast.LENGTH_LONG).show();
        }
    }

    private long[] ids() {
        return selected.stream().mapToLong(Long::longValue).toArray();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putLongArray("attendees", ids());
        super.onSaveInstanceState(out);
    }

    private void render(List<SpeakerEntity> people) {
        b.attendees.removeAllViews();
        b.empty.setVisibility(people.isEmpty() ? View.VISIBLE : View.GONE);
        unready.clear();
        Set<Long> present = new HashSet<>();
        for (SpeakerEntity person : people) {
            present.add(person.id);
            boolean ready = VoiceMatch.valid(person.voiceEmbedding);
            if (!ready) unready.add(person.id);
            Chip chip = new Chip(this);
            chip.setId(View.generateViewId());
            chip.setSaveEnabled(false);
            chip.setTypeface(getResources().getFont(R.font.vazir_regular));
            String code = person.personnelCode == null ? "#" + person.id : person.personnelCode;
            chip.setText(ready ? getString(R.string.attendee_tag, person.fullName, code)
                    : getString(R.string.attendee_warning, person.fullName, code, getString(R.string.missing_print)));
            chip.setCheckable(true);
            chip.setCheckedIconVisible(true);
            chip.setChecked(selected.contains(person.id));
            chip.setOnCheckedChangeListener((button, checked) -> {
                if (checked) selected.add(person.id);
                else selected.remove(person.id);
                count();
            });
            b.attendees.addView(chip);
        }
        selected.retainAll(present);
        b.start.setEnabled(true);
        count();
    }

    private void count() {
        int missing = 0;
        for (long id : selected) if (unready.contains(id)) missing++;
        b.count.setText(getString(R.string.selected_people, selected.size()));
        b.warning.setVisibility(missing > 0 ? View.VISIBLE : View.GONE);
        b.warning.setText(getString(R.string.unready_note, missing));
    }
}
