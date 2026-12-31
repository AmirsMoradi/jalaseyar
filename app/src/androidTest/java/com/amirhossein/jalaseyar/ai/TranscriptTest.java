package com.amirhossein.jalaseyar.ai;

import com.amirhossein.jalaseyar.audio.WavSample;
import com.amirhossein.jalaseyar.data.local.SpeechTurn;
import com.amirhossein.jalaseyar.data.local.TranscriptLine;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class TranscriptTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void searchHandlesPersianSpacingAndDiacritics() {
        assertEquals(Transcript.key("پیگیری می‌کنیم"), Transcript.key("پيگيري مِي كنيم"));
        assertEquals("حقوقی، شرکت", Transcript.clean("  حقوقي،  شركت "));
    }

    @Test public void automaticLabelRequiresMajorityAndRespectsManualUnknown() {
        TranscriptLine line = new TranscriptLine(1, 200, 3000, "بودجه");
        List<SpeechTurn> turns = Arrays.asList(new SpeechTurn(1, 0, 1000, 1L),
                new SpeechTurn(1, 1000, 1700, 2L), new SpeechTurn(1, 1700, 3000, 1L));
        assertEquals(Long.valueOf(1), Transcript.speaker(line, turns));
        line.endMs = 1800;
        line.startMs = 400;
        assertNull(Transcript.speaker(line, turns));
        line.manualSpeaker = true;
        line.speakerId = 2L;
        assertEquals(Long.valueOf(2), Transcript.speaker(line, turns));
        line.speakerId = null;
        assertNull(Transcript.speaker(line, turns));
    }

    @Test public void longMeetingWindowsStayBoundedWithoutDuplicatingSpeech() {
        List<int[]> windows = Transcript.windows(Arrays.asList(new SpeechTurn(1, 0, 19000, null),
                new SpeechTurn(1, 19000, 33000, null), new SpeechTurn(1, 43000, 96000, null)), 96000);
        int last = 0;
        for (int[] range : windows) {
            assertTrue(range[0] >= last);
            assertTrue(range[1] > range[0] && range[1] - range[0] <= 27000);
            last = range[1];
        }
        assertEquals(19000, windows.get(0)[1]);
        assertEquals(19000, windows.get(1)[0]);
        assertEquals(96000, last);
    }

    private final Transcriber engine = new Transcriber() {
        public void close() {}
        public void cancel() {}
        public List<TranscriptLine> decode(long id, int start, float[] pcm, String lang) {
            assertEquals("fa", lang);
            assertEquals(36800, pcm.length);
            return Arrays.asList(new TranscriptLine(id, start, start + 300, "سکوت"),
                    new TranscriptLine(id, start + 400, start + 30000, "  كي  "));
        }
    };

    private List<TranscriptLine> run(boolean stop) throws Exception {
        File wav = folder.newFile();
        Files.write(wav.toPath(), WavSample.encode(new short[WavSample.SAMPLES]));
        return Transcript.run(engine, 1, wav, "fa", Collections.singletonList(
                new SpeechTurn(1, 5000, 6000, 4L)), 15000, folder.getRoot(), () -> stop,
                (done, count, processed) -> assertEquals(1, count));
    }

    @Test public void continuousHourHasNoGapsAndNeeds134Windows() {
        List<int[]> windows = Transcript.windows(Collections.singletonList(
                new SpeechTurn(1, 0, 3600000, null)), 3600000);
        int end = 0;
        for (int[] range : windows) {
            assertEquals(end, range[0]);
            assertTrue(range[1] - range[0] <= 27000);
            end = range[1];
        }
        assertEquals(3600000, end);
        assertEquals(134, windows.size());
    }

    @Test public void interruptedSessionSkipsCompletedAudio() throws Exception {
        File wav = folder.newFile();
        Files.write(wav.toPath(), WavSample.encode(new short[WavSample.SAMPLES]));
        List<SpeechTurn> turns = Arrays.asList(new SpeechTurn(1, 2000, 3000, null),
                new SpeechTurn(1, 10000, 11000, null));
        boolean[] stop = {false};
        try {
            Transcript.run(engine, 1, wav, "fa", turns, 15000, folder.getRoot(), () -> stop[0],
                    (done, count, processed) -> stop[0] = done == 1);
            fail();
        } catch (InterruptedException expected) {
            assertTrue(stop[0]);
        }
        List<Integer> events = new java.util.ArrayList<>();
        List<TranscriptLine> result = Transcript.run(engine, 1, wav, "fa", turns, 15000, folder.getRoot(),
                () -> false, (done, count, processed) -> {
                    events.add(done);
                    assertEquals(done - 1, processed);
                });
        assertEquals(Arrays.asList(1, 2), events);
        assertEquals(2, result.size());
        assertEquals(1750, result.get(0).startMs);
        assertEquals(9750, result.get(1).startMs);
        TranscriptCheckpoint.clear(folder.getRoot(), 1);
        assertEquals(1, folder.getRoot().list().length);
    }

    @Test public void staleAndTruncatedCheckpointsAreIgnored() throws Exception {
        File wav = folder.newFile();
        List<SpeechTurn> turns = Arrays.asList(new SpeechTurn(1, 2000, 3000, null),
                new SpeechTurn(1, 10000, 11000, null));
        TranscriptCheckpoint part = new TranscriptCheckpoint(folder.getRoot(), 1, wav, "fa", turns);
        List<int[]> ranges = Transcript.windows(turns, 15000);
        List<TranscriptLine> lines = new java.util.ArrayList<>();
        part.save(1, Collections.singletonList(new TranscriptLine(1, 2200, 2300, "جلسه")));
        TranscriptCheckpoint other = new TranscriptCheckpoint(folder.getRoot(), 1, wav, "en", turns);
        assertEquals(0, other.restore(ranges, lines));
        Files.write(new File(folder.getRoot(), "asr-1.part").toPath(), new byte[]{0, 8, 1});
        assertEquals(0, part.restore(ranges, lines));
        assertTrue(lines.isEmpty());
    }

    @Test public void speechIsOffsetAndSilenceDiscarded() throws Exception {
        List<TranscriptLine> result = run(false);
        assertEquals(1, result.size());
        assertEquals("کی", result.get(0).text);
        assertEquals(4750, result.get(0).startMs);
        assertEquals(6650, result.get(0).endMs);
    }

    @Test(expected = InterruptedException.class)
    public void cancellationStopsBeforeInference() throws Exception {
        run(true);
    }
}
