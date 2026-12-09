package com.manleo.niannian;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class ContactProfileStore {
    private static final String[] NOTE_COLUMNS = {"id", "person_id", "body", "note_date", "created_at",
            "photo IS NOT NULL AS has_photo"};

    record Snapshot(String groupId, byte[] avatar, List<ContactPreference> preferences,
                    List<ContactNote.Snapshot> notes) { }

    private final BirthdayDatabase database;

    ContactProfileStore(BirthdayDatabase database) { this.database = database; }

    static void create(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE contact_groups (id TEXT PRIMARY KEY NOT NULL, " +
                "name TEXT NOT NULL COLLATE NOCASE UNIQUE, built_in INTEGER NOT NULL CHECK(built_in IN (0, 1)))");
        db.execSQL("ALTER TABLE people ADD COLUMN group_id TEXT REFERENCES contact_groups(id) ON DELETE SET NULL");
        db.execSQL("CREATE INDEX idx_people_group ON people(group_id)");
        db.execSQL("CREATE TABLE contact_avatars (person_id TEXT PRIMARY KEY NOT NULL " +
                "REFERENCES people(id) ON DELETE CASCADE, photo BLOB NOT NULL)");
        db.execSQL("CREATE TABLE contact_preferences (person_id TEXT NOT NULL REFERENCES people(id) ON DELETE CASCADE, " +
                "id TEXT NOT NULL, kind TEXT NOT NULL CHECK(kind IN ('LIKES', 'DISLIKES')), label TEXT NOT NULL, " +
                "PRIMARY KEY(person_id, id))");
        db.execSQL("CREATE TABLE contact_notes (person_id TEXT NOT NULL REFERENCES people(id) ON DELETE CASCADE, " +
                "id TEXT NOT NULL, body TEXT NOT NULL, note_date TEXT NOT NULL, created_at INTEGER NOT NULL, " +
                "photo BLOB, PRIMARY KEY(person_id, id))");
        db.execSQL("CREATE INDEX idx_contact_notes_date ON contact_notes(person_id, note_date DESC, created_at DESC, id)");
        for (String name : ContactGroup.DEFAULT_NAMES) insertGroup(db, new ContactGroup("builtin:" + name, name, true));

        db.execSQL("INSERT OR IGNORE INTO contact_groups(id, name, built_in) " +
                "SELECT 'legacy:' || lower(trim(relationship)), trim(relationship), 0 FROM people " +
                "WHERE trim(relationship) <> '' ORDER BY created_at, id");
        db.execSQL("UPDATE people SET group_id = (SELECT id FROM contact_groups WHERE name = trim(people.relationship)), " +
                "relationship = COALESCE((SELECT name FROM contact_groups WHERE name = trim(people.relationship)), '')");
    }

    List<ContactGroup> groups() {
        List<ContactGroup> groups = new ArrayList<>();
        try (Cursor cursor = database.getReadableDatabase().query("contact_groups", null, null, null,
                null, null, "built_in DESC, name COLLATE NOCASE, id")) {
            while (cursor.moveToNext()) groups.add(readGroup(cursor));
        }
        return groups;
    }

    ContactGroup group(String id) {
        return findGroup(database.getReadableDatabase(), "id", id);
    }

    private static ContactGroup readGroup(Cursor cursor) {
        return new ContactGroup(cursor.getString(0), cursor.getString(1), cursor.getInt(2) != 0);
    }

    private static ContactGroup findGroup(SQLiteDatabase db, String column, String value) {
        try (Cursor cursor = db.query("contact_groups", null, column + " = ?", new String[]{value},
                null, null, null, "1")) {
            return cursor.moveToFirst() ? readGroup(cursor) : null;
        }
    }

    static String restoreGroup(SQLiteDatabase db, ContactGroup incoming) {
        ContactGroup local = findGroup(db, "id", incoming.id());
        if (local == null) local = findGroup(db, "name", incoming.name());
        if (local != null) return local.id();
        insertGroup(db, new ContactGroup(incoming.id(), incoming.name(), false));
        return incoming.id();
    }

    static void resolveGroup(SQLiteDatabase db, Person person, String groupId) {
        ContactGroup group = groupId == null ? null : findGroup(db, "id", groupId);
        if (groupId != null && group == null) throw new IllegalArgumentException("此联系人分组已不存在");
        person.groupId = groupId;
        // Keep the label in the older field for birthday wishes and earlier backup readers.
        person.relationship = group == null ? "" : group.name();
    }

    static String legacyGroup(SQLiteDatabase db, String label) {
        if (label.isBlank()) return null;
        ContactGroup existing = findGroup(db, "name", label);
        if (existing != null) return existing.id();
        ContactGroup group = new ContactGroup(UUID.randomUUID().toString(), label, false);
        insertGroup(db, group);
        return group.id();
    }

    ContactGroup saveGroup(ContactGroup group) {
        SQLiteDatabase db = database.getWritableDatabase();
        db.beginTransaction();
        try {
            ContactGroup sameName = findGroup(db, "name", group.name());
            if (sameName != null && !sameName.id().equals(group.id())) throw new IllegalArgumentException("已有同名分组");
            ContactGroup existing = findGroup(db, "id", group.id());
            if (existing == null) {
                insertGroup(db, group);
            } else {
                if (existing.builtIn()) throw new IllegalArgumentException("默认分组不可改名");
                ContentValues values = new ContentValues();
                values.put("name", group.name());
                db.update("contact_groups", values, "id = ?", new String[]{group.id()});
                updateRelationshipLabels(db, group.id(), group.name());
            }
            db.setTransactionSuccessful();
            return group;
        } finally { db.endTransaction(); }
    }

    void deleteGroup(ContactGroup group) {
        SQLiteDatabase db = database.getWritableDatabase();
        db.beginTransaction();
        try {
            ContactGroup existing = findGroup(db, "id", group.id());
            if (existing != null && !existing.builtIn()) {
                updateRelationshipLabels(db, group.id(), "");
                db.delete("contact_groups", "id = ?", new String[]{group.id()});
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    private static void updateRelationshipLabels(SQLiteDatabase db, String groupId, String label) {
        ContentValues values = new ContentValues();
        values.put("relationship", label);
        values.put("updated_at", System.currentTimeMillis());
        db.update("people", values, "group_id = ?", new String[]{groupId});
    }

    private static void insertGroup(SQLiteDatabase db, ContactGroup group) {
        ContentValues values = new ContentValues();
        values.put("id", group.id());
        values.put("name", group.name());
        values.put("built_in", group.builtIn() ? 1 : 0);
        db.insertOrThrow("contact_groups", null, values);
    }

    byte[] avatar(String personId) {
        return photo("contact_avatars", "person_id = ?", new String[]{personId});
    }

    void saveAvatar(String personId, byte[] photo) { saveAvatar(database.getWritableDatabase(), personId, photo); }

    private static void saveAvatar(SQLiteDatabase db, String personId, byte[] photo) {
        if (photo == null) {
            db.delete("contact_avatars", "person_id = ?", new String[]{personId});
        } else {
            ContentValues values = new ContentValues();
            values.put("person_id", personId);
            values.put("photo", photo);
            db.replaceOrThrow("contact_avatars", null, values);
        }
    }

    List<ContactPreference> preferences(String personId) {
        List<ContactPreference> records = new ArrayList<>();
        try (Cursor cursor = database.getReadableDatabase().query("contact_preferences", null, "person_id = ?",
                new String[]{personId}, null, null, "rowid")) {
            while (cursor.moveToNext()) records.add(new ContactPreference(cursor.getString(1), cursor.getString(0),
                    ContactPreference.Kind.valueOf(cursor.getString(2)), cursor.getString(3)));
        }
        return records;
    }

    void savePreference(ContactPreference preference) { savePreference(database.getWritableDatabase(), preference); }

    private static void savePreference(SQLiteDatabase db, ContactPreference preference) {
        ContentValues values = new ContentValues();
        values.put("person_id", preference.personId());
        values.put("id", preference.id());
        values.put("kind", preference.kind().name());
        values.put("label", preference.label());
        upsertRecord(db, "contact_preferences", values, preference.personId(), preference.id());
    }

    void deletePreference(ContactPreference preference) {
        deleteRecord("contact_preferences", preference.personId(), preference.id());
    }

    List<ContactNote> notes(String personId, int limit) {
        List<ContactNote> records = new ArrayList<>();
        try (Cursor cursor = database.getReadableDatabase().query("contact_notes", NOTE_COLUMNS, "person_id = ?",
                new String[]{personId}, null, null, "note_date DESC, created_at DESC, id",
                limit > 0 ? String.valueOf(limit) : null)) {
            while (cursor.moveToNext()) records.add(readNote(cursor));
        }
        return records;
    }

    ContactNote note(String personId, String id) {
        try (Cursor cursor = database.getReadableDatabase().query("contact_notes", NOTE_COLUMNS,
                "person_id = ? AND id = ?", new String[]{personId, id}, null, null, null)) {
            return cursor.moveToFirst() ? readNote(cursor) : null;
        }
    }

    private static ContactNote readNote(Cursor cursor) {
        return new ContactNote(cursor.getString(0), cursor.getString(1), cursor.getString(2),
                LocalDate.parse(cursor.getString(3)), cursor.getLong(4), cursor.getInt(5) != 0);
    }

    byte[] notePhoto(ContactNote note) {
        return photo("contact_notes", "person_id = ? AND id = ?", new String[]{note.personId(), note.id()});
    }

    private byte[] photo(String table, String where, String[] args) {
        try (Cursor cursor = database.getReadableDatabase().query(table, new String[]{"photo"}, where,
                args, null, null, null, "1")) {
            return cursor.moveToFirst() ? cursor.getBlob(0) : null;
        }
    }

    void saveNote(ContactNote note, boolean updatePhoto, byte[] photo) {
        SQLiteDatabase db = database.getWritableDatabase();
        db.beginTransaction();
        try {
            saveNote(db, note, updatePhoto, photo);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    private static void saveNote(SQLiteDatabase db, ContactNote note, boolean updatePhoto, byte[] photo) {
        ContentValues values = new ContentValues();
        values.put("person_id", note.personId());
        values.put("id", note.id());
        values.put("body", note.text());
        values.put("note_date", note.date().toString());
        values.put("created_at", note.createdAt());
        if (updatePhoto) values.put("photo", photo);
        upsertRecord(db, "contact_notes", values, note.personId(), note.id());
    }

    private static void upsertRecord(SQLiteDatabase db, String table, ContentValues values, String personId, String id) {
        if (db.update(table, values, "person_id = ? AND id = ?", new String[]{personId, id}) == 0) {
            db.insertOrThrow(table, null, values);
        }
    }

    void deleteNote(ContactNote note) { deleteRecord("contact_notes", note.personId(), note.id()); }

    private void deleteRecord(String table, String personId, String id) {
        database.getWritableDatabase().delete(table, "person_id = ? AND id = ?", new String[]{personId, id});
    }

    static void restore(SQLiteDatabase db, String personId, Snapshot profile) {
        saveAvatar(db, personId, profile.avatar());
        for (ContactPreference preference : profile.preferences()) savePreference(db, preference);
        for (ContactNote.Snapshot note : profile.notes()) saveNote(db, note.note(), true, note.photo());
    }
}
