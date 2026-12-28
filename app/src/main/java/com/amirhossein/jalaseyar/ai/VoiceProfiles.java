package com.amirhossein.jalaseyar.ai;

import android.content.Context;
import android.net.Uri;

import com.amirhossein.jalaseyar.BuildConfig;
import com.amirhossein.jalaseyar.audio.WavSample;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.SpeakerDao;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Map;

public final class VoiceProfiles {
    private static final String MODEL_NAME = "campplus-v1.onnx";
    private static final long MODEL_SIZE = 29596979;
    private static final String SHA256 = "98daf9bcf1c8abf3db374fec4c27a5eda7c58705bb3f180d057b085a72a88bb5";

    private VoiceProfiles() {}

    private static File model(Context context) {
        return new File(context.getFilesDir(), MODEL_NAME);
    }

    public static boolean installed(Context context) {
        return BuildConfig.BUNDLED_VOICE || model(context).length() == MODEL_SIZE;
    }

    private static SpeakerIdentifier open(Context context) throws IOException {
        return BuildConfig.BUNDLED_VOICE
                ? new SherpaIdentifier(context.getAssets(), MODEL_NAME)
                : new SherpaIdentifier(model(context));
    }

    public static synchronized void install(Context context, Uri uri) throws IOException {
        File temp = File.createTempFile("import_", ".onnx", context.getFilesDir());
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = context.getContentResolver().openInputStream(uri);
                 FileOutputStream output = new FileOutputStream(temp)) {
                if (input == null) throw new IOException();
                byte[] buffer = new byte[65536];
                long total = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > MODEL_SIZE) throw new IOException();
                    digest.update(buffer, 0, count);
                    output.write(buffer, 0, count);
                }
                if (total != MODEL_SIZE) throw new IOException();
            }
            StringBuilder hash = new StringBuilder();
            for (byte b : digest.digest()) hash.append(String.format(Locale.ROOT, "%02x", b & 255));
            if (!SHA256.contentEquals(hash)) throw new IOException();
            try (SpeakerIdentifier ignored = new SherpaIdentifier(temp)) {
                Files.move(temp.toPath(), model(context).toPath(), StandardCopyOption.ATOMIC_MOVE);
            }
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        } finally {
            temp.delete();
        }
    }

    private static short[] readSample(String path) throws IOException {
        File file = new File(path);
        if (file.length() != 44 + 2 * WavSample.SAMPLES) throw new IOException();
        ByteBuffer data = ByteBuffer.wrap(Files.readAllBytes(file.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        if (data.getInt(0) != 0x46464952 || data.getInt(8) != 0x45564157 ||
                data.getShort(20) != 1 || data.getShort(22) != 1 || data.getInt(24) != WavSample.RATE ||
                data.getShort(34) != 16 || data.getInt(36) != 0x61746164 ||
                data.getInt(40) != WavSample.SAMPLES * 2) throw new IOException();
        short[] pcm = new short[WavSample.SAMPLES];
        data.position(44);
        data.asShortBuffer().get(pcm);
        return pcm;
    }

    public static synchronized byte[] enroll(Context context, String path) throws IOException {
        try (SpeakerIdentifier identifier = open(context)) {
            return identifier.extract(readSample(path));
        }
    }

    public static synchronized int prepare(Context context) throws IOException {
        SpeakerDao dao = AppDatabase.getInstance(context).speakers();
        int failed = 0;
        try (SpeakerIdentifier identifier = open(context)) {
            for (SpeakerEntity person : dao.withSample()) {
                if (VoiceMatch.valid(person.voiceEmbedding)) continue;
                try {
                    byte[] embedding = identifier.extract(readSample(person.sampleAudioPath));
                    dao.setEmbedding(person.id, person.sampleAudioPath, embedding);
                } catch (IOException | RuntimeException e) {
                    failed++;
                }
            }
        }
        return failed;
    }

    public static synchronized long identify(Context context, short[] pcm, Map<Long, byte[]> selected)
            throws IOException {
        try (SpeakerIdentifier identifier = open(context)) {
            return identifier.identify(pcm, selected);
        }
    }
}
