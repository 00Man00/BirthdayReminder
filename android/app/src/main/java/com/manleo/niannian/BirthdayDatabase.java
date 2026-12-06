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
import java.util.List;

final class BirthdayDatabase extends SQLiteOpenHelper {
    private static final String DATABASE_NAME = "niannian-offline.db";
    private static final int DATABASE_VERSION = 4;

    record Snooze(String personId, LocalDate birthday, long triggerAt) { }

    BirthdayDatabase(Context context) {
        super(context.getApplicationContext(), DATABASE_NAME, null, DATABASE_VERSION);
    }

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
        createBirthdayReminderState(db);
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
            upsertPerson(db, person);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    void restoreBackup(List<Person> people, List<BirthdayGift> gifts, AppSettings settings) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (Person person : people) upsertPerson(db, person);
            for (BirthdayGift gift : gifts) saveGift(db, gift);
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

    BirthdayGift latestGift(String personId) {
        try (Cursor cursor = getReadableDatabase().query("birthday_gifts", null, "person_id = ?",
                new String[]{personId}, null, null, "birthday_year DESC, recorded_at DESC, name COLLATE NOCASE, id", "1")) {
            return cursor.moveToFirst() ? readGift(cursor) : null;
        }
    }

    private static BirthdayGift readGift(Cursor cursor) {
        int priceColumn = cursor.getColumnIndexOrThrow("price_fen");
        Long priceFen = cursor.isNull(priceColumn) ? null : cursor.getLong(priceColumn);
        return new BirthdayGift(string(cursor, "id"), string(cursor, "person_id"), integer(cursor, "birthday_year"),
                string(cursor, "name"), priceFen, string(cursor, "purchase_source"),
                string(cursor, "product_link"), string(cursor, "notes"), longValue(cursor, "recorded_at"));
    }

    void saveGift(BirthdayGift gift) {
        saveGift(getWritableDatabase(), gift);
    }

    private static void saveGift(SQLiteDatabase db, BirthdayGift gift) {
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
        db.replaceOrThrow("birthday_gifts", null, values);
    }

    void deleteGift(BirthdayGift gift) {
        getWritableDatabase().delete("birthday_gifts", "person_id = ? AND id = ?", new String[]{gift.personId, gift.id});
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
