package com.amirhossein.jalaseyar.ai;

import com.amirhossein.jalaseyar.data.local.SpeechTurn;
import com.amirhossein.jalaseyar.data.local.TranscriptLine;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;

public final class TranscriptCheckpoint {
    private final File file, temp;
    private final long id;
    private final String source;
    private final List<SpeechTurn> turns;

    public TranscriptCheckpoint(File directory, long id, File audio, String language, List<SpeechTurn> turns) {
        this.id = id;
        this.turns = turns;
        source = "whisper-v1/" + language + "/" + audio.getName() + "/" + audio.length() + "/" + audio.lastModified();
        file = path(directory, id);
        temp = new File(file.getPath() + ".tmp");
    }

    private static File path(File directory, long id) {
        return new File(directory, "asr-" + id + ".part");
    }

    public static void clear(File directory, long id) {
        File file = path(directory, id);
        file.delete();
        new File(file.getPath() + ".tmp").delete();
    }

    int restore(List<int[]> ranges, List<TranscriptLine> lines) {
        if (!file.isFile()) return 0;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            if (!source.equals(in.readUTF()) || in.readInt() != turns.size()) throw new IOException();
            for (SpeechTurn turn : turns) {
                if (in.readInt() != turn.startMs || in.readInt() != turn.endMs) throw new IOException();
            }
            int done = in.readInt();
            if (done < 1 || done >= ranges.size()) throw new IOException();
            int end = ranges.get(done - 1)[1];
            int size = in.readInt();
            if (size < 0 || size > end) throw new IOException();
            int previous = 0;
            for (int i = 0; i < size; i++) {
                TranscriptLine line = new TranscriptLine(id, in.readInt(), in.readInt(), in.readUTF());
                if (line.startMs < previous || line.endMs <= line.startMs || line.endMs > end
                        || line.text.trim().isEmpty()) throw new IOException();
                lines.add(line);
                previous = line.endMs;
            }
            if (in.read() != -1) throw new IOException();
            return done;
        } catch (IOException e) {
            lines.clear();
            file.delete();
            return 0;
        }
    }

    void save(int done, List<TranscriptLine> lines) {
        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(temp)))) {
                out.writeUTF(source);
                out.writeInt(turns.size());
                for (SpeechTurn turn : turns) {
                    out.writeInt(turn.startMs);
                    out.writeInt(turn.endMs);
                }
                out.writeInt(done);
                out.writeInt(lines.size());
                for (TranscriptLine line : lines) {
                    out.writeInt(line.startMs);
                    out.writeInt(line.endMs);
                    out.writeUTF(line.text);
                }
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            temp.delete();
        }
    }
}
