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
