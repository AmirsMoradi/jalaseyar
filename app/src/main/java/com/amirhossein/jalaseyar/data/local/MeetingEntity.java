package com.amirhossein.jalaseyar.data.local;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "meetings")
public class MeetingEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    @NonNull public String title;
    public long createdAt = System.currentTimeMillis();
    public long durationMs;
    @Nullable public String audioPath;
    @Nullable public String transcript;
    @Nullable public String summaryReport;
    @NonNull public String status = "DRAFT";

    public MeetingEntity(@NonNull String title) {
        this.title = title;
    }
}
