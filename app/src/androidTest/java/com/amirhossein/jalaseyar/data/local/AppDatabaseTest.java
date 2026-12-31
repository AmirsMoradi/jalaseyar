package com.amirhossein.jalaseyar.data.local;

import android.database.sqlite.SQLiteConstraintException;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class AppDatabaseTest {
    private AppDatabase db;
    private MeetingDao meetings;
    private SpeakerDao speakers;

    @Before
    public void open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),
                AppDatabase.class).build();
        meetings = db.meetings();
        speakers = db.speakers();
    }

    @After
    public void close() {
        db.close();
    }

    @Test
    public void onlySelectedSpeakersAreReturnedOnce() {
        SpeakerEntity speaker = new SpeakerEntity("مریم");
        speaker.voiceEmbedding = new byte[]{1, 0, -1};
        long a = speakers.insert(speaker);
        long b = speakers.insert(new SpeakerEntity("رضا"));
        long first = meetings.createWithAttendees(new MeetingEntity("اول"), Arrays.asList(a, a));
        long second = meetings.createWithAttendees(new MeetingEntity("دوم"), Arrays.asList(a, b));
        assertEquals(1, meetings.attendees(first).size());
        assertArrayEquals(speaker.voiceEmbedding, meetings.attendees(first).get(0).voiceEmbedding);
        assertEquals(2, meetings.attendees(second).size());
        speakers.delete(speakers.find(a));
        assertTrue(meetings.attendees(first).isEmpty());
        assertEquals(b, meetings.attendees(second).get(0).id);
        meetings.delete(meetings.find(second));
        assertTrue(meetings.attendees(second).isEmpty());
        assertNotNull(speakers.find(b));
    }

    @Test
    public void personnelCodesAreOptionalAndUnique() {
        speakers.insert(new SpeakerEntity("مریم"));
        speakers.insert(new SpeakerEntity("مریم"));
        SpeakerEntity first = new SpeakerEntity("رضا");
        first.personnelCode = "007";
        first.department = "فروش";
        long id = speakers.insert(first);
        SpeakerEntity second = new SpeakerEntity("علی");
        second.personnelCode = "007";
        try {
            speakers.insert(second);
            fail("Expected unique personnel code");
        } catch (SQLiteConstraintException expected) {
            assertEquals("فروش", speakers.find(id).department);
            assertEquals("رضا", speakers.find(id).fullName);
        }
    }

    @Test
    public void recordingKeepsAttendeesAndMarksAcrossPauseRenameAndDelete() {
        long speakerId = speakers.insert(new SpeakerEntity("مریم"));
        MeetingEntity meeting = new MeetingEntity("بررسی پروژه");
        meeting.language = "mixed";
        meeting.subject = "هزینه‌ها";
        meeting.location = "اتاق ۲";
        meeting.status = "RECORDING";
        long id = meetings.createWithAttendees(meeting, Collections.singletonList(speakerId));
        assertEquals(1, meetings.progress(id, 3200, "PAUSED", "1400,3000"));
        assertTrue(meetings.find(id).active());
        assertEquals(0, meetings.rename(id, "نام دیگر"));
        assertEquals(1, meetings.progress(id, 6100, "SAVED", "1400,3000,5500"));
        assertEquals(1, meetings.rename(id, "مصوبات"));
        MeetingEntity saved = meetings.find(id);
        assertFalse(saved.active());
        assertEquals("مصوبات", saved.title);
        assertEquals("mixed", saved.language);
        assertEquals("هزینه‌ها", saved.subject);
        assertEquals("اتاق ۲", saved.location);
        assertEquals(6100, saved.durationMs);
        assertEquals("1400,3000,5500", saved.markers);
        assertEquals(speakerId, meetings.attendees(id).get(0).id);
        assertEquals(1, meetings.delete(saved));
        assertTrue(meetings.attendees(id).isEmpty());
        assertNotNull(speakers.find(speakerId));
    }

    @Test
    public void correctionsAreLimitedToAttendeesAndRemovedWithMeeting() {
        long a = speakers.insert(new SpeakerEntity("مریم"));
        long b = speakers.insert(new SpeakerEntity("علی"));
        MeetingEntity meeting = new MeetingEntity("بررسی");
        meeting.durationMs = 3200;
        long id = meetings.createWithAttendees(meeting, Collections.singletonList(a));
        meetings.replaceTurns(id, Collections.singletonList(new SpeechTurn(id, 500, 3000, null)));
        assertEquals(0, meetings.correct(id, 500, b));
        assertEquals(1, meetings.correct(id, 500, a));
        assertEquals(1, meetings.correct(id, 500, null));
        meetings.delete(meetings.find(id));
        assertEquals(0, meetings.correct(id, 500, null));
    }

    @Test
    public void transcriptIsAtomicAndOnlyAttendeesCanBeAssigned() {
        long a = speakers.insert(new SpeakerEntity("مریم"));
        long b = speakers.insert(new SpeakerEntity("علی"));
        MeetingEntity meeting = new MeetingEntity("گزارش");
        meeting.durationMs = 9000;
        long id = meetings.createWithAttendees(meeting, Collections.singletonList(a));
        meetings.replaceLines(id, Collections.singletonList(new TranscriptLine(id, 500, 3000, "جلسه")));
        assertEquals(0, meetings.editSpeaker(id, 500, b, true));
        assertEquals(1, meetings.editSpeaker(id, 500, a, true));
        try {
            meetings.replaceLines(id, Arrays.asList(new TranscriptLine(id, 10, 3000, "اول"),
                    new TranscriptLine(id, 2000, 4000, "دوم")));
            fail();
        } catch (IllegalArgumentException expected) {
            assertEquals(1, meetings.editText(id, 500, "جلسهٔ جدید"));
        }
        meetings.delete(meetings.find(id));
        assertEquals(0, meetings.editText(id, 500, "حذف شد"));
    }

    @Test
    public void invalidSpeakerRollsBackMeeting() {
        MeetingEntity meeting = new MeetingEntity("آزمایشی");
        meeting.id = 42;
        try {
            meetings.createWithAttendees(meeting, Collections.singletonList(99L));
            fail("Expected foreign key violation");
        } catch (SQLiteConstraintException expected) {
            assertNull(meetings.find(42));
        }
    }
}
