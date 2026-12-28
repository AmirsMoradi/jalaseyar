package com.amirhossein.jalaseyar.ui.speakers;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.widget.ImageView;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.ai.VoiceMatch;
import com.amirhossein.jalaseyar.ai.VoiceProfiles;
import com.amirhossein.jalaseyar.data.local.AppDatabase;
import com.amirhossein.jalaseyar.data.local.SpeakerEntity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class Personnel {
    static final ExecutorService io = Executors.newSingleThreadExecutor();

    static String normalize(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.trim().replace('ي', 'ی').replace('ك', 'ک').toUpperCase(Locale.ROOT).toCharArray()) {
            int digit = Character.digit(c, 10);
            out.append(digit < 0 ? c : (char) ('0' + digit));
        }
        return out.toString();
    }

    static boolean exists(String path) {
        return path != null && new File(path).isFile();
    }

    static void avatar(ImageView image, String path) {
        image.setTag(path);
        image.setImageResource(R.drawable.ic_avatar);
        if (path == null) return;
        io.execute(() -> {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 2;
            Bitmap bitmap = BitmapFactory.decodeFile(path, options);
            image.post(() -> {
                if (bitmap != null && path.equals(image.getTag())) image.setImageBitmap(bitmap);
            });
        });
    }

    static File photo(Context context, Uri uri) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(stream, null, options);
        }
        if (options.outWidth < 1 || options.outHeight < 1) throw new IOException();
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 768) {
            options.inSampleSize *= 2;
        }
        Bitmap bitmap;
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(stream, null, options);
        }
        if (bitmap == null) throw new IOException();
        File file = File.createTempFile("portrait_", ".jpg", context.getFilesDir());
        try (FileOutputStream stream = new FileOutputStream(file)) {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, stream)) throw new IOException();
            return file;
        } catch (IOException e) {
            file.delete();
            throw e;
        } finally {
            bitmap.recycle();
        }
    }

    static void discard(Context context, String path, String keep) {
        if (path == null || path.equals(keep)) return;
        File file = new File(path);
        if (context.getFilesDir().equals(file.getParentFile())) file.delete();
    }

    static boolean persist(Context context, SpeakerEntity old, SpeakerEntity next) {
        boolean prepared = true;
        if (next != null && next.sampleAudioPath != null) {
            if (Objects.equals(old.sampleAudioPath, next.sampleAudioPath)) {
                next.voiceEmbedding = old.voiceEmbedding;
            }
            if (VoiceProfiles.installed(context) && !VoiceMatch.valid(next.voiceEmbedding)) {
                try {
                    next.voiceEmbedding = VoiceProfiles.enroll(context, next.sampleAudioPath);
                } catch (IOException | RuntimeException | LinkageError error) {
                    prepared = false;
                }
            }
        }
        AppDatabase db = AppDatabase.getInstance(context);
        if (next == null) {
            if (db.speakers().delete(old) != 1) throw new IllegalStateException();
        } else if (old.id == 0) {
            db.speakers().insert(next);
        } else {
            next.id = old.id;
            next.createdAt = old.createdAt;
            if (db.speakers().update(next) != 1) throw new IllegalStateException();
        }
        discard(context, old.photoPath, next == null ? null : next.photoPath);
        discard(context, old.sampleAudioPath, next == null ? null : next.sampleAudioPath);
        return prepared;
    }
}
