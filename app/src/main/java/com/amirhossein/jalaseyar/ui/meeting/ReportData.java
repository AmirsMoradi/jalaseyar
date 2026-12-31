package com.amirhossein.jalaseyar.ui.meeting;

import com.amirhossein.jalaseyar.ai.Minutes;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class ReportData {
    String signature = "", organization = "", reference = "", chair = "", secretary = "";
    boolean edited;

    final List<Minutes.Entry> entries = new ArrayList<>();

    ReportData() {}

    ReportData(String json) throws JSONException {
        JSONObject data = new JSONObject(json);
        signature = data.getString("source");
        organization = data.optString("organization");
        reference = data.optString("reference");
        chair = data.optString("chair");
        secretary = data.optString("secretary");
        edited = data.optBoolean("edited");
        JSONArray array = data.getJSONArray("entries");
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.getJSONObject(i);
            entries.add(new Minutes.Entry(item.getInt("type"), item.getInt("start"), item.getInt("end"),
                    item.getString("text"), item.getString("owner"), item.getString("due")));
        }
    }

    String encode() throws IOException {
        try {
            JSONArray array = new JSONArray();
            for (Minutes.Entry entry : entries) {
                array.put(new JSONObject().put("type", entry.type).put("start", entry.start)
                        .put("end", entry.end).put("text", entry.text).put("owner", entry.owner)
                        .put("due", entry.due));
            }
            String text = new JSONObject().put("source", signature).put("entries", array)
                    .put("organization", organization).put("reference", reference)
                    .put("chair", chair).put("secretary", secretary).put("edited", edited).toString();
            if (text.getBytes(StandardCharsets.UTF_8).length > 850000) throw new IOException();
            return text;
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }
}
