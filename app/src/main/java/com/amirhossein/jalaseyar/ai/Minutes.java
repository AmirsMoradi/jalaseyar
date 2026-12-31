package com.amirhossein.jalaseyar.ai;

import com.amirhossein.jalaseyar.data.local.SpeechTurn;
import com.amirhossein.jalaseyar.data.local.TranscriptLine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

public final class Minutes {
    public static final int SUMMARY = 0, DECISION = 1, TASK = 2, OPEN = 3, MARKED = 4;

    public static final class Entry {
        public final int type, start, end;
        public final String text, owner, due;

        public Entry(int type, int start, int end, String text, String owner, String due) {
            this.type = type;
            this.start = start;
            this.end = end;
            this.text = text;
            this.owner = owner;
            this.due = due;
        }
    }

    private static final class Source {
        final TranscriptLine line;
        final String text, prompt;

        Source(TranscriptLine line, String text, boolean marked) {
            this.line = line;
            this.text = text;
            this.prompt = (marked ? "* " : "") + text;
        }
    }

    private final List<Source> sources = new ArrayList<>();
    private final List<Entry> items = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
    private final List<String> attendees;
    private final boolean english;
    private final String signature;

    public Minutes(List<TranscriptLine> lines, List<SpeechTurn> turns, Map<Long, String> names,
                   String markers, String language) {
        attendees = new ArrayList<>(names.values());
        english = "en".equals(language);
        Set<Integer> marked = markedLines(lines, markers);
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        digest.update((language + "/" + markers).getBytes(StandardCharsets.UTF_8));
        for (TranscriptLine line : lines) {
            Long speaker = Transcript.speaker(line, turns);
            String name = speaker == null ? null : names.get(speaker);
            boolean flag = marked.contains(line.startMs);
            digest.update(("\n" + line.startMs + "/" + line.endMs + "/" + name + "/" + line.text)
                    .getBytes(StandardCharsets.UTF_8));
            if (flag) add(new Entry(MARKED, line.startMs, line.endMs, line.text, "", ""));
            String text = Transcript.clean(line.text);
            while (!text.isEmpty()) {
                int end = Math.min(text.length(), 1000);
                if (text.length() > end) {
                    int space = text.lastIndexOf(' ', end);
                    if (space >= 500) end = space;
                    if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
                }
                sources.add(new Source(line, text.substring(0, end), flag));
                text = text.substring(end).trim();
            }
        }
        signature = java.util.Base64.getEncoder().encodeToString(digest.digest());
    }

    public String signature() { return signature; }

    private static Set<Integer> markedLines(List<TranscriptLine> lines, String markers) {
        Set<Integer> result = new HashSet<>();
        if (markers == null) return result;
        for (String mark : markers.split(",")) {
            try {
                int ms = Integer.parseInt(mark);
                int closest = -1, best = 5001;
                for (TranscriptLine line : lines) {
                    int distance = Math.max(0, Math.max(line.startMs - ms, ms - line.endMs));
                    if (distance < best) {
                        closest = line.startMs;
                        best = distance;
                    }
                    if (line.startMs > ms) break;
                }
                if (closest >= 0) result.add(closest);
            } catch (NumberFormatException ignored) {
            }
        }
        return result;
    }

    public List<Entry> generate(Summarizer model, BooleanSupplier cancelled, IntConsumer progress)
            throws IOException, InterruptedException {
        if (sources.isEmpty()) throw new IOException();
        for (int i = 0; i < sources.size();) {
            int end = i, chars = 0;
            while (end < sources.size() && end - i < 24) {
                int n = sources.get(end).prompt.length();
                if (end > i && chars + n > 3300) break;
                chars += n;
                end++;
            }
            batch(model, i, end, cancelled, progress);
            i = end;
        }
        items.sort((a, b) -> Integer.compare(a.type, b.type));
        return items;
    }

    private void batch(Summarizer model, int from, int to, BooleanSupplier cancelled, IntConsumer progress)
            throws IOException, InterruptedException {
        if (cancelled.getAsBoolean()) throw new InterruptedException();
        List<String> input = new ArrayList<>();
        for (int i = from; i < to; i++) input.add(sources.get(i).prompt);
        String answer = model.complete(OfflinePrompt.build(input, english), OfflinePrompt.rules(input.size()));
        if (cancelled.getAsBoolean()) throw new InterruptedException();
        if (answer.isEmpty() && to - from > 1) {
            int mid = (from + to) / 2;
            batch(model, from, mid, cancelled, progress);
            batch(model, mid, to, cancelled, progress);
            return;
        }
        String[] parts = answer.trim().split("\n");
        if (parts.length != 4) throw new IOException();
        String summary = field(parts[0], "Summary: ");
        if (summary.length() < 2 || summary.length() > 900 || summary.contains("｜")
                || (!english && !summary.matches(".*[آ-ی].*"))) throw new IOException();
        if (!english && summary.matches("^(سلام|صبح بخیر|خداحافظ|ممنون).{0,20}$")) {
            String replacement = "";
            for (int i = from; i < to; i++) {
                String text = sources.get(i).text;
                if (!text.matches("^(سلام|صبح بخیر|خداحافظ|ممنون).*") && text.length() > replacement.length()) {
                    replacement = text;
                }
            }
            if (!replacement.isEmpty()) summary = replacement;
        }
        add(new Entry(SUMMARY, sources.get(from).line.startMs, sources.get(to - 1).line.endMs,
                summary, "", ""));
        for (String id : field(parts[1], "Decisions: ").split(",")) select(DECISION, id, from, to);
        for (String task : field(parts[2], "Tasks: ").split(";")) select(TASK, task, from, to);
        for (String id : field(parts[3], "Open: ").split(",")) select(OPEN, id, from, to);
        if (!english) {
            for (int i = from; i < to; i++) {
                Source source = sources.get(i);
                String id = Integer.toString(i - from + 1);
                if (PersianEvidence.decision(source.text)) select(DECISION, id, from, to);
                if (PersianEvidence.unresolved(source.text)) select(OPEN, id, from, to);
                if (!PersianEvidence.owner(source.text, attendees).isEmpty()) select(TASK, id + "|-|-", from, to);
            }
        }
        progress.accept(100 * to / sources.size());
    }

    private static String field(String line, String prefix) throws IOException {
        if (!line.startsWith(prefix)) throw new IOException();
        return line.substring(prefix.length()).trim();
    }

    private void select(int type, String record, int from, int to) throws IOException {
        if (record.equals("-")) return;
        String[] parts = record.split("\\|", -1);
        if (parts.length != (type == TASK ? 3 : 1)) throw new IOException();
        int index = from + Integer.parseInt(parts[0].trim()) - 1;
        if (index < from || index >= to) throw new IOException();
        Source source = sources.get(index);
        String owner = type == TASK ? quote(source.text, parts[1]) : "";
        String due = type == TASK ? quote(source.text, parts[2]) : "";
        if (!english) {
            if (type == OPEN && !PersianEvidence.unresolved(source.text)
                    && !source.text.contains("؟") && !source.text.contains("?")) return;
            if (type == DECISION && !PersianEvidence.decision(source.text)) return;
            if (type == TASK) {
                if (!PersianEvidence.assignment(source.text) && owner.isEmpty() && due.isEmpty()) return;
                String explicit = PersianEvidence.owner(source.text, attendees);
                if (!explicit.isEmpty()) owner = explicit;
                if (due.isEmpty()) due = PersianEvidence.deadline(source.text);
            }
        }
        add(new Entry(type, source.line.startMs, source.line.endMs, source.text, owner, due));
    }

    private static String quote(String source, String value) {
        String clean = Transcript.clean(value);
        if (clean.isEmpty() || clean.equals("-") || clean.length() > 80) return "";
        for (int pos = source.indexOf(clean); pos >= 0; pos = source.indexOf(clean, pos + 1)) {
            int end = pos + clean.length();
            if (pos > 0 && Character.isLetterOrDigit(source.charAt(pos - 1))) continue;
            if (end < source.length() && Character.isLetterOrDigit(source.charAt(end))) continue;
            return clean;
        }
        return "";
    }

    private void add(Entry item) {
        if (seen.add(item.type + "/" + item.start + "/" + item.text)) items.add(item);
    }
}
