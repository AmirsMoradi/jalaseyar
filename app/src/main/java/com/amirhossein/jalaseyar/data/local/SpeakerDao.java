package com.amirhossein.jalaseyar.data.local;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface SpeakerDao {
    @Insert
    long insert(SpeakerEntity speaker);

    @Update
    int update(SpeakerEntity speaker);

    @Delete
    int delete(SpeakerEntity speaker);

    @Query("SELECT * FROM speakers WHERE id = :id")
    SpeakerEntity find(long id);

    @Query("SELECT * FROM speakers ORDER BY fullName, id")
    LiveData<List<SpeakerEntity>> observeAll();

    @Query("SELECT * FROM speakers WHERE sampleAudioPath IS NOT NULL")
    List<SpeakerEntity> withSample();

    @Query("UPDATE speakers SET voiceEmbedding = :embedding WHERE id = :id AND sampleAudioPath = :path")
    int setEmbedding(long id, String path, byte[] embedding);

    @Query("SELECT COUNT(*) FROM speakers")
    LiveData<Integer> observeCount();
}
