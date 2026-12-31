package com.amirhossein.jalaseyar.ai;

import com.amirhossein.jalaseyar.data.local.SpeechTurn;
import com.amirhossein.jalaseyar.data.local.TranscriptLine;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

public final class Transcript {
    private static final Pattern MARKS = Pattern.compile("[\\p{M}\\u200c\\u200d\\u0640\\s]+");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final int MAX_MS = 27000;
    private static final int PADDING = 650;

    public interface Progress {
        void update(int done, int total, int processedNow);
    }

    private Transcript() {}

    public static String clean(String text) {
        return SPACES.matcher(Normalizer.normalize(text, Normalizer.Form.NFC)
                .replace('ي', 'ی').replace('ك', 'ک').replace('ى', 'ی')
                .replace("ۀ", "هٔ").trim()).replaceAll(" ");
    }

    public static String key(String text) {
        return MARKS.matcher(clean(text).toLowerCase(Locale.ROOT)).replaceAll("");
    }

    public static Long speaker(TranscriptLine line, List<SpeechTurn> turns) {
        if (line.manualSpeaker) return line.speakerId;
        int left = 0, right = turns.size();
        while (left < right) {
            int mid = (left + right) >>> 1;
            if (turns.get(mid).endMs <= line.startMs) left = mid + 1;
            else right = mid;
        }
        Map<Long, Integer> durations = new HashMap<>();
        int total = 0;
        for (int i = left; i < turns.size(); i++) {
            SpeechTurn t = turns.get(i);
            if (t.startMs >= line.endMs) break;
            int ms = Math.min(t.endMs, line.endMs) - Math.max(t.startMs, line.startMs);
            total += ms;
            durations.merge(t.speakerId, ms, Integer::sum);
        }
        for (Map.Entry<Long, Integer> e : durations.entrySet()) {
            if (e.getValue() > total / 2) return e.getKey();
        }
        return null;
    }

    static List<int[]> windows(List<SpeechTurn> turns, int duration) {
        List<int[]> ranges = new ArrayList<>();
        int start = -1, end = 0;
        for (SpeechTurn turn : turns) {
            int a = Math.max(0, turn.startMs - PADDING);
            int b = Math.min(duration, turn.endMs + PADDING);
            if (start >= 0 && (b - start > MAX_MS || a - end > 2500)) {
                if (a < end) a = end = (end + a) / 2;
                ranges.add(new int[]{start, end});
                start = -1;
            }
            if (start < 0) start = a;
            end = b;
            while (end - start > MAX_MS) {
                int split = start + Math.min(MAX_MS, (end - start) / 2);
                ranges.add(new int[]{start, split});
                start = split;
            }
        }
        if (start >= 0 && end > start) ranges.add(new int[]{start, end});
        return ranges;
    }

    public static List<TranscriptLine> run(Transcriber engine, long id, File file, String language,
                                           List<SpeechTurn> turns, int duration,
                                           File directory, BooleanSupplier cancelled, Progress progress)
            throws IOException, InterruptedException {
        List<TranscriptLine> result = new ArrayList<>();
        List<int[]> ranges = windows(turns, duration);
        TranscriptCheckpoint checkpoint = new TranscriptCheckpoint(directory, id, file, language, turns);
        int next = 0, restored = checkpoint.restore(ranges, result);
        progress.update(restored, ranges.size(), 0);
        try (RandomAccessFile wav = new RandomAccessFile(file, "r")) {
            int total = MeetingAnalyzer.readHeader(wav, wav.length());
            if (total / 16 != duration) throw new IOException();
            byte[] raw = new byte[MAX_MS * 32];
            ByteBuffer pcm = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
            for (int index = restored; index < ranges.size(); index++) {
                int[] range = ranges.get(index);
                if (cancelled.getAsBoolean()) throw new InterruptedException();
                int start = range[0], end = range[1];
                wav.seek(44L + start * 32L);
                float[] audio = new float[(end - start) * 16];
                wav.readFully(raw, 0, audio.length * 2);
                for (int i = 0; i < audio.length; i++) audio[i] = pcm.getShort(i * 2) / 32768f;
                List<TranscriptLine> batch = engine.decode(id, start, audio, language);
                for (TranscriptLine line : batch) {
                    line.text = clean(line.text);
                    if (line.text.isEmpty()) continue;
                    line.startMs = Math.max(line.startMs, start);
                    line.endMs = Math.min(line.endMs, end);
                    if (line.endMs <= line.startMs) continue;
                    while (next < turns.size() && turns.get(next).endMs <= line.startMs) next++;
                    if (next >= turns.size() || turns.get(next).startMs >= line.endMs) continue;
                    result.add(line);
                    start = line.endMs;
                }
                int done = index + 1;
                if (done < ranges.size()) checkpoint.save(done, result);
                progress.update(done, ranges.size(), done - restored);
            }
        }
        return result;
    }
}
