package com.amirhossein.jalaseyar.audio;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

public final class MeetingWav implements Closeable {
    private static final int RATE = WavSample.RATE;
    private static final int HEADER = 44;
    public static final long MAX_BYTES = 0x7fffffffL - HEADER - 8192;
    public static final long RESERVE = 16L * 1024 * 1024;
    private final RandomAccessFile file;
    private final ByteBuffer buffer = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN);
    private long bytes;

    public MeetingWav(File path) throws IOException {
        if (!path.createNewFile()) throw new IOException("File already exists");
        file = new RandomAccessFile(path, "rw");
        try {
            checkpoint();
        } catch (IOException e) {
            file.close();
            throw e;
        }
    }

    public void append(short[] pcm, int count) throws IOException {
        if (count < 1 || count > pcm.length || count > buffer.capacity() / 2 || bytes >= MAX_BYTES) {
            throw new IOException("Invalid PCM block");
        }
        buffer.clear();
        buffer.asShortBuffer().put(pcm, 0, count);
        file.write(buffer.array(), 0, count * 2);
        bytes += count * 2L;
    }

    public long duration() {
        return millis(bytes);
    }

    public static long millis(long dataBytes) {
        return dataBytes * 1000 / (RATE * 2);
    }

    public boolean full() {
        return bytes >= MAX_BYTES;
    }

    private static void header(RandomAccessFile out, long length) throws IOException {
        ByteBuffer data = ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN);
        data.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt((int) length + 36);
        data.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16);
        data.putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * 2);
        data.putShort((short) 2).putShort((short) 16);
        data.put("data".getBytes(StandardCharsets.US_ASCII)).putInt((int) length);
        out.seek(0);
        out.write(data.array());
        out.seek(HEADER + length);
        out.getFD().sync();
    }

    public void checkpoint() throws IOException {
        header(file, bytes);
    }

    @Override
    public void close() throws IOException {
        try {
            checkpoint();
        } finally {
            file.close();
        }
    }

    public static long recover(File path) throws IOException {
        if (!path.isFile() || path.length() < HEADER + 2) throw new IOException("No audio");
        try (RandomAccessFile out = new RandomAccessFile(path, "rw")) {
            long length = (out.length() - HEADER) & ~1L;
            out.setLength(HEADER + length);
            header(out, length);
            return millis(length);
        }
    }
}
