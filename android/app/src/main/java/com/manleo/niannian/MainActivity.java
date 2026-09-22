package com.manleo.niannian;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class MainActivity extends Activity {
    private static final int IMPORT_REQUEST = 21;
    private static final int EXPORT_REQUEST = 22;
    private static final int NOTIFICATION_REQUEST = 23;
    private static final ZoneId CHINA_ZONE = ZoneId.of("Asia/Shanghai");

    private BirthdayDatabase database;
    private final List<Person> people = new ArrayList<>();
    private PersonAdapter adapter;
    private TextView summary;
    private TextView permissionNotice;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        database = new BirthdayDatabase(this);
        getWindow().setStatusBarColor(getColor(R.color.plum));
        getWindow().setNavigationBarColor(getColor(R.color.paper));
        setContentView(buildScreen());
        requestNotificationPermission();
        ReminderScheduler.scheduleAll(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private View buildScreen() {
        LinearLayout root = vertical();
        root.setBackgroundColor(getColor(R.color.paper));

        TextView title = text("念念", 30, true);
        title.setTextColor(getColor(R.color.plum));
        root.addView(title, margins(matchWrap(), 20, 18, 20, 0));
        TextView subtitle = text("中国大陆离线版 · 数据保存在本机", 14, false);
        root.addView(subtitle, margins(matchWrap(), 20, 2, 20, 10));

        summary = text("", 17, true);
        summary.setPadding(dp(16), dp(16), dp(16), dp(16));
        summary.setBackgroundColor(0xFFFFFFFF);
        root.addView(summary, margins(matchWrap(), 16, 8, 16, 8));

        permissionNotice = text("", 13, false);
        permissionNotice.setTextColor(0xFF8A3A3A);
        permissionNotice.setPadding(dp(16), dp(8), dp(16), dp(8));
        permissionNotice.setOnClickListener(view -> openExactAlarmSettings());
        root.addView(permissionNotice, matchWrap());

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        Button add = button("添加生日");
        add.setOnClickListener(view -> showPersonDialog(null));
        Button settings = button("提醒设置");
        settings.setOnClickListener(view -> showSettingsDialog());
        Button importButton = button("导入");
        importButton.setOnClickListener(view -> chooseImport());
        Button exportButton = button("导出");
        exportButton.setOnClickListener(view -> chooseExport());
        for (Button value : new Button[]{add, settings, importButton, exportButton}) {
            actions.addView(value, new LinearLayout.LayoutParams(0, dp(48), 1));
        }
        root.addView(actions, margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 12, 6, 12, 6));

        TextView listTitle = text("生日列表（点击编辑，长按删除）", 15, true);
        root.addView(listTitle, margins(matchWrap(), 20, 12, 20, 6));
        ListView list = new ListView(this);
        list.setDividerHeight(1);
        adapter = new PersonAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> showPersonDialog(people.get(position)));
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            confirmDelete(people.get(position));
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return root;
    }

    private void refresh() {
        people.clear();
        people.addAll(database.listPeople());
        if (adapter != null) adapter.notifyDataSetChanged();
        Person nextPerson = null;
        BirthdayCalculator.Occurrence next = null;
        LocalDate today = LocalDate.now(CHINA_ZONE);
        for (Person person : people) {
            if (!person.active) continue;
            try {
                BirthdayCalculator.Occurrence value = BirthdayCalculator.nextOccurrence(person, today);
                if (next == null || value.date.isBefore(next.date)) { next = value; nextPerson = person; }
            } catch (RuntimeException ignored) { }
        }
        if (next == null) summary.setText("还没有生日资料\n点击“添加生日”开始使用");
        else summary.setText("下一次：" + nextPerson.name + " · " + next.date + "\n还有 " + next.daysFrom(today) + " 天 · " + nextPerson.birthdayLabel());
        updatePermissionNotice();
    }

    private void updatePermissionNotice() {
        boolean exactMissing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !((AlarmManager) getSystemService(ALARM_SERVICE)).canScheduleExactAlarms();
        if (exactMissing) {
            permissionNotice.setVisibility(View.VISIBLE);
            permissionNotice.setText("为保证准时提醒，请点击这里允许“闹钟和提醒”权限。未授权时系统可能延迟提醒。");
        } else permissionNotice.setVisibility(View.GONE);
    }

    private void showPersonDialog(Person existing) {
        Person draft = existing == null ? new Person() : existing.copy();
        ScrollView scroll = new ScrollView(this);
        LinearLayout form = vertical();
        form.setPadding(dp(20), dp(8), dp(20), dp(8));
        scroll.addView(form);

        EditText name = edit(draft.name, "姓名");
        EditText relationship = edit(draft.relationship, "关系，例如朋友、家人");
        Spinner calendar = spinner(new String[]{"公历", "农历"}, draft.calendarType.equals("lunar") ? 1 : 0);
        EditText month = number(String.valueOf(draft.month), "月份 1-12");
        EditText day = number(String.valueOf(draft.day), "日期");
        EditText year = number(draft.birthYear == null ? "" : String.valueOf(draft.birthYear), "出生年份（可不填）");
        EditText reminderDays = edit(joinNumbers(draft.reminderDays), "提前天数，例如 7,0");
        EditText notes = edit(draft.notes, "备注（可不填）");
        notes.setMinLines(2);
        CheckBox active = check("启用提醒", draft.active);

        LinearLayout lunarOptions = vertical();
        CheckBox leap = check("这是闰月生日", draft.leapMonth);
        Spinner leapPolicy = spinner(new String[]{"有同一闰月时按闰月，否则按普通月", "每年按普通月份", "只在同一闰月年份提醒"},
                indexOf(new String[]{"leap_if_exists_else_regular", "regular_every_year", "same_leap_month_only"}, draft.leapMonthPolicy));
        Spinner shortPolicy = spinner(new String[]{"小月没有该日时按月末", "顺延到下月初一", "跳过该年"},
                indexOf(new String[]{"last_day", "next_month_first", "skip_year"}, draft.shortMonthPolicy));
        lunarOptions.addView(leap);
        lunarOptions.addView(labeled("闰月规则", leapPolicy));
        lunarOptions.addView(labeled("农历小月规则", shortPolicy));

        LinearLayout febOptions = vertical();
        Spinner febPolicy = spinner(new String[]{"非闰年按 2 月 28 日", "非闰年按 3 月 1 日", "只在闰年提醒"},
                indexOf(new String[]{"feb_28", "mar_01", "leap_years_only"}, draft.feb29Policy));
        febOptions.addView(labeled("2 月 29 日规则", febPolicy));

        form.addView(labeled("姓名", name));
        form.addView(labeled("关系", relationship));
        form.addView(labeled("生日类型", calendar));
        form.addView(labeled("月份", month));
        form.addView(labeled("日期", day));
        form.addView(labeled("出生年份", year));
        form.addView(lunarOptions);
        form.addView(febOptions);
        form.addView(labeled("提醒天数", reminderDays));
        form.addView(labeled("备注", notes));
        form.addView(active);

        Runnable updateOptions = () -> {
            boolean lunar = calendar.getSelectedItemPosition() == 1;
            lunarOptions.setVisibility(lunar ? View.VISIBLE : View.GONE);
            febOptions.setVisibility(!lunar && value(month, 0) == 2 && value(day, 0) == 29 ? View.VISIBLE : View.GONE);
        };
        calendar.setOnItemSelectedListener(new SimpleSelectedListener(updateOptions));
        month.setOnFocusChangeListener((view, focused) -> { if (!focused) updateOptions.run(); });
        day.setOnFocusChangeListener((view, focused) -> { if (!focused) updateOptions.run(); });
        updateOptions.run();

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(existing == null ? "添加生日" : "编辑生日")
                .setView(scroll)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                draft.name = name.getText().toString();
                draft.relationship = relationship.getText().toString();
                draft.calendarType = calendar.getSelectedItemPosition() == 1 ? "lunar" : "solar";
                draft.month = requiredNumber(month, "月份");
                draft.day = requiredNumber(day, "日期");
                draft.birthYear = year.getText().toString().trim().isEmpty() ? null : requiredNumber(year, "出生年份");
                draft.reminderDays = parseReminderDays(reminderDays.getText().toString());
                draft.notes = notes.getText().toString();
                draft.active = active.isChecked();
                draft.leapMonth = draft.calendarType.equals("lunar") && leap.isChecked();
                draft.leapMonthPolicy = new String[]{"leap_if_exists_else_regular", "regular_every_year", "same_leap_month_only"}[leapPolicy.getSelectedItemPosition()];
                draft.shortMonthPolicy = new String[]{"last_day", "next_month_first", "skip_year"}[shortPolicy.getSelectedItemPosition()];
                draft.feb29Policy = new String[]{"feb_28", "mar_01", "leap_years_only"}[febPolicy.getSelectedItemPosition()];
                if (draft.id == null || draft.id.isBlank()) draft.id = UUID.randomUUID().toString();
                draft.validate();
                database.savePerson(draft);
                ReminderScheduler.scheduleAll(this);
                refresh();
                dialog.dismiss();
            } catch (Exception error) { toast(error.getMessage()); }
        }));
        dialog.show();
    }

    private void showSettingsDialog() {
        AppSettings settings = database.getSettings();
        SecretStore secrets = new SecretStore(this);
        ScrollView scroll = new ScrollView(this);
        LinearLayout form = vertical();
        form.setPadding(dp(20), dp(8), dp(20), dp(8));
        scroll.addView(form);
        TextView hint = text("邮件直接通过你的国内邮箱发送。请在 QQ/163 邮箱中开启 SMTP，并填写“授权码”，不要填写邮箱登录密码。授权码只在本机加密保存。", 13, false);
        hint.setTextColor(getColor(R.color.plum));
        form.addView(hint, margins(matchWrap(), 0, 0, 0, 10));
        EditText hour = number(String.valueOf(settings.reminderHour), "0-23");
        CheckBox notifications = check("启用本地系统通知", settings.notificationsEnabled);
        CheckBox emailEnabled = check("启用自动邮件提醒", settings.emailEnabled);
        Spinner provider = spinner(new String[]{"QQ 邮箱", "163 邮箱", "自定义 SMTP"},
                settings.smtpProvider.equals("163") ? 1 : settings.smtpProvider.equals("custom") ? 2 : 0);
        EditText host = edit(settings.smtpHost, "SMTP 服务器");
        EditText port = number(String.valueOf(settings.smtpPort), "端口，通常为 465");
        EditText username = edit(settings.smtpUsername, "发件邮箱");
        username.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText code = edit("", secrets.get("smtp_authorization_code").isEmpty() ? "SMTP 授权码" : "授权码已保存；留空则不修改");
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        EditText recipient = edit(settings.recipientEmail, "收件邮箱");
        recipient.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText senderName = edit(settings.senderName, "发件人名称");
        Button test = button("发送测试邮件");

        form.addView(labeled("每天提醒时间（北京时间）", hour));
        form.addView(notifications);
        form.addView(emailEnabled);
        form.addView(labeled("邮箱服务商", provider));
        form.addView(labeled("SMTP 服务器", host));
        form.addView(labeled("SMTP 端口", port));
        form.addView(labeled("发件邮箱", username));
        form.addView(labeled("SMTP 授权码", code));
        form.addView(labeled("收件邮箱", recipient));
        form.addView(labeled("发件人名称", senderName));
        form.addView(test);

        provider.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            boolean initialized;
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!initialized) { initialized = true; return; }
                if (position == 0) { host.setText("smtp.qq.com"); port.setText("465"); }
                else if (position == 1) { host.setText("smtp.163.com"); port.setText("465"); }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });

        test.setOnClickListener(view -> {
            try {
                AppSettings candidate = collectSettings(settings, hour, notifications, emailEnabled, provider, host, port, username, recipient, senderName);
                candidate.emailEnabled = true;
                candidate.validate();
                String authorizationCode = code.getText().toString().trim();
                if (authorizationCode.isEmpty()) authorizationCode = secrets.get("smtp_authorization_code");
                if (authorizationCode.isEmpty()) throw new IllegalArgumentException("请填写 SMTP 授权码");
                test.setEnabled(false);
                String finalCode = authorizationCode;
                new Thread(() -> {
                    try {
                        SmtpClient.send(candidate, finalCode, "念念测试邮件", "如果你收到这封邮件，说明手机可以直接通过国内邮箱发送生日提醒。\n\n测试时间：" + java.time.ZonedDateTime.now(CHINA_ZONE));
                        runOnUiThread(() -> { test.setEnabled(true); toast("测试邮件已发送"); });
                    } catch (Exception error) {
                        runOnUiThread(() -> { test.setEnabled(true); toast("发送失败：" + error.getMessage()); });
                    }
                }, "smtp-test").start();
            } catch (Exception error) { toast(error.getMessage()); }
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("提醒与邮箱设置")
                .setView(scroll)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                AppSettings candidate = collectSettings(settings, hour, notifications, emailEnabled, provider, host, port, username, recipient, senderName);
                String newCode = code.getText().toString().trim();
                if (candidate.emailEnabled && newCode.isEmpty() && secrets.get("smtp_authorization_code").isEmpty()) {
                    throw new IllegalArgumentException("启用邮件前请填写 SMTP 授权码");
                }
                database.saveSettings(candidate);
                if (!newCode.isEmpty()) secrets.put("smtp_authorization_code", newCode);
                ReminderScheduler.scheduleAll(this);
                refresh();
                dialog.dismiss();
                toast("提醒设置已保存");
            } catch (Exception error) { toast(error.getMessage()); }
        }));
        dialog.show();
    }

    private AppSettings collectSettings(AppSettings base, EditText hour, CheckBox notifications, CheckBox emailEnabled,
                                        Spinner provider, EditText host, EditText port, EditText username,
                                        EditText recipient, EditText senderName) {
        AppSettings value = new AppSettings();
        value.displayName = base.displayName;
        value.reminderHour = requiredNumber(hour, "提醒时间");
        value.notificationsEnabled = notifications.isChecked();
        value.emailEnabled = emailEnabled.isChecked();
        value.smtpProvider = new String[]{"qq", "163", "custom"}[provider.getSelectedItemPosition()];
        value.smtpHost = host.getText().toString();
        value.smtpPort = requiredNumber(port, "SMTP 端口");
        value.smtpUsername = username.getText().toString();
        value.recipientEmail = recipient.getText().toString();
        value.senderName = senderName.getText().toString();
        value.validate();
        return value;
    }

    private void confirmDelete(Person person) {
        new AlertDialog.Builder(this).setTitle("删除生日资料")
                .setMessage("确定删除“" + person.name + "”吗？")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (dialog, which) -> {
                    database.deletePerson(person.id);
                    ReminderScheduler.scheduleAll(this);
                    refresh();
                }).show();
    }

    private void chooseImport() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json");
        try { startActivityForResult(intent, IMPORT_REQUEST); }
        catch (ActivityNotFoundException error) { toast("没有可用的文件选择器"); }
    }

    private void chooseExport() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, "niannian-backup-" + LocalDate.now(CHINA_ZONE) + ".json");
        try { startActivityForResult(intent, EXPORT_REQUEST); }
        catch (ActivityNotFoundException error) { toast("没有可用的文件保存器"); }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        new Thread(() -> {
            try {
                if (requestCode == IMPORT_REQUEST) {
                    int count = BackupManager.importFrom(this, uri);
                    runOnUiThread(() -> { refresh(); toast("已导入 " + count + " 位联系人"); });
                } else if (requestCode == EXPORT_REQUEST) {
                    BackupManager.exportTo(this, uri);
                    runOnUiThread(() -> toast("备份已导出"));
                }
            } catch (Exception error) { runOnUiThread(() -> toast("操作失败：" + error.getMessage())); }
        }, "backup-io").start();
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_REQUEST);
        }
    }

    private void openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        try { startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName()))); }
        catch (ActivityNotFoundException error) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
    }

    private LinearLayout labeled(String label, View input) {
        LinearLayout block = vertical();
        TextView title = text(label, 13, true);
        block.addView(title);
        block.addView(input, matchWrap());
        block.setPadding(0, dp(5), 0, dp(5));
        return block;
    }

    private LinearLayout vertical() {
        LinearLayout value = new LinearLayout(this);
        value.setOrientation(LinearLayout.VERTICAL);
        return value;
    }

    private TextView text(String value, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(getColor(R.color.ink));
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private Button button(String label) { Button value = new Button(this); value.setText(label); value.setAllCaps(false); return value; }
    private CheckBox check(String label, boolean checked) { CheckBox value = new CheckBox(this); value.setText(label); value.setChecked(checked); return value; }
    private EditText edit(String value, String hint) { EditText field = new EditText(this); field.setText(value); field.setHint(hint); field.setSingleLine(false); return field; }
    private EditText number(String value, String hint) { EditText field = edit(value, hint); field.setInputType(InputType.TYPE_CLASS_NUMBER); field.setSingleLine(true); return field; }

    private Spinner spinner(String[] labels, int selected) {
        Spinner value = new Spinner(this);
        ArrayAdapter<String> choices = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        value.setAdapter(choices);
        value.setSelection(Math.max(0, selected));
        return value;
    }

    private static int indexOf(String[] values, String target) {
        for (int index = 0; index < values.length; index++) if (values[index].equals(target)) return index;
        return 0;
    }

    private static int value(EditText field, int fallback) {
        try { return Integer.parseInt(field.getText().toString().trim()); }
        catch (NumberFormatException error) { return fallback; }
    }

    private static int requiredNumber(EditText field, String label) {
        try { return Integer.parseInt(field.getText().toString().trim()); }
        catch (NumberFormatException error) { throw new IllegalArgumentException(label + "必须是整数"); }
    }

    private static List<Integer> parseReminderDays(String value) {
        List<Integer> result = new ArrayList<>();
        for (String part : value.trim().split("[,，\\s]+")) {
            if (part.isBlank()) continue;
            try { result.add(Integer.parseInt(part)); }
            catch (NumberFormatException error) { throw new IllegalArgumentException("提醒天数格式无效，请用逗号分隔"); }
        }
        return Person.normalizeReminderDays(result);
    }

    private static String joinNumbers(List<Integer> values) {
        StringBuilder result = new StringBuilder();
        for (Integer value : values) { if (result.length() > 0) result.append(','); result.append(value); }
        return result.toString();
    }

    private void toast(String value) { Toast.makeText(this, value == null ? "操作失败" : value, Toast.LENGTH_LONG).show(); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); }
    private LinearLayout.LayoutParams margins(LinearLayout.LayoutParams params, int left, int top, int right, int bottom) { params.setMargins(dp(left), dp(top), dp(right), dp(bottom)); return params; }

    private final class PersonAdapter extends ArrayAdapter<Person> {
        PersonAdapter() { super(MainActivity.this, android.R.layout.simple_list_item_2, people); }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row = convertView instanceof LinearLayout ? (LinearLayout) convertView : vertical();
            row.removeAllViews();
            row.setPadding(dp(20), dp(14), dp(20), dp(14));
            Person person = getItem(position);
            TextView name = text(person.name + (person.active ? "" : "（已停用）"), 18, true);
            String nextLabel;
            try {
                BirthdayCalculator.Occurrence next = BirthdayCalculator.nextOccurrence(person, LocalDate.now(CHINA_ZONE));
                nextLabel = person.relationship + " · " + person.birthdayLabel() + " · 下次 " + next.date;
            } catch (RuntimeException error) { nextLabel = person.birthdayLabel() + " · 日期需要检查"; }
            TextView detail = text(nextLabel, 13, false);
            row.addView(name);
            row.addView(detail);
            return row;
        }
    }

    private static final class SimpleSelectedListener implements AdapterView.OnItemSelectedListener {
        private final Runnable action;
        SimpleSelectedListener(Runnable action) { this.action = action; }
        @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { action.run(); }
        @Override public void onNothingSelected(AdapterView<?> parent) { }
    }
}
