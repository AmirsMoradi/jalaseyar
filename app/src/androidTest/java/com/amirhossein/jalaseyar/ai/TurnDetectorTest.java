package com.amirhossein.jalaseyar.ai;

import com.amirhossein.jalaseyar.audio.WavSample;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Collections;

import static org.junit.Assert.*;

public class TurnDetectorTest {
    private static final int RATE = WavSample.RATE;

    private static byte[] profile(int index) {
        float[] vector = new float[512];
        vector[index] = 1;
        return VoiceMatch.encode(vector);
    }

    private final SpeakerIdentifier engine = new SpeakerIdentifier() {
        public byte[] extract(short[] pcm) {
            return profile(pcm[pcm.length / 2] > 0 ? 1 : 0);
        }

        public void close() {}
    };

    private TurnDetector detector() {
        return new TurnDetector(9, engine, Collections.singletonMap(5L, profile(0)), () -> false);
    }

    @Test public void continuousSpeechSwitchesBetweenSelectedAndUnselectedVoices() throws Exception {
        TurnDetector d = detector();
        float[] speech = new float[10 * RATE];
        for (int i = 5 * RATE; i < speech.length; i++) speech[i] = 0.3f;
        d.speech(RATE, speech, 12 * RATE);
        assertEquals(2, d.turns.size());
        assertEquals(Long.valueOf(5), d.turns.get(0).speakerId);
        assertNull(d.turns.get(1).speakerId);
        assertEquals(1000, d.turns.get(0).startMs);
        assertEquals(d.turns.get(0).endMs, d.turns.get(1).startMs);
        assertEquals(6000, d.turns.get(1).startMs, 500);
        assertEquals(11000, d.turns.get(1).endMs);
    }

    @Test public void excludesSilenceAndClipsLastBlockAtEndOfRecording() throws Exception {
        TurnDetector d = detector();
        d.speech(0, new float[2 * RATE], 4 * RATE);
        d.speech(3 * RATE, new float[RATE + 200], 4 * RATE);
        assertEquals(2, d.turns.size());
        assertEquals(2000, d.turns.get(0).endMs);
        assertEquals(3000, d.turns.get(1).startMs);
        assertEquals(4000, d.turns.get(1).endMs);
    }

    @Test public void shortSpeechAndMissingProfilesAreUnknown() throws Exception {
        TurnDetector d = detector();
        d.speech(0, new float[RATE / 2], RATE);
        assertNull(d.turns.get(0).speakerId);
        TurnDetector empty = new TurnDetector(9, null, Collections.emptyMap(), () -> false);
        empty.speech(0, new float[2 * RATE], 2 * RATE);
        assertNull(empty.turns.get(0).speakerId);
    }

    @Test(expected = InterruptedException.class)
    public void cancelStopsWindowProcessing() throws Exception {
        new TurnDetector(9, engine, Collections.emptyMap(), () -> true)
                .speech(0, new float[RATE], RATE);
    }

    @Test(expected = IOException.class)
    public void truncatedRecordingCannotReplaceResults() throws Exception {
        byte[] wav = WavSample.encode(new short[WavSample.SAMPLES]);
        MeetingAnalyzer.readHeader(new DataInputStream(new ByteArrayInputStream(wav)), wav.length - 2);
    }
}
