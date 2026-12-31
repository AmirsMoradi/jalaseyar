package com.amirhossein.jalaseyar.ai;

import com.amirhossein.jalaseyar.data.local.TranscriptLine;

import java.io.IOException;
import java.util.List;

public interface Transcriber extends AutoCloseable {
    List<TranscriptLine> decode(long id, int offsetMs, float[] samples, String language)
            throws IOException, InterruptedException;

    void cancel();

    @Override void close();
}
