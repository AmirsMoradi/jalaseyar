package com.amirhossein.jalaseyar.ai;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class VoiceMatchTest {
    private static byte[] vector(float first, float second) {
        float[] data = new float[512];
        data[0] = first;
        data[1] = second;
        return VoiceMatch.encode(data);
    }

    @Test
    public void onlySelectedPeopleCanMatch() {
        Map<Long, byte[]> chosen = new HashMap<>();
        chosen.put(10L, vector(1, 0));
        chosen.put(11L, vector(0, 1));
        assertEquals(11L, VoiceMatch.best(vector(0, 10), chosen));
        chosen.remove(11L);
        assertEquals(VoiceMatch.UNKNOWN, VoiceMatch.best(vector(0, 10), chosen));
    }

    @Test
    public void ambiguousOrMissingEvidenceReturnsUnknown() {
        byte[] query = vector(1, 0);
        Map<Long, byte[]> chosen = new HashMap<>();
        chosen.put(10L, vector(1, 0));
        chosen.put(11L, vector(1, 0.1f));
        assertEquals(VoiceMatch.UNKNOWN, VoiceMatch.best(query, chosen));
        assertEquals(VoiceMatch.UNKNOWN, VoiceMatch.best(query, Collections.emptyMap()));
        assertFalse(VoiceMatch.valid(new byte[2052]));
        assertFalse(VoiceMatch.valid(null));
    }
}
