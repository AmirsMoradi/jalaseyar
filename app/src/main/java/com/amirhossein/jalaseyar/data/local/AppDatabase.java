package com.amirhossein.jalaseyar.data.local;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

@Database(entities = {SpeakerEntity.class, MeetingEntity.class, MeetingAttendeeCrossRef.class},
        version = 1, exportSchema = true)
public abstract class AppDatabase extends RoomDatabase {
    private static volatile AppDatabase instance;

    public abstract SpeakerDao speakers();
    public abstract MeetingDao meetings();

    public static AppDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(),
                            AppDatabase.class, "jalaseyar.db").build();
                }
            }
        }
        return instance;
    }
}
