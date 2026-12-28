package com.amirhossein.jalaseyar.audio;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Arrays;

import static org.junit.Assert.*;

public class MeetingWavTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void checkpointsPreservePcmAndExcludePauses() throws Exception {
        File path = new File(folder.getRoot(), "session.wav");
        short[] frame = new short[1600];
        Arrays.fill(frame, (short) 1605);
        try (MeetingWav wav = new MeetingWav(path)) {
            for (int i = 0; i < 30; i++) wav.append(frame, frame.length);
            wav.checkpoint();
            assertEquals(3000, wav.duration());
            wav.checkpoint();
            assertEquals(3000, wav.duration());
            Arrays.fill(frame, (short) -1775);
            for (int i = 0; i < 20; i++) wav.append(frame, frame.length);
        }
        ByteBuffer data = ByteBuffer.wrap(Files.readAllBytes(path.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(160044, data.capacity());
        assertEquals(160036, data.getInt(4));
        assertEquals(1, data.getShort(20));
        assertEquals(1, data.getShort(22));
        assertEquals(16000, data.getInt(24));
        assertEquals(32000, data.getInt(28));
        assertEquals(16, data.getShort(34));
        assertEquals(160000, data.getInt(40));
        assertEquals(1605, data.getShort(96042));
        assertEquals(-1775, data.getShort(96044));
    }

    @Test public void recoveryUsesCompleteSamplesAfterLastCheckpoint() throws Exception {
        File path = new File(folder.getRoot(), "interrupted.wav");
        try (MeetingWav wav = new MeetingWav(path)) {
            wav.append(new short[1600], 1600);
        }
        try (RandomAccessFile file = new RandomAccessFile(path, "rw")) {
            file.seek(file.length());
            file.write(new byte[32001]);
        }
        assertEquals(1100, MeetingWav.recover(path));
        assertEquals(35244, path.length());
        assertEquals(1100, MeetingWav.recover(path));
        ByteBuffer data = ByteBuffer.wrap(Files.readAllBytes(path.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(35200, data.getInt(40));
        assertEquals(35236, data.getInt(4));
    }

    @Test public void longMeetingsUseLongArithmetic() {
        assertEquals(43200000L, MeetingWav.millis(1382400000L));
    }

    @Test(expected = java.io.IOException.class)
    public void neverOverwriteExistingFile() throws Exception {
        File existing = folder.newFile();
        try (MeetingWav ignored = new MeetingWav(existing)) {
            fail();
        }
    }
}
