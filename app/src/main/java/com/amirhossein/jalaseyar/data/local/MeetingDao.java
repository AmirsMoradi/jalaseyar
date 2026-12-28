package com.amirhossein.jalaseyar.data.local;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;
import androidx.room.Update;

import java.util.HashSet;
import java.util.List;

@Dao
public abstract class MeetingDao {
    @Insert
    protected abstract long insert(MeetingEntity meeting);

    @Insert
    protected abstract void addAttendee(MeetingAttendeeCrossRef attendee);

    @Query("DELETE FROM meeting_attendees WHERE meetingId = :meetingId")
    protected abstract void clearAttendees(long meetingId);

    @Transaction
    public long createWithAttendees(MeetingEntity meeting, List<Long> speakerIds) {
        long id = insert(meeting);
        replaceAttendees(id, speakerIds);
        return id;
    }

    @Transaction
    public void replaceAttendees(long meetingId, List<Long> speakerIds) {
        clearAttendees(meetingId);
        for (long speakerId : new HashSet<>(speakerIds)) {
            addAttendee(new MeetingAttendeeCrossRef(meetingId, speakerId));
        }
    }

    @Query("SELECT s.* FROM speakers s JOIN meeting_attendees a ON s.id = a.speakerId "
            + "WHERE a.meetingId = :meetingId ORDER BY s.fullName, s.id")
    public abstract List<SpeakerEntity> attendees(long meetingId);

    @Query("SELECT * FROM meetings WHERE id = :id")
    public abstract MeetingEntity find(long id);

    @Query("SELECT * FROM meetings ORDER BY createdAt DESC, id DESC")
    public abstract LiveData<List<MeetingEntity>> observeAll();

    @Query("SELECT COUNT(*) FROM meetings")
    public abstract LiveData<Integer> observeCount();

    @Update
    public abstract int update(MeetingEntity meeting);

    @Delete
    public abstract int delete(MeetingEntity meeting);
}
