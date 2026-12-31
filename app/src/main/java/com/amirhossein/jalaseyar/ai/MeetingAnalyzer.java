package com.amirhossein.jalaseyar.ai;

import android.content.Context;

import com.amirhossein.jalaseyar.audio.WavSample;
import com.amirhossein.jalaseyar.data.local.SpeechTurn;
import com.k2fsa.sherpa.onnx.SileroVadModelConfig;
import com.k2fsa.sherpa.onnx.SpeechSegment;
import com.k2fsa.sherpa.onnx.Vad;
import com.k2fsa.sherpa.onnx.VadModelConfig;

import java.io.BufferedInputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

public final class MeetingAnalyzer {
    private static final int BLOCK = 512;

    private MeetingAnalyzer() {}

    public interface Follow {
        int awaitSamples(int read, List<SpeechTurn> turns) throws IOException, InterruptedException;
    }

    public static List<SpeechTurn> analyze(Context context, long id, File file, String language,
                                           Map<Long, byte[]> profiles,
                                           BooleanSupplier cancelled, IntConsumer progress)
            throws IOException, InterruptedException {
        return analyze(context, id, file, language, profiles, cancelled, progress, null);
    }

    public static List<SpeechTurn> analyze(Context context, long id, File file, String language,
                                           Map<Long, byte[]> profiles, BooleanSupplier cancelled,
                                           IntConsumer progress, Follow follow)
            throws IOException, InterruptedException {
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            int total = 0;
            if (follow == null) total = readHeader(input, file.length());
            else input.readFully(new byte[44]);
            VadModelConfig config = new VadModelConfig();
            config.setSampleRate(WavSample.RATE);
            config.setNumThreads(1);
            boolean persian = !"en".equals(language);
            config.setSileroVadModelConfig(new SileroVadModelConfig(
                    "silero_vad.onnx", persian ? 0.35f : 0.5f, persian ? 0.5f : 0.35f, 0.24f, BLOCK, 10f));
            try (SpeakerIdentifier engine = profiles.isEmpty() ? null : VoiceProfiles.open(context)) {
                TurnDetector detector = new TurnDetector(id, engine, profiles, cancelled);
                Vad vad = new Vad(context.getAssets(), config);
                try {
                    process(input, total, vad, detector, cancelled, progress, follow);
                    return detector.turns;
                } finally {
                    vad.release();
                }
            }
        }
    }

    public static int readHeader(DataInput input, long length) throws IOException {
        ByteBuffer data = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        input.readFully(data.array());
        int bytes = data.getInt(40);
        if (data.getInt(0) != 0x46464952 || data.getInt(8) != 0x45564157 ||
                data.getInt(12) != 0x20746d66 || data.getInt(16) != 16 ||
                data.getShort(20) != 1 || data.getShort(22) != 1 || data.getInt(24) != WavSample.RATE ||
                data.getShort(34) != 16 || data.getInt(36) != 0x61746164 ||
                bytes < 2 || bytes % 2 != 0 || bytes != length - 44) throw new IOException();
        return bytes / 2;
    }

    private static void process(DataInputStream input, int total, Vad vad, TurnDetector detector,
                                BooleanSupplier cancelled, IntConsumer progress, Follow follow)
            throws IOException, InterruptedException {
        ByteBuffer bytes = ByteBuffer.allocate(BLOCK * 2).order(ByteOrder.LITTLE_ENDIAN);
        float[] frame = new float[BLOCK];
        int last = -1;
        int continuous = 0;
        boolean finished = follow == null;
        for (int read = 0; !finished || read < total; ) {
            if (!finished && total - read < BLOCK) {
                int available = follow.awaitSamples(read, detector.turns);
                finished = available < 0;
                total = Math.abs(available);
                if (total <= read) throw new IOException();
            }
            if (cancelled.getAsBoolean()) throw new InterruptedException();
            int count = Math.min(BLOCK, total - read);
            input.readFully(bytes.array(), 0, count * 2);
            for (int i = 0; i < count; i++) frame[i] = bytes.getShort(i * 2) / 32768f;
            Arrays.fill(frame, count, BLOCK, 0f);
            vad.acceptWaveform(frame);
            read += count;
            continuous = vad.isSpeechDetected() ? continuous + BLOCK : 0;
            if ((finished && read == total) || continuous >= WavSample.RATE * 14) {
                vad.flush();
                continuous = 0;
            }
            while (!vad.empty()) {
                SpeechSegment speech = vad.front();
                vad.pop();
                detector.speech(speech.getStart(), speech.getSamples(), total);
            }
            int percent = (int) (read * 99L / total);
            if (finished && percent != last) {
                last = percent;
                progress.accept(percent);
            }
        }
    }
}
