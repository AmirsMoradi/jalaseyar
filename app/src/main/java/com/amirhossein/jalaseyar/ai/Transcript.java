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
        try (Session session = new Session(engine, id, file, language, directory, "accurate", cancelled)) {
            return session.finish(turns, duration, progress);
        }
    }

    public static final class Session implements AutoCloseable {
        private final Transcriber engine;
        private final long id;
        private final File file, directory;
        private final String language, mode;
        private final BooleanSupplier cancelled;
        private final RandomAccessFile wav;
        private final byte[] raw = new byte[MAX_MS * 32];
        private final ByteBuffer pcm = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        private final List<TranscriptLine> result = new ArrayList<>();
        private final List<int[]> prefix = new ArrayList<>();
        private int next;

        public Session(Transcriber engine, long id, File file, String language, File directory,
                       String mode, BooleanSupplier cancelled) throws IOException {
            this.engine = engine;
            this.id = id;
            this.file = file;
            this.language = language;
            this.directory = directory;
            this.mode = mode;
            this.cancelled = cancelled;
            wav = new RandomAccessFile(file, "r");
        }

        public int follow(List<SpeechTurn> turns, int duration) throws IOException, InterruptedException {
            List<int[]> ranges = windows(turns, duration);
            while (prefix.size() + 1 < ranges.size()) {
                int[] range = ranges.get(prefix.size());
                if (range[1] > duration - PADDING) break;
                decode(range, turns);
                prefix.add(range);
            }
            return prefix.size();
        }

        private boolean matches(List<int[]> ranges) {
            if (prefix.size() > ranges.size()) return false;
            for (int i = 0; i < prefix.size(); i++) {
                if (!java.util.Arrays.equals(prefix.get(i), ranges.get(i))) return false;
            }
            return true;
        }

        public List<TranscriptLine> finish(List<SpeechTurn> turns, int duration, Progress progress)
                throws IOException, InterruptedException {
            wav.seek(0);
            if (MeetingAnalyzer.readHeader(wav, wav.length()) / 16 != duration) throw new IOException();
            List<int[]> ranges = windows(turns, duration);
            String key = "accurate".equals(mode) ? language : language + "/" + mode;
            TranscriptCheckpoint checkpoint = new TranscriptCheckpoint(directory, id, file, key, turns);
            if (!matches(ranges)) {
                result.clear();
                prefix.clear();
                next = 0;
            }
            int restored = prefix.size();
            if (restored == 0) restored = checkpoint.restore(ranges, result);
            else if (restored < ranges.size()) checkpoint.save(restored, result);
            progress.update(restored, ranges.size(), 0);
            for (int index = restored; index < ranges.size(); index++) {
                decode(ranges.get(index), turns);
                int done = index + 1;
                if (done < ranges.size()) checkpoint.save(done, result);
                progress.update(done, ranges.size(), done - restored);
            }
            return result;
        }

        private void decode(int[] range, List<SpeechTurn> turns) throws IOException, InterruptedException {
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
        }

        @Override public void close() throws IOException {
            wav.close();
        }
    }
}
