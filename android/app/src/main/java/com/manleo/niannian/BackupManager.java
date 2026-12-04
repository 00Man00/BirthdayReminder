package com.manleo.niannian;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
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
        List<BirthdayGift> gifts = new ArrayList<>();
        for (int index = 0; index < peopleJson.length(); index++) {
            JSONObject personJson = peopleJson.getJSONObject(index);
            Person person = Person.fromJson(personJson);
            people.add(person);
            if (personJson.has("birthdayGifts")) {
                JSONArray giftsJson = personJson.getJSONArray("birthdayGifts");
                for (int giftIndex = 0; giftIndex < giftsJson.length(); giftIndex++) {
                    gifts.add(BirthdayGift.fromJson(person.id, giftsJson.getJSONObject(giftIndex)));
                }
            }
        }
        try (BirthdayDatabase db = new BirthdayDatabase(context)) {
            JSONObject settingsJson = root.optJSONObject("settings");
            AppSettings settings = null;
            if (settingsJson != null) {
                settings = db.getSettings();
                settings.applyBackup(settingsJson);
                settings.validate();
            }
            db.restoreBackup(people, gifts, settings);
        }
        ReminderScheduler.scheduleAll(context);
        return people.size();
    }

    static void exportTo(Context context, Uri uri) throws Exception {
        JSONObject root = new JSONObject();
        root.put("schemaVersion", 1);
        root.put("exportedAt", Instant.now().toString());
        root.put("app", "念念离线版");
        JSONArray people = new JSONArray();
        try (BirthdayDatabase db = new BirthdayDatabase(context)) {
            SQLiteDatabase sqlite = db.getWritableDatabase();
            sqlite.beginTransactionNonExclusive();
            try {
                root.put("settings", db.getSettings().toBackupJson());
                for (Person person : db.listPeople()) {
                    JSONObject value = person.toJson();
                    List<BirthdayGift> gifts = db.listGifts(person.id);
                    if (!gifts.isEmpty()) {
                        JSONArray giftsJson = new JSONArray();
                        for (BirthdayGift gift : gifts) giftsJson.put(gift.toJson());
                        value.put("birthdayGifts", giftsJson);
                    }
                    people.put(value);
                }
                sqlite.setTransactionSuccessful();
            } finally { sqlite.endTransaction(); }
        }
        root.put("people", people);
        byte[] bytes = (root.toString(2) + "\n").getBytes(StandardCharsets.UTF_8);
        try (OutputStream output = context.getContentResolver().openOutputStream(uri, "wt")) {
            if (output == null) throw new IllegalArgumentException("无法写入备份文件");
            output.write(bytes);
        }
    }
}
