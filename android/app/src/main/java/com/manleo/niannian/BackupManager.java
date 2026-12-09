package com.manleo.niannian;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.util.Base64;
import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedWriter;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class BackupManager {
    private static final int MAX_BYTES = 32 * 1024 * 1024;
    private static final int MAX_PEOPLE = 1000;
    private static final String SIZE_ERROR = "备份文件不能超过 32 MB";

    record ImportResult(int people, int ideas) { }

    private BackupManager() { }

    static ImportResult importFrom(Context context, Uri uri) throws Exception {
        List<Person> people = new ArrayList<>();
        List<BirthdayGift.Snapshot> gifts = new ArrayList<>();
        List<GiftIdea.Snapshot> ideas = new ArrayList<>();
        List<ContactGroup> groups = new ArrayList<>();
        Map<String, ContactProfileStore.Snapshot> profiles = new HashMap<>();
        Map<String, List<ContactNote.Snapshot>> notes = new HashMap<>();
        JSONObject settingsJson = null;
        int version = -1;
        boolean hasPeople = false;
        Set<String> seen = new HashSet<>();
        InputStream input = context.getContentResolver().openInputStream(uri);
        if (input == null) throw new IllegalArgumentException("无法读取备份文件");
        try (JsonReader reader = new JsonReader(new InputStreamReader(new LimitedInput(input), StandardCharsets.UTF_8))) {
            reader.beginObject();
            while (reader.hasNext()) {
                String field = reader.nextName();
                if (!seen.add(field)) throw new IllegalArgumentException("备份中有重复字段");
                switch (field) {
                    case "schemaVersion" -> version = reader.nextInt();
                    case "people" -> {
                        readPeople(reader, people, gifts);
                        hasPeople = true;
                    }
                    case "giftIdeas" -> readIdeas(reader, ideas);
                    case "contactGroups" -> readGroups(reader, groups);
                    case "contactProfiles" -> readProfiles(reader, profiles);
                    case "contactNotes" -> readNotes(reader, notes);
                    case "settings" -> {
                        Object value = readJsonValue(reader, 0);
                        if (value instanceof JSONObject settings) settingsJson = settings;
                    }
                    default -> reader.skipValue();
                }
            }
            reader.endObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException("备份格式无效");
        }
        if (version != 1) throw new IllegalArgumentException("只支持 schemaVersion 1 的念念备份");
        if (!hasPeople) throw new IllegalArgumentException("备份中没有 people 数组");
        Set<String> personIds = new HashSet<>();
        for (Person person : people) personIds.add(person.id);
        if (!personIds.containsAll(profiles.keySet()) || !profiles.keySet().containsAll(notes.keySet())) {
            throw new IllegalArgumentException("备份中的档案或随手记缺少联系人");
        }
        for (Map.Entry<String, List<ContactNote.Snapshot>> entry : notes.entrySet()) {
            ContactProfileStore.Snapshot profile = profiles.get(entry.getKey());
            profiles.put(entry.getKey(), new ContactProfileStore.Snapshot(
                    profile.groupId(), profile.avatar(), profile.preferences(), entry.getValue()));
        }

        try (BirthdayDatabase db = new BirthdayDatabase(context)) {
            AppSettings settings = null;
            if (settingsJson != null) {
                settings = db.getSettings();
                settings.applyBackup(settingsJson);
                settings.validate();
            }
            db.restoreBackup(people, gifts, ideas, groups, profiles, settings);
        }
        ReminderScheduler.scheduleAll(context);
        return new ImportResult(people.size(), ideas.size());
    }

    private static void readPeople(JsonReader reader, List<Person> people, List<BirthdayGift.Snapshot> gifts) throws Exception {
        reader.beginArray();
        while (reader.hasNext()) {
            if (people.size() >= MAX_PEOPLE) throw new IllegalArgumentException("一次最多导入 1000 人");
            JSONObject value = readObject(reader, 0);
            Person person = Person.fromJson(value);
            people.add(person);
            if (value.has("birthdayGifts")) {
                JSONArray records = value.getJSONArray("birthdayGifts");
                for (int index = 0; index < records.length(); index++) {
                    JSONObject record = records.getJSONObject(index);
                    gifts.add(new BirthdayGift.Snapshot(BirthdayGift.fromJson(person.id, record), record.has("sentOn")));
                }
            }
        }
        reader.endArray();
    }

    private static void readIdeas(JsonReader reader, List<GiftIdea.Snapshot> ideas) throws Exception {
        reader.beginArray();
        Set<String> ids = new HashSet<>();
        while (reader.hasNext()) {
            JSONObject value = readObject(reader, 0);
            GiftIdea idea = GiftIdea.fromJson(value);
            if (!ids.add(idea.id())) throw new IllegalArgumentException("备份中有重复的礼物灵感");
            byte[] photo = readPhoto(value, "photoJpeg", StoredPhoto.FULL);
            ideas.add(new GiftIdea.Snapshot(idea, photo));
        }
        reader.endArray();
    }

    private static void readGroups(JsonReader reader, List<ContactGroup> groups) throws Exception {
        Set<String> ids = new HashSet<>();
        reader.beginArray();
        while (reader.hasNext()) {
            JSONObject value = readObject(reader, 0);
            ContactGroup group = new ContactGroup(value.getString("id"), value.getString("name"), false);
            if (!ids.add(group.id())) throw new IllegalArgumentException("备份中有重复的分组标识");
            groups.add(group);
        }
        reader.endArray();
    }

    private static void readProfiles(JsonReader reader, Map<String, ContactProfileStore.Snapshot> profiles) throws Exception {
        reader.beginArray();
        while (reader.hasNext()) {
            JSONObject value = readObject(reader, 0);
            String personId = value.getString("personId");
            String groupId = value.isNull("groupId") ? null : value.getString("groupId");
            byte[] avatar = readPhoto(value, "avatarJpeg", StoredPhoto.AVATAR);
            List<ContactPreference> preferences = new ArrayList<>();
            Set<String> ids = new HashSet<>();
            JSONArray tags = value.optJSONArray("preferences");
            if (tags != null) {
                for (int index = 0; index < tags.length(); index++) {
                    JSONObject tag = tags.getJSONObject(index);
                    ContactPreference preference = new ContactPreference(tag.getString("id"), personId,
                            ContactPreference.Kind.valueOf(tag.getString("kind")), tag.getString("label"));
                    if (!ids.add(preference.id())) throw new IllegalArgumentException("备份中有重复的喜好标签");
                    preferences.add(preference);
                }
            }
            if (profiles.putIfAbsent(personId, new ContactProfileStore.Snapshot(groupId, avatar, preferences, List.of())) != null) {
                throw new IllegalArgumentException("备份中有重复的联系人档案");
            }
        }
        reader.endArray();
    }

    private static void readNotes(JsonReader reader, Map<String, List<ContactNote.Snapshot>> notes) throws Exception {
        Map<String, Set<String>> ids = new HashMap<>();
        reader.beginArray();
        while (reader.hasNext()) {
            JSONObject value = readObject(reader, 0);
            String personId = value.getString("personId");
            String id = value.getString("id");
            if (!ids.computeIfAbsent(personId, ignored -> new HashSet<>()).add(id)) {
                throw new IllegalArgumentException("备份中有重复的随手记");
            }
            byte[] photo = readPhoto(value, "photoJpeg", StoredPhoto.FULL);
            ContactNote note = new ContactNote(id, personId, value.getString("text"),
                    LocalDate.parse(value.getString("date")), value.getLong("createdAt"), photo != null);
            notes.computeIfAbsent(personId, ignored -> new ArrayList<>()).add(new ContactNote.Snapshot(note, photo));
        }
        reader.endArray();
    }

    private static byte[] readPhoto(JSONObject value, String key, StoredPhoto format) throws Exception {
        return value.isNull(key) ? null : format.fromBackup(value.getString(key));
    }

    private static JSONObject readObject(JsonReader reader, int depth) throws Exception {
        JSONObject object = new JSONObject();
        reader.beginObject();
        while (reader.hasNext()) {
            String key = reader.nextName();
            if (object.has(key)) throw new IllegalArgumentException("备份中有重复字段");
            object.put(key, readJsonValue(reader, depth + 1));
        }
        reader.endObject();
        return object;
    }

    private static Object readJsonValue(JsonReader reader, int depth) throws Exception {
        if (depth > 16) throw new IllegalArgumentException("备份格式无效");
        return switch (reader.peek()) {
            case BEGIN_OBJECT -> readObject(reader, depth);
            case BEGIN_ARRAY -> {
                JSONArray array = new JSONArray();
                reader.beginArray();
                while (reader.hasNext()) array.put(readJsonValue(reader, depth + 1));
                reader.endArray();
                yield array;
            }
            case BOOLEAN -> reader.nextBoolean();
            case NUMBER -> new BigDecimal(reader.nextString());
            case STRING -> reader.nextString();
            case NULL -> {
                reader.nextNull();
                yield JSONObject.NULL;
            }
            default -> throw new IllegalArgumentException("备份格式无效");
        };
    }

    static void exportTo(Context context, Uri uri) throws Exception {
        Path file = Files.createTempFile(context.getCacheDir().toPath(), "niannian-backup-", ".json");
        try {
            writeBackup(context, file);
            if (Files.size(file) > MAX_BYTES) throw new IllegalArgumentException(SIZE_ERROR);
            try (OutputStream output = context.getContentResolver().openOutputStream(uri, "wt")) {
                if (output == null) throw new IllegalArgumentException("无法写入备份文件");
                Files.copy(file, output);
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static void writeBackup(Context context, Path file) throws Exception {
        try (BirthdayDatabase db = new BirthdayDatabase(context);
             BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            SQLiteDatabase sqlite = db.getWritableDatabase();
            sqlite.beginTransactionNonExclusive();
            try {
                List<Person> people = db.listPeople();
                if (people.size() > MAX_PEOPLE) throw new IllegalArgumentException("一次最多备份 1000 人");
                writer.write("{\n  \"schemaVersion\": 1,\n  \"exportedAt\": " + JSONObject.quote(Instant.now().toString()));
                writer.write(",\n  \"app\": \"念念离线版\",\n  \"settings\": ");
                writer.write(db.getSettings().toBackupJson().toString());
                writer.write(",\n  \"people\": [");
                boolean first = true;
                for (Person person : people) {
                    JSONObject value = person.toJson();
                    List<BirthdayGift> gifts = db.listGifts(person.id);
                    if (!gifts.isEmpty()) {
                        JSONArray records = new JSONArray();
                        for (BirthdayGift gift : gifts) records.put(gift.toJson());
                        value.put("birthdayGifts", records);
                    }
                    writeEntry(writer, first, value);
                    first = false;
                }
                writer.write("\n  ],\n  \"giftIdeas\": [");
                first = true;
                for (GiftIdea idea : db.listIdeas(null, false)) {
                    JSONObject value = idea.toJson();
                    if (idea.hasPhoto()) addPhoto(value, "photoJpeg", db.getIdeaPhoto(idea.id()));
                    writeEntry(writer, first, value);
                    first = false;
                }
                writeProfiles(writer, people, db.profiles());
                writer.write("\n  ]\n}\n");
                sqlite.setTransactionSuccessful();
            } finally { sqlite.endTransaction(); }
        }
    }

    private static void writeProfiles(BufferedWriter writer, List<Person> people, ContactProfileStore profiles) throws Exception {
        writer.write("\n  ],\n  \"contactGroups\": [");
        boolean first = true;
        for (ContactGroup group : profiles.groups()) {
            JSONObject value = new JSONObject();
            value.put("id", group.id());
            value.put("name", group.name());
            writeEntry(writer, first, value);
            first = false;
        }
        writer.write("\n  ],\n  \"contactProfiles\": [");
        first = true;
        for (Person person : people) {
            JSONObject value = new JSONObject();
            value.put("personId", person.id);
            value.put("groupId", person.groupId == null ? JSONObject.NULL : person.groupId);
            addPhoto(value, "avatarJpeg", profiles.avatar(person.id));
            JSONArray tags = new JSONArray();
            for (ContactPreference preference : profiles.preferences(person.id)) {
                JSONObject tag = new JSONObject();
                tag.put("id", preference.id());
                tag.put("kind", preference.kind().name());
                tag.put("label", preference.label());
                tags.put(tag);
            }
            value.put("preferences", tags);
            writeEntry(writer, first, value);
            first = false;
        }
        writer.write("\n  ],\n  \"contactNotes\": [");
        first = true;
        for (Person person : people) {
            for (ContactNote note : profiles.notes(person.id, 0)) {
                JSONObject value = new JSONObject();
                value.put("id", note.id());
                value.put("personId", person.id);
                value.put("text", note.text());
                value.put("date", note.date().toString());
                value.put("createdAt", note.createdAt());
                if (note.hasPhoto()) addPhoto(value, "photoJpeg", profiles.notePhoto(note));
                writeEntry(writer, first, value);
                first = false;
            }
        }
    }

    private static void addPhoto(JSONObject value, String key, byte[] bytes) throws Exception {
        if (bytes != null) value.put(key, Base64.encodeToString(bytes, Base64.NO_WRAP));
    }

    private static void writeEntry(BufferedWriter writer, boolean first, JSONObject value) throws Exception {
        writer.write(first ? "\n    " : ",\n    ");
        writer.write(value.toString());
    }

    private static final class LimitedInput extends FilterInputStream {
        private int total;

        LimitedInput(InputStream input) { super(input); }

        @Override
        public int read() throws IOException {
            int value = in.read();
            if (value != -1) count(1);
            return value;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            int count = in.read(bytes, offset, length);
            if (count > 0) count(count);
            return count;
        }

        private void count(int count) throws IOException {
            total += count;
            if (total > MAX_BYTES) throw new IOException(SIZE_ERROR);
        }
    }
}
