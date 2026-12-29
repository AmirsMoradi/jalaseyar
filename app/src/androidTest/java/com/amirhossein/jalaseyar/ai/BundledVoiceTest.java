package com.amirhossein.jalaseyar.ai;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.amirhossein.jalaseyar.BuildConfig;
import com.amirhossein.jalaseyar.audio.WavSample;

import org.junit.Test;

import java.util.Collections;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

public class BundledVoiceTest {
    @Test
    public void persianSilenceProducesNoTurns() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        java.io.File file = java.io.File.createTempFile("silence", ".wav", context.getCacheDir());
        try {
            java.nio.file.Files.write(file.toPath(), WavSample.encode(new short[WavSample.SAMPLES]));
            assertTrue(MeetingAnalyzer.analyze(context, 1, file, "fa", Collections.emptyMap(),
                    () -> false, value -> {}).isEmpty());
        } finally {
            file.delete();
        }
    }

    @Test
    public void loadsModelWithoutFilePicker() throws Exception {
        assumeTrue(BuildConfig.BUNDLED_VOICE);
        Context context = ApplicationProvider.getApplicationContext();
        assertTrue(VoiceProfiles.installed(context));
        short[] pcm = new short[WavSample.RATE * 5];
        Random random = new Random(17);
        for (int i = 0; i < pcm.length; i++) pcm[i] = (short) (random.nextInt(4096) - 2048);
        assertEquals(VoiceMatch.UNKNOWN, VoiceProfiles.identify(context, pcm, Collections.emptyMap()));
    }
}
