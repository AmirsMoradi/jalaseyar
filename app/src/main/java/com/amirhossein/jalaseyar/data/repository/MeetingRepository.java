package com.amirhossein.jalaseyar.data.repository;

import android.content.Context;

import androidx.lifecycle.LiveData;

import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.MeetingEntity;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class MeetingRepository {
    private final AppDatabase db;

    public MeetingRepository(Context context) {
        db = AppDatabase.getInstance(context);
    }

    public LiveData<Integer> meetingCount() {
        return db.meetings().observeCount();
    }

    public LiveData<Integer> speakerCount() {
        return db.speakers().observeCount();
    }

    public CompletableFuture<Long> addSpeaker(SpeakerEntity speaker) {
        return CompletableFuture.supplyAsync(() -> db.speakers().insert(speaker),
                db.getTransactionExecutor());
    }

    public CompletableFuture<Long> createMeeting(String title, List<Long> speakerIds) {
        List<Long> selected = new ArrayList<>(speakerIds);
        return CompletableFuture.supplyAsync(() ->
                db.meetings().createWithAttendees(new MeetingEntity(title), selected),
                db.getTransactionExecutor());
    }

    public CompletableFuture<List<SpeakerEntity>> attendees(long meetingId) {
        return CompletableFuture.supplyAsync(() -> db.meetings().attendees(meetingId),
                db.getQueryExecutor());
    }
}
