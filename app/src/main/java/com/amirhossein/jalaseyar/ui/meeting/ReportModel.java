package com.amirhossein.jalaseyar.ui.meeting;

import android.app.Application;
import android.icu.text.SimpleDateFormat;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.Minutes;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.MeetingDao;
import com.amirhossein.jalaseyar.data.local.MeetingEntity;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;
import com.amirhossein.jalaseyar.export.FormalMinutes;
import com.amirhossein.jalaseyar.export.PdfExporter;

import org.json.JSONException;

import java.io.File;
import java.io.IOException;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ReportModel extends AndroidViewModel {
    static final int BUSY = -1, READY = 0, PREVIEW = 1;
    final MutableLiveData<Integer> state = new MutableLiveData<>();
    private final MeetingDao dao;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Map<Long, String> names = new LinkedHashMap<>();
    MeetingEntity meeting;
    ReportData report;
    String source;
    boolean changed;
    File pdf;

    public ReportModel(@NonNull Application app) {
        super(app);
        dao = AppDatabase.getInstance(app).meetings();
    }

    void load(long id) {
        if (state.getValue() != null) return;
        state.setValue(BUSY);
        worker.execute(() -> {
            try {
                MeetingEntity row = dao.find(id);
                if (row == null || row.active()) throw new IllegalStateException();
                for (SpeakerEntity person : dao.attendees(id)) names.put(person.id, person.fullName);
                String signature = new Minutes(dao.savedLines(id), dao.savedTurns(id), names,
                        row.markers, row.language).signature();
                ReportData draft = row.summaryReport == null ? new ReportData() : new ReportData(row.summaryReport);
                if (row.summaryReport == null) draft.signature = signature;
                main.post(() -> {
                    meeting = row;
                    source = signature;
                    report = draft;
                    state.setValue(READY);
                });
            } catch (JSONException | RuntimeException e) {
                state.postValue(R.string.error);
            }
        });
    }

    void save(boolean preview, boolean dirty) {
        if (state.getValue() == BUSY) return;
        state.setValue(BUSY);
        worker.execute(() -> {
            try {
                if (dirty) {
                    report.edited = true;
                    report.signature = source;
                    String json = report.encode();
                    if (dao.saveReport(meeting.id, meeting.summaryReport, json) != 1) {
                        state.postValue(R.string.paper_conflict);
                        return;
                    }
                    main.post(() -> {
                        meeting.summaryReport = json;
                        changed = false;
                    });
                }
                if (preview) {
                    pdf = new PdfExporter(getApplication()).write(getApplication(), document());
                    state.postValue(PREVIEW);
                } else state.postValue(R.string.minutes_saved);
            } catch (IOException | RuntimeException e) {
                state.postValue(preview ? R.string.paper_error : R.string.error);
            }
        });
    }

    private FormalMinutes.Data document() {
        FormalMinutes.Data data = new FormalMinutes.Data();
        Date date = new Date(meeting.createdAt);
        Locale locale = Locale.forLanguageTag("fa-IR-u-ca-persian");
        data.date = FormalMinutes.digits(new SimpleDateFormat("yyyy/MM/dd", locale).format(date));
        data.clock = FormalMinutes.digits(new SimpleDateFormat("HH:mm", locale).format(date));
        data.duration = FormalMinutes.digits(MeetingUi.time(getApplication(), meeting.durationMs));
        data.title = meeting.title;
        data.location = meeting.location;
        data.subject = meeting.subject;
        data.people = String.join("، ", names.values());
        data.organization = report.organization;
        data.reference = report.reference;
        data.chair = report.chair;
        data.secretary = report.secretary;
        data.entries.addAll(report.entries);
        return data;
    }

    @Override protected void onCleared() {
        worker.shutdown();
    }
}
