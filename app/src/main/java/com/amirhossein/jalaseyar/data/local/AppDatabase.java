package com.amirhossein.jalaseyar.data.local;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

@Database(entities = {SpeakerEntity.class, MeetingEntity.class, MeetingAttendeeCrossRef.class},
        version = 2, exportSchema = true)
public abstract class AppDatabase extends RoomDatabase {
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
                            AppDatabase.class, "jalaseyar.db").addMigrations(MIGRATION_1_2).build();
                }
            }
        }
        return instance;
    }
}
