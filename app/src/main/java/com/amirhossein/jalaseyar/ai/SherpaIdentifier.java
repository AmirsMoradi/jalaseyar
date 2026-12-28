package com.amirhossein.jalaseyar.ai;

import android.content.res.AssetManager;

import com.amirhossein.jalaseyar.audio.WavSample;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor;
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig;

import java.io.File;
import java.io.IOException;

public final class SherpaIdentifier implements SpeakerIdentifier {
    private final SpeakerEmbeddingExtractor extractor;

    SherpaIdentifier(File model) throws IOException {
        this(null, model.getAbsolutePath());
    }

    SherpaIdentifier(AssetManager assets, String path) throws IOException {
        if (assets == null && !new File(path).isFile()) throw new IOException();
        SpeakerEmbeddingExtractorConfig config = new SpeakerEmbeddingExtractorConfig(
                path, 2, false, "cpu");
        extractor = new SpeakerEmbeddingExtractor(assets, config);
        if (extractor.dim() != 512) {
            extractor.release();
            throw new IOException();
        }
    }

    @Override
    public byte[] extract(short[] pcm) throws IOException {
        if (pcm.length < WavSample.RATE || pcm.length > WavSample.SAMPLES) throw new IOException();
        float[] samples = new float[pcm.length];
        for (int i = 0; i < pcm.length; i++) samples[i] = pcm[i] / 32768f;
        OnlineStream stream = extractor.createStream();
        try {
            stream.acceptWaveform(samples, WavSample.RATE);
            stream.inputFinished();
            if (!extractor.isReady(stream)) throw new IOException();
            float[] vector = extractor.compute(stream);
            if (vector == null || vector.length != 512) throw new IOException();
            return VoiceMatch.encode(vector);
        } finally {
            stream.release();
        }
    }

    @Override
    public void close() {
        extractor.release();
    }
}
