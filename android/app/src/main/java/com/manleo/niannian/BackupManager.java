package com.manleo.niannian;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

final class BackupManager {
    private static final int MAX_BYTES = 2 * 1024 * 1024;

    private BackupManager() { }

    static int importFrom(Context context, Uri uri) throws Exception {
        byte[] bytes;
        try (InputStream input = context.getContentResolver().openInputStream(uri);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (input == null) throw new IllegalArgumentException("无法读取备份文件");
            byte[] buffer = new byte[8192];
            int total = 0;
            for (int count; (count = input.read(buffer)) >= 0; ) {
                total += count;
                if (total > MAX_BYTES) throw new IllegalArgumentException("备份文件不能超过 2 MB");
                output.write(buffer, 0, count);
            }
            bytes = output.toByteArray();
        }
        JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        if (root.optInt("schemaVersion", -1) != 1) throw new IllegalArgumentException("只支持 schemaVersion 1 的念念备份");
        JSONArray peopleJson = root.optJSONArray("people");
        if (peopleJson == null) throw new IllegalArgumentException("备份中没有 people 数组");
        if (peopleJson.length() > 1000) throw new IllegalArgumentException("一次最多导入 1000 人");
        List<Person> people = new ArrayList<>();
        for (int index = 0; index < peopleJson.length(); index++) people.add(Person.fromJson(peopleJson.getJSONObject(index)));
        BirthdayDatabase db = new BirthdayDatabase(context);
        db.savePeople(people);
        JSONObject settingsJson = root.optJSONObject("settings");
        if (settingsJson != null) {
            AppSettings settings = db.getSettings();
            settings.applyBackup(settingsJson);
            db.saveSettings(settings);
        }
        ReminderScheduler.scheduleAll(context);
        return people.size();
    }

    static void exportTo(Context context, Uri uri) throws Exception {
        BirthdayDatabase db = new BirthdayDatabase(context);
        JSONObject root = new JSONObject();
        root.put("schemaVersion", 1);
        root.put("exportedAt", Instant.now().toString());
        root.put("app", "念念离线版");
        root.put("settings", db.getSettings().toBackupJson());
        JSONArray people = new JSONArray();
        for (Person person : db.listPeople()) people.put(person.toJson());
        root.put("people", people);
        byte[] bytes = (root.toString(2) + "\n").getBytes(StandardCharsets.UTF_8);
        try (OutputStream output = context.getContentResolver().openOutputStream(uri, "wt")) {
            if (output == null) throw new IllegalArgumentException("无法写入备份文件");
            output.write(bytes);
        }
    }
}
