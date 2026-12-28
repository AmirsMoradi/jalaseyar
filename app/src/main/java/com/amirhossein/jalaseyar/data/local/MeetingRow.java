package com.amirhossein.jalaseyar.data.local;

import androidx.room.Embedded;

public final class MeetingRow {
    @Embedded public MeetingEntity meeting;
    public String names;
}
