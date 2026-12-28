package com.amirhossein.jalaseyar.ui.meeting;

import android.content.Context;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.data.local.MeetingEntity;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

final class MeetingUi {
    private MeetingUi() {}

    static Locale locale(Context context) {
        return context.getResources().getConfiguration().getLocales().get(0);
    }

    static String date(Context context, long time) {
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale(context))
                .format(new Date(time));
    }

    static String time(Context context, long ms) {
        long seconds = ms / 1000;
        return String.format(locale(context), "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    static int language(MeetingEntity meeting) {
        if ("en".equals(meeting.language)) return R.string.english;
        return "mixed".equals(meeting.language) ? R.string.mixed : R.string.persian;
    }

    static int status(MeetingEntity meeting) {
        switch (meeting.status) {
            case "RECORDING": return R.string.recording;
            case "PAUSED": return R.string.paused;
            case "INTERRUPTED": return R.string.interrupted;
            default: return R.string.stored;
        }
    }

    static boolean hasMarks(MeetingEntity meeting) {
        return meeting.markers != null && !meeting.markers.isEmpty();
    }
}
