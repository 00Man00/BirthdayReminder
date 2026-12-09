package com.manleo.niannian;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class BirthdayDatabase extends SQLiteOpenHelper {
    private static final String DATABASE_NAME = "niannian-offline.db";
    private static final int DATABASE_VERSION = 7;
    private static final String[] IDEA_COLUMNS = {
            "id", "name", "price_fen", "product_link", "purchase_source", "person_id", "notes",
            "created_at", "status", "photo IS NOT NULL AS has_photo", "history_person_id", "history_gift_id"
    };

    record Snooze(String personId, LocalDate birthday, long triggerAt) { }

    BirthdayDatabase(Context context) {
        super(context.getApplicationContext(), DATABASE_NAME, null, DATABASE_VERSION);
    }

    ContactProfileStore profiles() { return new ContactProfileStore(this); }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE people (" +
                "id TEXT PRIMARY KEY, name TEXT NOT NULL, relationship TEXT NOT NULL, " +
                "calendar_type TEXT NOT NULL, month INTEGER NOT NULL, day INTEGER NOT NULL, " +
                "birth_year INTEGER, is_leap_month INTEGER NOT NULL, leap_month_policy TEXT NOT NULL, " +
                "short_month_policy TEXT NOT NULL, feb29_policy TEXT NOT NULL, reminder_days TEXT NOT NULL, " +
                "notes TEXT NOT NULL, active INTEGER NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX idx_people_active_name ON people(active, name)");
        db.execSQL("CREATE TABLE settings (" +
                "singleton INTEGER PRIMARY KEY CHECK(singleton = 1), display_name TEXT NOT NULL, " +
                "recipient_email TEXT NOT NULL, reminder_hour INTEGER NOT NULL, notifications_enabled INTEGER NOT NULL, " +
                "email_enabled INTEGER NOT NULL, smtp_provider TEXT NOT NULL, smtp_host TEXT NOT NULL, " +
                "smtp_port INTEGER NOT NULL, smtp_username TEXT NOT NULL, sender_name TEXT NOT NULL)");
        db.execSQL("CREATE TABLE reminder_log (" +
                "person_id TEXT NOT NULL, occurrence_date TEXT NOT NULL, lead_days INTEGER NOT NULL, " +
                "email_status TEXT NOT NULL, attempts INTEGER NOT NULL DEFAULT 0, last_error TEXT, updated_at INTEGER NOT NULL, " +
                "dispatched_at INTEGER, " +
                "PRIMARY KEY(person_id, occurrence_date, lead_days))");
        createBirthdayGifts(db);
        addGiftDate(db);
        createBirthdayReminderState(db);
        createGiftIdeas(db);
        ContactProfileStore.create(db);
        saveSettings(db, new AppSettings());
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) createBirthdayGifts(db);
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE reminder_log ADD COLUMN dispatched_at INTEGER");
            db.execSQL("UPDATE reminder_log SET dispatched_at = updated_at");
            createBirthdayReminderState(db);
        }
        if (oldVersion >= 2 && oldVersion < 4) {
            db.execSQL("ALTER TABLE birthday_gifts ADD COLUMN product_link TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE birthday_gifts ADD COLUMN recorded_at INTEGER NOT NULL DEFAULT 0");
        }
        if (oldVersion < 5) createGiftIdeas(db);
        if (oldVersion < 6) ContactProfileStore.create(db);
        if (oldVersion < 7) addGiftDate(db);
    }

    private static void addGiftDate(SQLiteDatabase db) {
        db.execSQL("ALTER TABLE birthday_gifts ADD COLUMN sent_on TEXT");
    }

    private static void createBirthdayReminderState(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE birthday_reminder_state (" +
                "person_id TEXT NOT NULL REFERENCES people(id) ON DELETE CASCADE, birthday TEXT NOT NULL, " +
                "wished INTEGER NOT NULL, snooze_at INTEGER, PRIMARY KEY(person_id, birthday))");
    }

    private static void createBirthdayGifts(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE birthday_gifts (" +
                "person_id TEXT NOT NULL REFERENCES people(id) ON DELETE CASCADE, id TEXT NOT NULL, " +
                "birthday_year INTEGER NOT NULL CHECK(birthday_year BETWEEN 1900 AND 9999), name TEXT NOT NULL, " +
                "price_fen INTEGER CHECK(price_fen >= 0), purchase_source TEXT NOT NULL, " +
                "product_link TEXT NOT NULL DEFAULT '', notes TEXT NOT NULL, recorded_at INTEGER NOT NULL DEFAULT 0, " +
                "PRIMARY KEY(person_id, id))");
        db.execSQL("CREATE INDEX idx_birthday_gifts_person_year ON birthday_gifts(person_id, birthday_year DESC)");
    }

    private static void createGiftIdeas(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE gift_ideas (" +
                "id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, price_fen INTEGER CHECK(price_fen >= 0), " +
                "product_link TEXT NOT NULL, purchase_source TEXT NOT NULL, notes TEXT NOT NULL, " +
                "person_id TEXT REFERENCES people(id) ON DELETE SET NULL, created_at INTEGER NOT NULL, " +
                "status TEXT NOT NULL CHECK(status IN ('CONSIDERING', 'DECIDED', 'PURCHASED', 'GIVEN')), " +
                "photo BLOB, history_person_id TEXT, history_gift_id TEXT, " +
                "CHECK ((history_person_id IS NULL) = (history_gift_id IS NULL)), " +
                "UNIQUE(history_person_id, history_gift_id), " +
                "FOREIGN KEY(history_person_id, history_gift_id) REFERENCES birthday_gifts(person_id, id) ON DELETE SET NULL)");
        db.execSQL("CREATE INDEX idx_gift_ideas_person_created ON gift_ideas(person_id, created_at DESC)");
    }

    List<Person> listPeople() {
        List<Person> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("people", null, null, null, null, null, "active DESC, name COLLATE NOCASE")) {
            while (cursor.moveToNext()) result.add(readPerson(cursor));
        }
        return result;
    }

    Person getPerson(String id) {
        try (Cursor cursor = getReadableDatabase().query("people", null, "id = ?", new String[]{id}, null, null, null, "1")) {
            return cursor.moveToFirst() ? readPerson(cursor) : null;
        }
    }

    void savePerson(Person person) {
        person.validate();
        person.updatedAt = System.currentTimeMillis();
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContactProfileStore.resolveGroup(db, person, person.groupId);
            upsertPerson(db, person);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    void restoreBackup(List<Person> people, List<BirthdayGift.Snapshot> gifts, List<GiftIdea.Snapshot> ideas,
                       List<ContactGroup> groups, Map<String, ContactProfileStore.Snapshot> profiles, AppSettings settings) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Map<String, String> groupIds = new HashMap<>();
            for (ContactGroup group : groups) groupIds.put(group.id(), ContactProfileStore.restoreGroup(db, group));
            for (Person person : people) {
                ContactProfileStore.Snapshot profile = profiles.get(person.id);
                if (profile != null) {
                    String incoming = profile.groupId();
                    ContactProfileStore.resolveGroup(db, person, groupIds.getOrDefault(incoming, incoming));
                } else {
                    Person local = getPerson(person.id);
                    String groupId = local == null ? ContactProfileStore.legacyGroup(db, person.relationship) : local.groupId;
                    ContactProfileStore.resolveGroup(db, person, groupId);
                }
                upsertPerson(db, person);
                if (profile != null) ContactProfileStore.restore(db, person.id, profile);
            }
            for (BirthdayGift.Snapshot snapshot : gifts) {
                BirthdayGift gift = snapshot.gift();
                // Another device may have converted this idea for a different recipient.
                GiftIdea.History local = gift.id.startsWith(GiftIdea.HISTORY_PREFIX) ? findConvertedGift(db, gift.id) : null;
                if (local == null || local.personId().equals(gift.personId)) saveGift(db, gift, snapshot.includesSentDate());
            }
            for (GiftIdea.Snapshot snapshot : ideas) {
                GiftIdea idea = snapshot.idea();
                upsertIdea(db, idea, true, snapshot.photo());
                GiftIdea.History history = findConvertedGift(db, GiftIdea.historyId(idea.id()));
                if (history == null && idea.history() != null) throw new IllegalArgumentException("备份缺少灵感关联的生日礼物");
                if (history != null) {
                    db.update("gift_ideas", historyValues(history), "id = ? AND history_gift_id IS NULL",
                            new String[]{idea.id()});
                }
            }
            if (settings != null) saveSettings(db, settings);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static void upsertPerson(SQLiteDatabase db, Person person) {
        ContentValues values = personValues(person);
        // REPLACE deletes the old row, which would also delete its birthday gifts.
        if (db.update("people", values, "id = ?", new String[]{person.id}) == 0) {
            db.insertOrThrow("people", null, values);
        }
    }

    void deletePerson(String id) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("reminder_log", "person_id = ?", new String[]{id});
            db.delete("people", "id = ?", new String[]{id});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    List<BirthdayGift> listGifts(String personId) {
        List<BirthdayGift> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("birthday_gifts", null, "person_id = ?",
                new String[]{personId}, null, null, "birthday_year DESC, name COLLATE NOCASE, id")) {
            while (cursor.moveToNext()) result.add(readGift(cursor));
        }
        return result;
    }

    AnnualReview.Data annualReview() {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransactionNonExclusive();
        try {
            List<AnnualReview.Entry> gifts = new ArrayList<>();
            try (Cursor cursor = db.rawQuery("SELECT g.*, p.name AS recipient_name, p.group_id, c.name AS group_name, " +
                    "CASE WHEN i.photo IS NOT NULL THEN i.id END AS photo_idea FROM birthday_gifts g " +
                    "JOIN people p ON p.id = g.person_id LEFT JOIN contact_groups c ON c.id = p.group_id " +
                    "LEFT JOIN gift_ideas i ON i.history_person_id = g.person_id AND i.history_gift_id = g.id", null)) {
                while (cursor.moveToNext()) {
                    gifts.add(new AnnualReview.Entry(readGift(cursor), string(cursor, "recipient_name"),
                            string(cursor, "group_id"), string(cursor, "group_name"), string(cursor, "photo_idea")));
                }
            }
            Map<Integer, Integer> ideas = new HashMap<>();
            try (Cursor cursor = db.rawQuery("SELECT created_at FROM gift_ideas", null)) {
                while (cursor.moveToNext()) ideas.merge(AnnualReview.ideaYear(cursor.getLong(0)), 1, Integer::sum);
            }
            Map<Integer, Integer> notes = new HashMap<>();
            try (Cursor cursor = db.rawQuery("SELECT substr(note_date, 1, 4), count(*) FROM contact_notes GROUP BY 1", null)) {
                while (cursor.moveToNext()) notes.put(cursor.getInt(0), cursor.getInt(1));
            }
            db.setTransactionSuccessful();
            return new AnnualReview.Data(gifts, ideas, notes);
        } finally { db.endTransaction(); }
    }

    BirthdayGift latestGift(String personId) {
        try (Cursor cursor = getReadableDatabase().query("birthday_gifts", null, "person_id = ?",
                new String[]{personId}, null, null, "birthday_year DESC, recorded_at DESC, name COLLATE NOCASE, id", "1")) {
            return cursor.moveToFirst() ? readGift(cursor) : null;
        }
    }

    private static BirthdayGift readGift(Cursor cursor) {
        int priceColumn = cursor.getColumnIndexOrThrow("price_fen");
        Long priceFen = cursor.isNull(priceColumn) ? null : cursor.getLong(priceColumn);
        String sentOn = string(cursor, "sent_on");
        return new BirthdayGift(string(cursor, "id"), string(cursor, "person_id"), integer(cursor, "birthday_year"),
                string(cursor, "name"), priceFen, string(cursor, "purchase_source"),
                string(cursor, "product_link"), string(cursor, "notes"), longValue(cursor, "recorded_at"),
                sentOn == null ? null : LocalDate.parse(sentOn));
    }

    void saveGift(BirthdayGift gift) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            saveGift(db, gift, true);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    private static void saveGift(SQLiteDatabase db, BirthdayGift gift, boolean replaceDate) {
        ContentValues values = giftValues(gift);
        if (!replaceDate) values.remove("sent_on");
        // Updating in place keeps any gift idea linked to the history row.
        if (db.update("birthday_gifts", values, "person_id = ? AND id = ?", new String[]{gift.personId, gift.id}) == 0) {
            db.insertOrThrow("birthday_gifts", null, values);
        }
    }

    private static ContentValues giftValues(BirthdayGift gift) {
        ContentValues values = new ContentValues();
        values.put("id", gift.id);
        values.put("person_id", gift.personId);
        values.put("birthday_year", gift.year);
        values.put("name", gift.name);
        values.put("price_fen", gift.priceFen);
        values.put("purchase_source", gift.purchaseSource);
        values.put("product_link", gift.productLink);
        values.put("notes", gift.notes);
        values.put("recorded_at", gift.recordedAt);
        values.put("sent_on", gift.sentOn == null ? null : gift.sentOn.toString());
        return values;
    }

    void deleteGift(BirthdayGift gift) {
        getWritableDatabase().delete("birthday_gifts", "person_id = ? AND id = ?", new String[]{gift.personId, gift.id});
    }

    BirthdayGift getGift(GiftIdea.History history) {
        try (Cursor cursor = getReadableDatabase().query("birthday_gifts", null, "person_id = ? AND id = ?",
                new String[]{history.personId(), history.giftId()}, null, null, null)) {
            return cursor.moveToFirst() ? readGift(cursor) : null;
        }
    }

    boolean isGiftLinked(BirthdayGift gift) {
        try (Cursor cursor = getReadableDatabase().query("gift_ideas", new String[]{"id"},
                "history_person_id = ? AND history_gift_id = ?", new String[]{gift.personId, gift.id},
                null, null, null, "1")) {
            return cursor.moveToFirst();
        }
    }

    private static GiftIdea.History findConvertedGift(SQLiteDatabase db, String giftId) {
        try (Cursor cursor = db.query("birthday_gifts", new String[]{"person_id"}, "id = ?",
                new String[]{giftId}, null, null, "recorded_at, person_id", "1")) {
            return cursor.moveToFirst() ? new GiftIdea.History(cursor.getString(0), giftId) : null;
        }
    }

    List<GiftIdea> listIdeas(String personId, boolean unsentOnly) {
        String where = personId == null ? "1" : "person_id = ?";
        if (unsentOnly) where += " AND status <> 'GIVEN'";
        List<GiftIdea> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("gift_ideas", IDEA_COLUMNS, where,
                personId == null ? null : new String[]{personId}, null, null, "created_at DESC, id")) {
            while (cursor.moveToNext()) result.add(readIdea(cursor));
        }
        return result;
    }

    GiftIdea getIdea(String id) {
        return getIdea(getReadableDatabase(), id);
    }

    private static GiftIdea getIdea(SQLiteDatabase db, String id) {
        try (Cursor cursor = db.query("gift_ideas", IDEA_COLUMNS, "id = ?", new String[]{id}, null, null, null)) {
            return cursor.moveToFirst() ? readIdea(cursor) : null;
        }
    }

    private static GiftIdea readIdea(Cursor cursor) {
        int priceColumn = cursor.getColumnIndexOrThrow("price_fen");
        Long price = cursor.isNull(priceColumn) ? null : cursor.getLong(priceColumn);
        String historyGift = string(cursor, "history_gift_id");
        GiftIdea.History history = historyGift == null ? null
                : new GiftIdea.History(string(cursor, "history_person_id"), historyGift);
        return new GiftIdea(string(cursor, "id"), string(cursor, "name"), price, string(cursor, "product_link"),
                string(cursor, "purchase_source"), string(cursor, "person_id"), string(cursor, "notes"),
                longValue(cursor, "created_at"), GiftIdea.Status.valueOf(string(cursor, "status")),
                integer(cursor, "has_photo") != 0, history);
    }

    byte[] getIdeaPhoto(String id) {
        try (Cursor cursor = getReadableDatabase().query("gift_ideas", new String[]{"photo"}, "id = ?",
                new String[]{id}, null, null, null)) {
            return cursor.moveToFirst() ? cursor.getBlob(0) : null;
        }
    }

    void saveIdea(GiftIdea idea, boolean replacePhoto, byte[] photo) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            upsertIdea(db, idea, replacePhoto, photo);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    private static void upsertIdea(SQLiteDatabase db, GiftIdea idea, boolean replacePhoto, byte[] photo) {
        ContentValues values = new ContentValues();
        values.put("id", idea.id());
        values.put("name", idea.name());
        values.put("price_fen", idea.priceFen());
        values.put("product_link", idea.productLink());
        values.put("purchase_source", idea.purchaseSource());
        values.put("person_id", idea.personId());
        values.put("notes", idea.notes());
        values.put("created_at", idea.createdAt());
        values.put("status", idea.status().name());
        if (replacePhoto) values.put("photo", photo);
        if (db.update("gift_ideas", values, "id = ?", new String[]{idea.id()}) == 0) {
            db.insertOrThrow("gift_ideas", null, values);
        }
    }

    void setIdeaStatus(String id, GiftIdea.Status status) {
        ContentValues values = new ContentValues();
        values.put("status", status.name());
        getWritableDatabase().update("gift_ideas", values, "id = ?", new String[]{id});
    }

    void deleteIdea(String id) {
        getWritableDatabase().delete("gift_ideas", "id = ?", new String[]{id});
    }

    GiftIdea.History convertIdea(String id, String personId, int year, Long actualPrice, LocalDate sentOn) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            GiftIdea idea = getIdea(db, id);
            if (idea == null) throw new IllegalArgumentException("这条礼物灵感已删除");
            if (idea.history() != null) {
                db.setTransactionSuccessful();
                return idea.history();
            }
            if (idea.status() != GiftIdea.Status.GIVEN) throw new IllegalArgumentException("请先标记为已送出");
            if (personId == null) throw new IllegalArgumentException("请选择收礼人");
            GiftIdea.History history = findConvertedGift(db, GiftIdea.historyId(id));
            if (history == null) {
                BirthdayGift gift = idea.toGift(personId, year, actualPrice, System.currentTimeMillis(), sentOn);
                db.insertOrThrow("birthday_gifts", null, giftValues(gift));
                history = new GiftIdea.History(gift.personId, gift.id);
            }
            ContentValues values = historyValues(history);
            values.put("person_id", history.personId());
            db.update("gift_ideas", values, "id = ?", new String[]{id});
            db.setTransactionSuccessful();
            return history;
        } finally { db.endTransaction(); }
    }

    private static ContentValues historyValues(GiftIdea.History history) {
        ContentValues values = new ContentValues();
        values.put("history_person_id", history.personId());
        values.put("history_gift_id", history.giftId());
        return values;
    }

    AppSettings getSettings() {
        try (Cursor cursor = getReadableDatabase().query("settings", null, "singleton = 1", null, null, null, null, "1")) {
            if (!cursor.moveToFirst()) {
                AppSettings defaults = new AppSettings();
                saveSettings(defaults);
                return defaults;
            }
            AppSettings value = new AppSettings();
            value.displayName = string(cursor, "display_name");
            value.recipientEmail = string(cursor, "recipient_email");
            value.reminderHour = integer(cursor, "reminder_hour");
            value.notificationsEnabled = integer(cursor, "notifications_enabled") == 1;
            value.emailEnabled = integer(cursor, "email_enabled") == 1;
            value.smtpProvider = string(cursor, "smtp_provider");
            value.smtpHost = string(cursor, "smtp_host");
            value.smtpPort = integer(cursor, "smtp_port");
            value.smtpUsername = string(cursor, "smtp_username");
            value.senderName = string(cursor, "sender_name");
            return value;
        }
    }

    void saveSettings(AppSettings settings) {
        settings.validate();
        saveSettings(getWritableDatabase(), settings);
    }

    boolean isBirthdayWished(String personId, LocalDate birthday) {
        try (Cursor cursor = getReadableDatabase().query("birthday_reminder_state", new String[]{"wished"},
                "person_id = ? AND birthday = ?", new String[]{personId, birthday.toString()},
                null, null, null, "1")) {
            return cursor.moveToFirst() && cursor.getInt(0) != 0;
        }
    }

    void setBirthdayWished(String personId, LocalDate birthday, boolean wished) {
        if (!wished) {
            getWritableDatabase().delete("birthday_reminder_state", "person_id = ? AND birthday = ?",
                    new String[]{personId, birthday.toString()});
            return;
        }
        ContentValues values = new ContentValues();
        values.put("person_id", personId);
        values.put("birthday", birthday.toString());
        values.put("wished", 1);
        getWritableDatabase().replaceOrThrow("birthday_reminder_state", null, values);
    }

    boolean snooze(String personId, LocalDate birthday, long triggerAt) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues identity = new ContentValues();
            identity.put("person_id", personId);
            identity.put("birthday", birthday.toString());
            identity.put("wished", 0);
            db.insertWithOnConflict("birthday_reminder_state", null, identity, SQLiteDatabase.CONFLICT_IGNORE);
            ContentValues values = new ContentValues();
            values.put("snooze_at", triggerAt);
            boolean saved = db.update("birthday_reminder_state", values, "person_id = ? AND birthday = ? AND wished = 0",
                    new String[]{personId, birthday.toString()}) == 1;
            db.setTransactionSuccessful();
            return saved;
        } finally { db.endTransaction(); }
    }

    List<Snooze> listSnoozes() {
        List<Snooze> snoozes = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("birthday_reminder_state",
                new String[]{"person_id", "birthday", "snooze_at"}, "wished = 0 AND snooze_at IS NOT NULL",
                null, null, null, null)) {
            while (cursor.moveToNext()) {
                snoozes.add(new Snooze(cursor.getString(0), LocalDate.parse(cursor.getString(1)), cursor.getLong(2)));
            }
        }
        return snoozes;
    }

    boolean clearSnooze(Snooze snooze) {
        return getWritableDatabase().delete("birthday_reminder_state",
                "person_id = ? AND birthday = ? AND wished = 0 AND snooze_at = ?",
                new String[]{snooze.personId(), snooze.birthday().toString(), String.valueOf(snooze.triggerAt())}) == 1;
    }

    boolean wasReminderDispatched(String personId, LocalDate date, int leadDays) {
        try (Cursor cursor = getReadableDatabase().query("reminder_log", new String[]{"dispatched_at"},
                "person_id = ? AND occurrence_date = ? AND lead_days = ?",
                new String[]{personId, date.toString(), String.valueOf(leadDays)}, null, null, null, "1")) {
            return cursor.moveToFirst() && !cursor.isNull(0);
        }
    }

    boolean claimReminder(ReminderPlan plan, long now) {
        ContentValues values = new ContentValues();
        values.put("person_id", plan.person.id);
        values.put("occurrence_date", plan.birthday.toString());
        values.put("lead_days", plan.leadDays);
        values.put("email_status", "pending");
        values.put("updated_at", now);
        values.put("dispatched_at", now);
        return getWritableDatabase().insertWithOnConflict("reminder_log", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1;
    }

    boolean wasEmailSent(String personId, String occurrenceDate, int leadDays) {
        try (Cursor cursor = getReadableDatabase().query("reminder_log", new String[]{"email_status"},
                "person_id = ? AND occurrence_date = ? AND lead_days = ?",
                new String[]{personId, occurrenceDate, String.valueOf(leadDays)}, null, null, null, "1")) {
            return cursor.moveToFirst() && "sent".equals(cursor.getString(0));
        }
    }

    void recordEmailResult(String personId, String occurrenceDate, int leadDays, boolean sent, String error) {
        ContentValues values = new ContentValues();
        values.put("person_id", personId);
        values.put("occurrence_date", occurrenceDate);
        values.put("lead_days", leadDays);
        values.put("email_status", sent ? "sent" : "failed");
        values.put("last_error", error == null ? "" : error.substring(0, Math.min(error.length(), 300)));
        values.put("updated_at", System.currentTimeMillis());
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            int attempts = 0;
            try (Cursor cursor = db.query("reminder_log", new String[]{"attempts"},
                    "person_id = ? AND occurrence_date = ? AND lead_days = ?",
                    new String[]{personId, occurrenceDate, String.valueOf(leadDays)}, null, null, null, "1")) {
                if (cursor.moveToFirst()) attempts = cursor.getInt(0);
            }
            values.put("attempts", attempts + 1);
            if (db.update("reminder_log", values, "person_id = ? AND occurrence_date = ? AND lead_days = ?",
                    new String[]{personId, occurrenceDate, String.valueOf(leadDays)}) == 0) {
                values.put("dispatched_at", System.currentTimeMillis());
                db.insertOrThrow("reminder_log", null, values);
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    private static void saveSettings(SQLiteDatabase db, AppSettings value) {
        ContentValues row = new ContentValues();
        row.put("singleton", 1);
        row.put("display_name", value.displayName);
        row.put("recipient_email", value.recipientEmail);
        row.put("reminder_hour", value.reminderHour);
        row.put("notifications_enabled", value.notificationsEnabled ? 1 : 0);
        row.put("email_enabled", value.emailEnabled ? 1 : 0);
        row.put("smtp_provider", value.smtpProvider);
        row.put("smtp_host", value.smtpHost);
        row.put("smtp_port", value.smtpPort);
        row.put("smtp_username", value.smtpUsername);
        row.put("sender_name", value.senderName);
        db.insertWithOnConflict("settings", null, row, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private static ContentValues personValues(Person person) {
        ContentValues values = new ContentValues();
        values.put("id", person.id);
        values.put("name", person.name);
        values.put("relationship", person.relationship);
        values.put("group_id", person.groupId);
        values.put("calendar_type", person.calendarType);
        values.put("month", person.month);
        values.put("day", person.day);
        if (person.birthYear == null) values.putNull("birth_year"); else values.put("birth_year", person.birthYear);
        values.put("is_leap_month", person.leapMonth ? 1 : 0);
        values.put("leap_month_policy", person.leapMonthPolicy);
        values.put("short_month_policy", person.shortMonthPolicy);
        values.put("feb29_policy", person.feb29Policy);
        values.put("reminder_days", new JSONArray(person.reminderDays).toString());
        values.put("notes", person.notes);
        values.put("active", person.active ? 1 : 0);
        values.put("created_at", person.createdAt);
        values.put("updated_at", person.updatedAt);
        return values;
    }

    private static Person readPerson(Cursor cursor) {
        Person person = new Person();
        person.id = string(cursor, "id");
        person.name = string(cursor, "name");
        person.relationship = string(cursor, "relationship");
        person.groupId = string(cursor, "group_id");
        person.calendarType = string(cursor, "calendar_type");
        person.month = integer(cursor, "month");
        person.day = integer(cursor, "day");
        int birthYearColumn = cursor.getColumnIndexOrThrow("birth_year");
        person.birthYear = cursor.isNull(birthYearColumn) ? null : cursor.getInt(birthYearColumn);
        person.leapMonth = integer(cursor, "is_leap_month") == 1;
        person.leapMonthPolicy = string(cursor, "leap_month_policy");
        person.shortMonthPolicy = string(cursor, "short_month_policy");
        person.feb29Policy = string(cursor, "feb29_policy");
        person.reminderDays = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(string(cursor, "reminder_days"));
            for (int index = 0; index < array.length(); index++) person.reminderDays.add(array.getInt(index));
        } catch (JSONException ignored) { person.reminderDays.add(0); }
        person.notes = string(cursor, "notes");
        person.active = integer(cursor, "active") == 1;
        person.createdAt = longValue(cursor, "created_at");
        person.updatedAt = longValue(cursor, "updated_at");
        return person;
    }

    private static String string(Cursor cursor, String column) { return cursor.getString(cursor.getColumnIndexOrThrow(column)); }
    private static int integer(Cursor cursor, String column) { return cursor.getInt(cursor.getColumnIndexOrThrow(column)); }
    private static long longValue(Cursor cursor, String column) { return cursor.getLong(cursor.getColumnIndexOrThrow(column)); }
}
