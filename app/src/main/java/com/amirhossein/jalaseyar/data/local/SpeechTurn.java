package com.amirhossein.jalaseyar.data.local;

import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

@Entity(tableName = "speech_turns", primaryKeys = {"meetingId", "startMs"},
        indices = @Index("speakerId"), foreignKeys = {
        @ForeignKey(entity = MeetingEntity.class, parentColumns = "id",
                childColumns = "meetingId", onDelete = ForeignKey.CASCADE),
        @ForeignKey(entity = SpeakerEntity.class, parentColumns = "id",
                childColumns = "speakerId", onDelete = ForeignKey.SET_NULL)
})
public class SpeechTurn {
    public long meetingId;
    public int startMs;
    public int endMs;
    @Nullable public Long speakerId;
    public boolean manual;

    public SpeechTurn(long meetingId, int startMs, int endMs, @Nullable Long speakerId) {
        this.meetingId = meetingId;
        this.startMs = startMs;
        this.endMs = endMs;
        this.speakerId = speakerId;
    }
}
