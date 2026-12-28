package com.amirhossein.jalaseyar.ai;

import java.io.IOException;
import java.util.Map;

public interface SpeakerIdentifier extends AutoCloseable {
    byte[] extract(short[] pcm) throws IOException;

    default long identify(short[] pcm, Map<Long, byte[]> selected) throws IOException {
        return VoiceMatch.best(extract(pcm), selected);
    }

    @Override
    void close();
}
