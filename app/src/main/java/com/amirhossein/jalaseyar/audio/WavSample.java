package com.amirhossein.jalaseyar.audio;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

public final class WavSample {
    public static final int RATE = 16000;
    public static final int SECONDS = 15;
    public static final int SAMPLES = RATE * SECONDS;

    private WavSample() {}

    public static byte[] encode(short[] samples) {
        if (samples.length != SAMPLES) throw new IllegalArgumentException();
        int bytes = SAMPLES * 2;
        ByteBuffer out = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN);
        out.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + bytes);
        out.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16);
        out.putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * 2);
        out.putShort((short) 2).putShort((short) 16);
        out.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(bytes);
        out.asShortBuffer().put(samples);
        return out.array();
    }
}
