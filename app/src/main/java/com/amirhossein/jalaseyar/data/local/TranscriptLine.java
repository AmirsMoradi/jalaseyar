package com.amirhossein.jalaseyar.data.local;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

@Entity(tableName = "transcript_lines", primaryKeys = {"meetingId", "startMs"},
        indices = @Index("speakerId"), foreignKeys = {
        @ForeignKey(entity = MeetingEntity.class, parentColumns = "id",
                childColumns = "meetingId", onDelete = ForeignKey.CASCADE),
        @ForeignKey(entity = SpeakerEntity.class, parentColumns = "id",
                childColumns = "speakerId", onDelete = ForeignKey.SET_NULL)
})
public class TranscriptLine {
    public long meetingId;
    public int startMs;
    public int endMs;
    @NonNull public String text;
    @Nullable public Long speakerId;
    public boolean manualSpeaker;

    public TranscriptLine(long meetingId, int startMs, int endMs, @NonNull String text) {
        this.meetingId = meetingId;
        this.startMs = startMs;
        this.endMs = endMs;
        this.text = text;
    }
}
