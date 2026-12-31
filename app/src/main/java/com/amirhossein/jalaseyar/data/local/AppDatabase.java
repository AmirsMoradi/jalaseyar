package com.amirhossein.jalaseyar.data.local;

import android.content.Context;
import android.database.Cursor;
import com.amirhossein.jalaseyar.audio.MeetingWav;
import java.io.File;
import java.io.IOException;
import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

@Database(entities = {SpeakerEntity.class, MeetingEntity.class, MeetingAttendeeCrossRef.class, SpeechTurn.class, TranscriptLine.class},
        version = 5, exportSchema = true)
public abstract class AppDatabase extends RoomDatabase {
    public static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE meetings ADD COLUMN subject TEXT");
            db.execSQL("ALTER TABLE meetings ADD COLUMN location TEXT");
            db.execSQL("ALTER TABLE meetings ADD COLUMN language TEXT");
            db.execSQL("ALTER TABLE meetings ADD COLUMN markers TEXT");
        }
    };

    public static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE speech_turns (meetingId INTEGER NOT NULL, startMs INTEGER NOT NULL, "
                    + "endMs INTEGER NOT NULL, speakerId INTEGER, manual INTEGER NOT NULL, "
                    + "PRIMARY KEY(meetingId, startMs), FOREIGN KEY(meetingId) REFERENCES meetings(id) "
                    + "ON DELETE CASCADE, FOREIGN KEY(speakerId) REFERENCES speakers(id) ON DELETE SET NULL)");
            db.execSQL("CREATE INDEX index_speech_turns_speakerId ON speech_turns(speakerId)");
        }
    };

    public static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE transcript_lines (meetingId INTEGER NOT NULL, startMs INTEGER NOT NULL, "
                    + "endMs INTEGER NOT NULL, text TEXT NOT NULL, speakerId INTEGER, manualSpeaker INTEGER NOT NULL, "
                    + "PRIMARY KEY(meetingId, startMs), FOREIGN KEY(meetingId) REFERENCES meetings(id) "
                    + "ON DELETE CASCADE, FOREIGN KEY(speakerId) REFERENCES speakers(id) ON DELETE SET NULL)");
            db.execSQL("CREATE INDEX index_transcript_lines_speakerId ON transcript_lines(speakerId)");
        }
    };

    private static final Callback RECOVERY = new Callback() {
        @Override
        public void onOpen(@NonNull SupportSQLiteDatabase db) {
            try (Cursor rows = db.query("SELECT id, audioPath FROM meetings WHERE status IN ('RECORDING','PAUSED')")) {
                while (rows.moveToNext()) {
                    long ms = 0;
                    if (!rows.isNull(1)) {
                        try {
                            ms = MeetingWav.recover(new File(rows.getString(1)));
                        } catch (IOException ignored) {
                        }
                    }
                    db.execSQL("UPDATE meetings SET status = 'INTERRUPTED', durationMs = ? WHERE id = ?",
                            new Object[]{ms, rows.getLong(0)});
                }
            }
        }
    };

    public static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE speakers ADD COLUMN personnelCode TEXT");
            db.execSQL("ALTER TABLE speakers ADD COLUMN department TEXT");
            db.execSQL("ALTER TABLE speakers ADD COLUMN photoPath TEXT");
            db.execSQL("CREATE UNIQUE INDEX index_speakers_personnelCode ON speakers(personnelCode)");
        }
    };

    private static volatile AppDatabase instance;

    public abstract SpeakerDao speakers();
    public abstract MeetingDao meetings();

    public static AppDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(),
                            AppDatabase.class, "jalaseyar.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                            .addCallback(RECOVERY).build();
                }
            }
        }
        return instance;
    }
}
