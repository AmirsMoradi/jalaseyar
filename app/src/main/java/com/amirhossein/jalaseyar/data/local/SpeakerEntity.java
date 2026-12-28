package com.amirhossein.jalaseyar.data.local;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "speakers")
public class SpeakerEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    @NonNull public String fullName;
    @Nullable public String role;
    @Nullable public String sampleAudioPath;
    @Nullable public byte[] voiceEmbedding;
    public long createdAt = System.currentTimeMillis();

    public SpeakerEntity(@NonNull String fullName) {
        this.fullName = fullName;
    }
}
