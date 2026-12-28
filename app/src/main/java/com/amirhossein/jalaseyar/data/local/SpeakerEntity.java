package com.amirhossein.jalaseyar.data.local;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "speakers", indices = @androidx.room.Index(value = "personnelCode", unique = true))
public class SpeakerEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    @NonNull public String fullName;
    @Nullable public String role;
    @Nullable public String personnelCode;
    @Nullable public String department;
    @Nullable public String photoPath;
    @Nullable public String sampleAudioPath;
    @Nullable public byte[] voiceEmbedding;
    public long createdAt = System.currentTimeMillis();

    public SpeakerEntity(@NonNull String fullName) {
        this.fullName = fullName;
    }
}
