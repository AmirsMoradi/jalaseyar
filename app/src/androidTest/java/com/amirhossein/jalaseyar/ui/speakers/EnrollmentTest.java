package com.amirhossein.jalaseyar.ui.speakers;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.amirhossein.jalaseyar.audio.WavSample;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;

@RunWith(AndroidJUnit4.class)
public class EnrollmentTest {
    @Test
    public void equivalentNamesAndCodesMatch() {
        assertEquals("علی کاظمی", Personnel.normalize(" علي كاظمي "));
        assertEquals("A007", Personnel.normalize("a۰٠۷"));
    }

    @Test
    public void sampleIsFifteenSecondsOfMonoPcm() {
        short[] pcm = new short[240000];
        pcm[0] = 1234;
        pcm[239999] = -1234;
        byte[] bytes = WavSample.encode(pcm);
        ByteBuffer data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals("RIFF", new String(bytes, 0, 4, StandardCharsets.US_ASCII));
        assertEquals("WAVE", new String(bytes, 8, 4, StandardCharsets.US_ASCII));
        assertEquals(480044, bytes.length);
        assertEquals(1, data.getShort(20));
        assertEquals(1, data.getShort(22));
        assertEquals(16000, data.getInt(24));
        assertEquals(16, data.getShort(34));
        assertEquals(480000, data.getInt(40));
        assertEquals(1234, data.getShort(44));
        assertEquals(-1234, data.getShort(bytes.length - 2));
    }
}
