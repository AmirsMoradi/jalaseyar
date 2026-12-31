package com.amirhossein.jalaseyar.ai;

import android.content.res.AssetManager;

import com.amirhossein.jalaseyar.data.local.TranscriptLine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class WhisperTranscriber implements Transcriber {
    static {
        boolean loaded = false;
        if ("arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS[0])) {
            try {
                System.loadLibrary("jalase_cpu");
                if (fastArm()) {
                    System.loadLibrary("jalase_fast");
                    loaded = true;
                }
            } catch (UnsatisfiedLinkError ignored) {
            }
        }
        if (!loaded) System.loadLibrary("jalase_asr");
    }

    private static native boolean fastArm();

    private long handle;
    private final int beam;
    private int threads = 4;

    public WhisperTranscriber(AssetManager assets) throws IOException {
        this(assets, 5, false);
    }

    public WhisperTranscriber(AssetManager assets, int beam, boolean draft) throws IOException {
        this.beam = beam;
        handle = open(assets, draft);
        if (handle == 0) throw new IOException();
    }

    public void threads(int count) {
        threads = count;
    }

    @Override public List<TranscriptLine> decode(long id, int offsetMs, float[] audio, String language)
            throws IOException, InterruptedException {
        byte[] bytes = recognize(handle, audio, "en".equals(language), beam, threads);
        if (bytes == null) throw new IOException();
        List<TranscriptLine> result = new ArrayList<>();
        for (String line : new String(bytes, StandardCharsets.UTF_8).split("\n")) {
            if (line.isEmpty()) continue;
            String[] fields = line.split("\t", 3);
            if (fields.length != 3) throw new IOException();
            result.add(new TranscriptLine(id, offsetMs + Integer.parseInt(fields[0]),
                    offsetMs + Integer.parseInt(fields[1]), fields[2]));
        }
        return result;
    }

    @Override public synchronized void cancel() {
        if (handle != 0) abort(handle);
    }

    @Override public synchronized void close() {
        if (handle != 0) release(handle);
        handle = 0;
    }

    private static native long open(AssetManager assets, boolean draft);
    private static native byte[] recognize(long ptr, float[] samples, boolean english, int beam, int threads);
    private static native void abort(long ptr);
    private static native void release(long ptr);
}
