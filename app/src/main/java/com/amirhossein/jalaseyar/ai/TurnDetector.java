package com.amirhossein.jalaseyar.ai;

import com.amirhossein.jalaseyar.audio.WavSample;
import com.amirhossein.jalaseyar.data.local.SpeechTurn;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

final class TurnDetector {
    private static final int RATE = WavSample.RATE;
    private static final int WINDOW = RATE * 5 / 2;
    private final long meeting;
    private final SpeakerIdentifier engine;
    private final Map<Long, byte[]> profiles;
    private final BooleanSupplier cancelled;
    final List<SpeechTurn> turns = new ArrayList<>();

    TurnDetector(long meeting, SpeakerIdentifier engine, Map<Long, byte[]> profiles, BooleanSupplier cancelled) {
        this.meeting = meeting;
        this.engine = engine;
        this.profiles = profiles;
        this.cancelled = cancelled;
    }

    void speech(int offset, float[] samples, int total) throws IOException, InterruptedException {
        int n = Math.min(samples.length, total - offset);
        if (n < RATE / 5) return;
        int width = Math.min(n, WINDOW);
        int span = n - width;
        int steps = span < RATE / 2 ? 0 : (span + RATE - 1) / RATE;
        long previous = VoiceMatch.UNKNOWN;
        int start = 0;
        for (int i = 0; i <= steps; i++) {
            if (cancelled.getAsBoolean()) throw new InterruptedException();
            int left = steps == 0 ? 0 : (int) ((long) i * span / steps);
            long speaker = VoiceMatch.UNKNOWN;
            if (engine != null && width >= RATE) {
                int size = steps == 0 ? n : width;
                short[] pcm = new short[size];
                for (int k = 0; k < size; k++) pcm[k] = (short) Math.round(samples[left + k] * 32768f);
                speaker = engine.identify(pcm, profiles);
            }
            if (i > 0 && speaker != previous) {
                int boundary = width / 2 + (int) ((2L * i - 1) * span / (2 * steps));
                append(offset + start, offset + boundary, previous);
                start = boundary;
            }
            previous = speaker;
        }
        append(offset + start, offset + n, previous);
    }

    private void append(int begin, int end, long speaker) {
        int from = begin / 16;
        int to = end / 16;
        if (!turns.isEmpty()) from = Math.max(from, turns.get(turns.size() - 1).endMs);
        if (to > from) turns.add(new SpeechTurn(meeting, from, to,
                speaker == VoiceMatch.UNKNOWN ? null : speaker));
    }
}
