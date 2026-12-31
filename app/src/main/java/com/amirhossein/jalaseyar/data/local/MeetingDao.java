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
    private static final String WITH_NAMES = "SELECT m.*, (SELECT group_concat(s.fullName, ' · ') "
            + "FROM meeting_attendees a JOIN speakers s ON s.id = a.speakerId "
            + "WHERE a.meetingId = m.id) AS names FROM meetings m ";

    @Query(WITH_NAMES + "ORDER BY m.createdAt DESC, m.id DESC")
    public abstract LiveData<List<MeetingRow>> archive();

    @Query(WITH_NAMES + "WHERE m.id = :id")
    public abstract LiveData<MeetingRow> observe(long id);

    @Query("UPDATE meetings SET durationMs=:ms, status=:state, markers=:marks WHERE id=:id")
    public abstract int progress(long id, long ms, String state, String marks);

    @Query("UPDATE meetings SET title=:title WHERE id=:id AND status NOT IN ('RECORDING','PAUSED')")
    public abstract int rename(long id, String title);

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
        clearTurns(meetingId);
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

    @Query("SELECT * FROM speech_turns WHERE meetingId=:id ORDER BY startMs")
    public abstract LiveData<List<SpeechTurn>> turns(long id);

    @Query("SELECT s.* FROM speakers s JOIN meeting_attendees a ON s.id=a.speakerId "
            + "WHERE a.meetingId=:id ORDER BY s.fullName, s.id")
    public abstract LiveData<List<SpeakerEntity>> watchAttendees(long id);

    @Query("DELETE FROM speech_turns WHERE meetingId=:id")
    protected abstract void clearTurns(long id);

    @Insert
    protected abstract void insertTurns(List<SpeechTurn> turns);

    @Transaction
    public void replaceTurns(long id, List<SpeechTurn> turns) {
        MeetingEntity meeting = find(id);
        if (meeting == null || meeting.active() || turns.isEmpty()) throw new IllegalStateException();
        HashSet<Long> present = new HashSet<>();
        for (SpeakerEntity person : attendees(id)) present.add(person.id);
        int last = 0;
        for (SpeechTurn turn : turns) {
            if (turn.meetingId != id || turn.startMs < last || turn.endMs <= turn.startMs
                    || turn.endMs > meeting.durationMs) throw new IllegalArgumentException();
            if (!present.contains(turn.speakerId)) turn.speakerId = null;
            last = turn.endMs;
        }
        clearTurns(id);
        insertTurns(turns);
    }

    @Query("UPDATE speech_turns SET speakerId=:person, manual=1 WHERE meetingId=:id AND startMs=:start "
            + "AND (:person IS NULL OR EXISTS (SELECT 1 FROM meeting_attendees WHERE meetingId=:id AND speakerId=:person))")
    public abstract int correct(long id, int start, Long person);

    @Query("SELECT * FROM speech_turns WHERE meetingId=:id ORDER BY startMs")
    public abstract List<SpeechTurn> savedTurns(long id);

    @Query("SELECT * FROM transcript_lines WHERE meetingId=:id ORDER BY startMs")
    public abstract LiveData<List<TranscriptLine>> lines(long id);

    @Query("SELECT * FROM transcript_lines WHERE meetingId=:id ORDER BY startMs")
    public abstract List<TranscriptLine> savedLines(long id);

    @Query("UPDATE meetings SET summaryReport=:report WHERE id=:id AND summaryReport IS :original AND status NOT IN ('RECORDING','PAUSED')")
    public abstract int saveReport(long id, String original, String report);

    @Query("DELETE FROM transcript_lines WHERE meetingId=:id")
    protected abstract void clearLines(long id);

    @Insert
    protected abstract void insertLines(List<TranscriptLine> lines);

    @Transaction
    public void replaceLines(long id, List<TranscriptLine> lines) {
        MeetingEntity meeting = find(id);
        if (meeting == null || meeting.active() || lines.isEmpty()) throw new IllegalStateException();
        int last = 0;
        for (TranscriptLine line : lines) {
            if (line.meetingId != id || line.startMs < last || line.endMs <= line.startMs
                    || line.endMs > meeting.durationMs || line.text.trim().isEmpty()
                    || line.speakerId != null || line.manualSpeaker) throw new IllegalArgumentException();
            last = line.endMs;
        }
        clearLines(id);
        insertLines(lines);
    }

    @Query("UPDATE transcript_lines SET text=:text WHERE meetingId=:id AND startMs=:start AND length(trim(:text))>0")
    public abstract int editText(long id, int start, String text);

    @Query("UPDATE transcript_lines SET speakerId=:person, manualSpeaker=:manual WHERE meetingId=:id AND startMs=:start "
            + "AND (:person IS NULL OR EXISTS (SELECT 1 FROM meeting_attendees WHERE meetingId=:id AND speakerId=:person))")
    public abstract int editSpeaker(long id, int start, Long person, boolean manual);

    @Update
    public abstract int update(MeetingEntity meeting);

    @Delete
    public abstract int delete(MeetingEntity meeting);
}
