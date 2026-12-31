package com.amirhossein.jalaseyar.ui.meeting;

import android.content.Context;
import android.content.SharedPreferences;

import com.amirhossein.jalaseyar.BuildConfig;
import com.amirhossein.jalaseyar.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.function.Consumer;

enum AsrMode {
    ACCURATE("accurate", 5, R.string.mode_accurate),
    BALANCED("balanced", 2, R.string.mode_balanced),
    DRAFT("draft", 5, R.string.mode_draft);

    final String key;
    final int beam, label;

    AsrMode(String key, int beam, int label) {
        this.key = key;
        this.beam = beam;
        this.label = label;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("transcription", Context.MODE_PRIVATE);
    }

    static AsrMode selected(Context context, long id) {
        String key = preferences(context).getString("mode-" + id, ACCURATE.key);
        if (BuildConfig.BUNDLED_DRAFT && DRAFT.key.equals(key)) return DRAFT;
        return BALANCED.key.equals(key) ? BALANCED : ACCURATE;
    }

    static void choose(Context context, long id, Consumer<AsrMode> action) {
        String[] names = new String[BuildConfig.BUNDLED_DRAFT ? 3 : 2];
        for (int i = 0; i < names.length; i++) names[i] = context.getString(values()[i].label);
        new MaterialAlertDialogBuilder(context).setTitle(R.string.mode_choose)
                .setSingleChoiceItems(names, selected(context, id).ordinal(), (dialog, index) -> {
                    dialog.dismiss();
                    AsrMode mode = values()[index];
                    preferences(context).edit().putString("mode-" + id, mode.key).apply();
                    action.accept(mode);
                }).setNegativeButton(R.string.cancel, null).show();
    }
}
