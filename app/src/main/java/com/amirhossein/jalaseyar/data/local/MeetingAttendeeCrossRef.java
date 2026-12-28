package com.amirhossein.jalaseyar.data.local;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

@Entity(tableName = "meeting_attendees",
        primaryKeys = {"meetingId", "speakerId"},
        indices = @Index("speakerId"),
        foreignKeys = {
            @ForeignKey(entity = MeetingEntity.class, parentColumns = "id",
                    childColumns = "meetingId", onDelete = ForeignKey.CASCADE),
            @ForeignKey(entity = SpeakerEntity.class, parentColumns = "id",
                    childColumns = "speakerId", onDelete = ForeignKey.CASCADE)
        })
public class MeetingAttendeeCrossRef {
    public long meetingId;
    public long speakerId;

    public MeetingAttendeeCrossRef(long meetingId, long speakerId) {
        this.meetingId = meetingId;
        this.speakerId = speakerId;
    }
}
