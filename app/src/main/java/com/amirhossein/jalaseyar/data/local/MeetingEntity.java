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
    @Nullable public String subject;
    @Nullable public String location;
    @Nullable public String language;
    @Nullable public String markers;
    public long createdAt = System.currentTimeMillis();
    public long durationMs;
    @Nullable public String audioPath;
    @Nullable public String transcript;
    @Nullable public String summaryReport;
    @NonNull public String status = "DRAFT";

    public MeetingEntity(@NonNull String title) {
        this.title = title;
    }

    public boolean active() {
        return "RECORDING".equals(status) || "PAUSED".equals(status);
    }
}
