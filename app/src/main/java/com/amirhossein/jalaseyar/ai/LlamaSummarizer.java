package com.amirhossein.jalaseyar.ai;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

public final class LlamaSummarizer implements Summarizer {
    private static final long SIZE = 1107409472L;
    private static final String HASH = "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897";

    static { System.loadLibrary("jalase_minutes"); }

    private long handle;

    public static final class StorageFull extends IOException {}

    public LlamaSummarizer(Context context, BooleanSupplier cancelled, IntConsumer progress)
            throws IOException, InterruptedException {
        File path = prepare(context, cancelled, progress);
        if (cancelled.getAsBoolean()) throw new InterruptedException();
        handle = open(path.getAbsolutePath().getBytes(StandardCharsets.UTF_8));
        if (handle == 0) throw new IOException();
    }

    private static File prepare(Context context, BooleanSupplier cancelled, IntConsumer progress)
            throws IOException, InterruptedException {
        File dir = context.getNoBackupFilesDir();
        File file = new File(dir, "qwen3-1.7b-" + HASH.substring(0, 12) + ".gguf");
        if (file.length() == SIZE) return file;
        File temp = new File(dir, "minutes.part");
        if (dir.getUsableSpace() + temp.length() < SIZE + 64L * 1024 * 1024) throw new StorageFull();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream stream = context.getAssets().open("minutes.gguf");
                 FileOutputStream output = new FileOutputStream(temp)) {
                byte[] buffer = new byte[262144];
                long total = 0;
                int count, last = -1;
                while ((count = stream.read(buffer)) != -1) {
                    if (cancelled.getAsBoolean()) throw new InterruptedException();
                    digest.update(buffer, 0, count);
                    output.write(buffer, 0, count);
                    total += count;
                    int percent = (int) (total * 100 / SIZE);
                    if (last != percent) {
                        progress.accept(percent);
                        last = percent;
                    }
                }
                output.getFD().sync();
            }
            StringBuilder hash = new StringBuilder();
            for (byte b : digest.digest()) hash.append(String.format(Locale.ROOT, "%02x", b & 255));
            if (temp.length() != SIZE || !HASH.contentEquals(hash)) throw new IOException();
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            return file;
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        } finally {
            temp.delete();
        }
    }

    @Override public String complete(String prompt, String grammar) throws IOException {
        byte[] output = generate(handle, prompt.getBytes(StandardCharsets.UTF_8),
                grammar.getBytes(StandardCharsets.UTF_8));
        if (output == null) throw new IOException();
        return new String(output, StandardCharsets.UTF_8);
    }

    @Override public synchronized void cancel() {
        if (handle != 0) abort(handle);
    }

    @Override public synchronized void close() {
        if (handle != 0) release(handle);
        handle = 0;
    }

    private static native long open(byte[] path);
    private static native byte[] generate(long handle, byte[] prompt, byte[] grammar);
    private static native void abort(long handle);
    private static native void release(long handle);
}
