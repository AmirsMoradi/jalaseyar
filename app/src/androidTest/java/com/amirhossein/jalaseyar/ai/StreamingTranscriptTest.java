package com.amirhossein.jalaseyar.ai;

import com.amirhossein.jalaseyar.audio.MeetingWav;
import com.amirhossein.jalaseyar.data.local.SpeechTurn;
import com.amirhossein.jalaseyar.data.local.TranscriptLine;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class StreamingTranscriptTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private static class Probe implements Transcriber {
        final List<String> calls = new ArrayList<>();
        public void cancel() {}
        public void close() {}

        public List<TranscriptLine> decode(long id, int offset, float[] pcm, String language) {
            assertTrue(pcm.length > 0 && pcm.length <= 27000 * 16);
            calls.add(offset + "/" + pcm.length + "/" + Arrays.hashCode(pcm));
            return Collections.singletonList(new TranscriptLine(id, offset, offset + pcm.length / 16, "جلسه"));
        }
    }

    @Test public void growingWavMatchesFinalRecordingWithoutRepeatedInference() throws Exception {
        File file = new File(folder.getRoot(), "meeting.wav");
        Probe live = new Probe(), offline = new Probe();
        List<SpeechTurn> turns = new ArrayList<>();
        try (MeetingWav output = new MeetingWav(file);
             Transcript.Session session = new Transcript.Session(live, 1, file, "fa", folder.getRoot(),
                     "accurate", () -> false)) {
            short[] block = new short[1600];
            for (int i = 0; i < 750; i++) {
                Arrays.fill(block, (short) i);
                output.append(block, block.length);
                if (i % 30 != 29) continue;
                int end = (int) output.duration();
                output.checkpoint();
                turns.add(new SpeechTurn(1, end - 2900, end - 50, null));
                int done = session.follow(turns, end);
                assertEquals(live.calls.size(), done);
            }
            int prefix = live.calls.size();
            assertTrue(prefix > 0);
            List<TranscriptLine> result = session.finish(turns, 75000, (done, total, now) ->
                    assertEquals(prefix, done - now));
            assertEquals(live.calls.size(), result.size());
        }
        TranscriptCheckpoint.clear(folder.getRoot(), 1);
        Transcript.run(offline, 1, file, "fa", turns, 75000, folder.getRoot(), () -> false,
                (done, count, now) -> assertEquals(done, now));
        assertEquals(offline.calls, live.calls);
    }

    @Test public void aQuickDraftCannotBeRestoredIntoAccurateMode() throws Exception {
        File file = new File(folder.getRoot(), "meeting.wav");
        try (MeetingWav output = new MeetingWav(file)) {
            for (int i = 0; i < 150; i++) output.append(new short[1600], 1600);
        }
        List<SpeechTurn> turns = Arrays.asList(new SpeechTurn(1, 2000, 3000, null),
                new SpeechTurn(1, 10000, 11000, null));
        new TranscriptCheckpoint(folder.getRoot(), 1, file, "fa/draft", turns)
                .save(1, Collections.singletonList(new TranscriptLine(1, 2000, 3000, "پیش‌نویس")));
        Probe probe = new Probe();
        List<TranscriptLine> lines = Transcript.run(probe, 1, file, "fa", turns, 15000,
                folder.getRoot(), () -> false, (done, count, now) -> assertEquals(done, now));
        assertEquals(2, probe.calls.size());
        assertEquals("جلسه", lines.get(0).text);
    }

    @Test public void cancelledLiveSessionLeavesWavWritable() throws Exception {
        File file = new File(folder.getRoot(), "meeting.wav");
        try (MeetingWav output = new MeetingWav(file)) {
            for (int i = 0; i < 150; i++) output.append(new short[1600], 1600);
            try (Transcript.Session session = new Transcript.Session(new Probe(), 1, file, "fa", folder.getRoot(),
                    "accurate", () -> true)) {
                session.follow(Arrays.asList(new SpeechTurn(1, 1000, 2000, null),
                        new SpeechTurn(1, 12000, 13000, null)), 15000);
                fail();
            } catch (InterruptedException expected) {
                output.append(new short[1600], 1600);
            }
        }
        assertEquals(15100, MeetingWav.recover(file));
    }
}
