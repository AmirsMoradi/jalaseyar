package com.amirhossein.jalaseyar.ai;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;

public final class VoiceMatch {
    private static final int CAMP_PLUS_V1 = 0x43414D01;
    public static final long UNKNOWN = -1;
    private static final double MIN_SIMILARITY = 0.50;
    private static final double MIN_MARGIN = 0.08;

    private VoiceMatch() {}

    public static byte[] encode(float[] vector) {
        if (vector.length != 512) throw new IllegalArgumentException();
        double norm = 0;
        for (float value : vector) norm += (double) value * value;
        if (!Double.isFinite(norm) || norm <= 0) throw new IllegalArgumentException();
        ByteBuffer bytes = ByteBuffer.allocate(4 + vector.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        bytes.putInt(CAMP_PLUS_V1);
        double length = Math.sqrt(norm);
        for (float value : vector) bytes.putFloat((float) (value / length));
        return bytes.array();
    }

    public static boolean valid(byte[] bytes) {
        if (bytes == null || bytes.length != 4 + 512 * 4) return false;
        ByteBuffer data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (data.getInt() != CAMP_PLUS_V1) return false;
        double norm = 0;
        while (data.hasRemaining()) {
            double v = data.getFloat();
            norm += v * v;
        }
        return Math.abs(norm - 1) < 0.001;
    }

    public static long best(byte[] query, Map<Long, byte[]> selected) {
        if (!valid(query)) return UNKNOWN;
        double top = -2;
        double second = -2;
        long winner = UNKNOWN;
        ByteBuffer a = ByteBuffer.wrap(query).order(ByteOrder.LITTLE_ENDIAN);
        for (Map.Entry<Long, byte[]> entry : selected.entrySet()) {
            byte[] candidate = entry.getValue();
            if (!valid(candidate) || candidate.length != query.length) continue;
            ByteBuffer b = ByteBuffer.wrap(candidate).order(ByteOrder.LITTLE_ENDIAN);
            double similarity = 0;
            for (int i = 4; i < query.length; i += 4) similarity += a.getFloat(i) * b.getFloat(i);
            if (similarity > top) {
                second = top;
                top = similarity;
                winner = entry.getKey();
            } else {
                second = Math.max(second, similarity);
            }
        }
        return top >= MIN_SIMILARITY && top - second >= MIN_MARGIN ? winner : UNKNOWN;
    }
}
