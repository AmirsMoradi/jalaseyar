package com.amirhossein.jalaseyar.audio;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.CancellationException;
import java.util.function.IntConsumer;

public final class SampleRecorder {
    public static final class Silent extends IOException {}

    private volatile boolean cancelled;

    public void cancel() {
        cancelled = true;
    }

    @SuppressLint("MissingPermission")
    public short[] record(int seconds, IntConsumer progress) throws IOException {
        if (seconds < 1 || seconds > WavSample.SECONDS) throw new IllegalArgumentException();
        int channel = AudioFormat.CHANNEL_IN_MONO;
        int format = AudioFormat.ENCODING_PCM_16BIT;
        int min = AudioRecord.getMinBufferSize(WavSample.RATE, channel, format);
        if (min <= 0) throw new IOException();
        AudioRecord mic = new AudioRecord(MediaRecorder.AudioSource.MIC, WavSample.RATE,
                channel, format, Math.max(min, 6400));
        short[] pcm = new short[seconds * WavSample.RATE];
        try {
            if (cancelled) throw new CancellationException();
            mic.startRecording();
            if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IOException();
            int pos = 0;
            while (pos < pcm.length) {
                if (cancelled) throw new CancellationException();
                int n = mic.read(pcm, pos, Math.min(1600, pcm.length - pos));
                if (n <= 0) throw new IOException();
                pos += n;
                progress.accept(pos / 1600);
            }
        } finally {
            mic.release();
        }
        int audible = 0;
        for (short value : pcm) {
            if (Math.abs((int) value) > 100) audible++;
        }
        if (audible < 1600) throw new Silent();
        return pcm;
    }

    public File capture(File directory, IntConsumer progress) throws IOException {
        short[] pcm = record(WavSample.SECONDS, progress);
        File file = File.createTempFile("sample_", ".wav", directory);
        try {
            Files.write(file.toPath(), WavSample.encode(pcm));
            return file;
        } catch (IOException e) {
            file.delete();
            throw e;
        }
    }
}
