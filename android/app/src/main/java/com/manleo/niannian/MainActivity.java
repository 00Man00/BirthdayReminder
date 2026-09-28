package com.manleo.niannian;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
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
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    private TextView summaryKicker;
    private TextView summaryMeta;
    private TextView peopleCount;
    private TextView emptyState;
    private Button summaryAction;
    private Person nextPersonForHero;
    private TextView permissionNotice;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        database = new BirthdayDatabase(this);
        getWindow().setStatusBarColor(getColor(R.color.plum));
        getWindow().setNavigationBarColor(getColor(R.color.paper));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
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
        root.addView(buildAppBar(), matchWrap());

        ListView list = new ListView(this);
        list.setBackgroundColor(Color.TRANSPARENT);
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(0);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, dp(18));
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.addHeaderView(buildHomeHeader(), null, false);
        TextView footer = text("所有资料仅保存在本机 · 念念会一直记得", 11, false);
        footer.setTextColor(getColor(R.color.muted));
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(dp(20), dp(18), dp(20), dp(24));
        list.addFooterView(footer, null, false);
        adapter = new PersonAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            int itemPosition = position - list.getHeaderViewsCount();
            if (itemPosition >= 0 && itemPosition < people.size()) showPersonDialog(people.get(itemPosition));
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            int itemPosition = position - list.getHeaderViewsCount();
            if (itemPosition < 0 || itemPosition >= people.size()) return false;
            confirmDelete(people.get(itemPosition));
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return root;
    }

    private View buildAppBar() {
        LinearLayout bar = horizontal();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(18), dp(12), dp(14), dp(10));

        TextView mark = text("念", 18, true);
        mark.setTextColor(Color.WHITE);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(roundRect(getColor(R.color.coral), 13));
        if (Build.VERSION.SDK_INT >= 21) mark.setElevation(dp(5));
        bar.addView(mark, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout brand = vertical();
        TextView title = text("念念", 20, true);
        title.setLetterSpacing(0.08f);
        TextView subtitle = text("私人生日提醒", 11, false);
        subtitle.setTextColor(getColor(R.color.muted));
        brand.addView(title);
        brand.addView(subtitle);
        bar.addView(brand, margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 11, 0, 8, 0));

        Button add = primaryButton("＋");
        add.setTextSize(25);
        add.setContentDescription("添加生日");
        add.setPadding(0, 0, 0, dp(2));
        add.setOnClickListener(view -> showPersonDialog(null));
        bar.addView(add, new LinearLayout.LayoutParams(dp(44), dp(44)));
        return bar;
    }

    private View buildHomeHeader() {
        LinearLayout header = vertical();
        header.setPadding(dp(18), dp(12), dp(18), 0);

        TextView eyebrow = text(formatToday(), 11, true);
        eyebrow.setTextColor(getColor(R.color.coral_dark));
        eyebrow.setLetterSpacing(0.12f);
        header.addView(eyebrow);
        TextView greeting = text("把重要的日子，放在心上", 26, true);
        greeting.setLetterSpacing(-0.02f);
        header.addView(greeting, margins(matchWrap(), 0, 5, 0, 18));

        LinearLayout hero = vertical();
        hero.setPadding(dp(24), dp(22), dp(24), dp(22));
        hero.setBackground(heroBackground());
        if (Build.VERSION.SDK_INT >= 21) hero.setElevation(dp(7));
        summaryKicker = text("", 10, true);
        summaryKicker.setTextColor(0xFFEFDDE2);
        summaryKicker.setLetterSpacing(0.14f);
        summary = text("", 31, true);
        summary.setTextColor(Color.WHITE);
        summary.setLetterSpacing(-0.02f);
        summaryMeta = text("", 12, false);
        summaryMeta.setTextColor(0xFFF7EDF0);
        summaryMeta.setLineSpacing(0, 1.25f);
        summaryAction = lightButton("查看详情");
        hero.addView(summaryKicker);
        hero.addView(summary, margins(matchWrap(), 0, 15, 0, 7));
        hero.addView(summaryMeta);
        hero.addView(summaryAction, margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)), 0, 19, 0, 0));
        header.addView(hero, matchWrap());

        permissionNotice = text("", 12, false);
        permissionNotice.setTextColor(getColor(R.color.warning_text));
        permissionNotice.setLineSpacing(0, 1.2f);
        permissionNotice.setPadding(dp(14), dp(12), dp(14), dp(12));
        permissionNotice.setBackground(roundRectWithStroke(getColor(R.color.warning_background), 12, 1, 0xFFEAD8BD));
        permissionNotice.setOnClickListener(view -> openExactAlarmSettings());
        header.addView(permissionNotice, margins(matchWrap(), 0, 14, 0, 0));

        header.addView(sectionKicker("快捷操作"), margins(matchWrap(), 2, 24, 0, 9));
        LinearLayout actions = horizontal();
        actions.setGravity(Gravity.CENTER);
        Button settings = secondaryButton("提醒设置");
        settings.setOnClickListener(view -> showSettingsDialog());
        Button importButton = secondaryButton("导入备份");
        importButton.setOnClickListener(view -> chooseImport());
        Button exportButton = secondaryButton("导出备份");
        exportButton.setOnClickListener(view -> chooseExport());
        Button[] actionButtons = new Button[]{settings, importButton, exportButton};
        for (int index = 0; index < actionButtons.length; index++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(46), 1);
            if (index > 0) params.setMarginStart(dp(8));
            actions.addView(actionButtons[index], params);
        }
        header.addView(actions, matchWrap());

        LinearLayout sectionHeading = horizontal();
        sectionHeading.setGravity(Gravity.BOTTOM);
        LinearLayout sectionCopy = vertical();
        sectionCopy.addView(sectionKicker("UP NEXT"));
        sectionCopy.addView(text("即将到来的生日", 21, true));
        sectionHeading.addView(sectionCopy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        peopleCount = text("", 11, true);
        peopleCount.setTextColor(getColor(R.color.coral_dark));
        sectionHeading.addView(peopleCount);
        header.addView(sectionHeading, margins(matchWrap(), 0, 30, 0, 4));
        TextView listHint = text("轻触卡片编辑 · 长按删除", 11, false);
        listHint.setTextColor(getColor(R.color.muted));
        header.addView(listHint, margins(matchWrap(), 0, 0, 0, 10));

        emptyState = text("✦\n还没有生日计划\n点击右上角的“＋”记下第一个重要的人", 14, false);
        emptyState.setGravity(Gravity.CENTER);
        emptyState.setTextColor(getColor(R.color.muted));
        emptyState.setLineSpacing(dp(4), 1.15f);
        emptyState.setPadding(dp(22), dp(26), dp(22), dp(26));
        emptyState.setBackground(roundRectWithStroke(getColor(R.color.card), 16, 1, getColor(R.color.line)));
        header.addView(emptyState, margins(matchWrap(), 0, 4, 0, 2));
        return header;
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
        nextPersonForHero = nextPerson;
        if (next == null) {
            summaryKicker.setText("PRIVATE & OFFLINE");
            summary.setText("记下第一个\n重要的日子");
            summaryMeta.setText("生日资料只保存在这台手机上，无需网络也能安心使用。");
            summaryAction.setText("＋ 添加生日");
            summaryAction.setOnClickListener(view -> showPersonDialog(null));
        } else {
            long days = next.daysFrom(today);
            summaryKicker.setText("NEXT BIRTHDAY · " + next.date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.CHINA));
            summary.setText(days == 0 ? "就是今天" : "还有 " + days + " 天");
            summaryMeta.setText(nextPerson.name + " · " + formatDate(next.date) + "\n" + nextPerson.birthdayLabel());
            summaryAction.setText("查看 " + nextPerson.name);
            summaryAction.setOnClickListener(view -> showPersonDialog(nextPersonForHero));
        }
        peopleCount.setText(people.isEmpty() ? "" : people.size() + " 位重要的人");
        emptyState.setVisibility(people.isEmpty() ? View.VISIBLE : View.GONE);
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
        scroll.setBackgroundColor(getColor(R.color.paper));
        LinearLayout form = vertical();
        form.setPadding(dp(20), dp(16), dp(20), dp(22));
        scroll.addView(form);

        EditText name = edit(draft.name, "姓名");
        EditText relationship = edit(draft.relationship, "关系，例如朋友、家人");
        Spinner calendar = spinner(new String[]{"公历", "农历"}, draft.calendarType.equals("lunar") ? 1 : 0);
        EditText month = number(String.valueOf(draft.month), "月份 1-12");
        EditText day = number(String.valueOf(draft.day), "日期");
        EditText year = number(draft.birthYear == null ? "" : String.valueOf(draft.birthYear), "出生年份（可不填）");
        EditText reminderDays = edit(joinNumbers(draft.reminderDays), "提前天数，例如 7,0");
        EditText notes = edit(draft.notes, "备注（可不填）");
        notes.setSingleLine(false);
        notes.setMinLines(3);
        notes.setGravity(Gravity.TOP | Gravity.START);
        CheckBox active = check("启用提醒", draft.active);

        LinearLayout lunarOptions = vertical();
        lunarOptions.setPadding(dp(14), dp(10), dp(14), dp(10));
        lunarOptions.setBackground(roundRect(getColor(R.color.cream), 13));
        CheckBox leap = check("这是闰月生日", draft.leapMonth);
        Spinner leapPolicy = spinner(new String[]{"有同一闰月时按闰月，否则按普通月", "每年按普通月份", "只在同一闰月年份提醒"},
                indexOf(new String[]{"leap_if_exists_else_regular", "regular_every_year", "same_leap_month_only"}, draft.leapMonthPolicy));
        Spinner shortPolicy = spinner(new String[]{"小月没有该日时按月末", "顺延到下月初一", "跳过该年"},
                indexOf(new String[]{"last_day", "next_month_first", "skip_year"}, draft.shortMonthPolicy));
        lunarOptions.addView(leap);
        lunarOptions.addView(labeled("闰月规则", leapPolicy));
        lunarOptions.addView(labeled("农历小月规则", shortPolicy));

        LinearLayout febOptions = vertical();
        febOptions.setPadding(dp(14), dp(8), dp(14), dp(8));
        febOptions.setBackground(roundRect(getColor(R.color.cream), 13));
        Spinner febPolicy = spinner(new String[]{"非闰年按 2 月 28 日", "非闰年按 3 月 1 日", "只在闰年提醒"},
                indexOf(new String[]{"feb_28", "mar_01", "leap_years_only"}, draft.feb29Policy));
        febOptions.addView(labeled("2 月 29 日规则", febPolicy));

        form.addView(dialogIntro(existing == null ? "添加一位重要的人" : "更新生日资料", "信息保存在本机，日期规则会自动用于下一次提醒。"));
        form.addView(sectionLabel("基本信息"));
        form.addView(labeled("姓名", name));
        form.addView(labeled("关系", relationship));
        form.addView(sectionLabel("生日信息"));
        form.addView(labeled("生日类型", calendar));
        LinearLayout dateRow = horizontal();
        dateRow.addView(labeled("月份", month), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        dateRow.addView(labeled("日期", day), margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 10, 0, 0, 0));
        form.addView(dateRow, matchWrap());
        form.addView(labeled("出生年份", year));
        form.addView(lunarOptions, margins(matchWrap(), 0, 5, 0, 5));
        form.addView(febOptions, margins(matchWrap(), 0, 5, 0, 5));
        form.addView(sectionLabel("提醒与备注"));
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
        dialog.setOnShowListener(ignored -> {
            styleDialog(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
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
            });
        });
        dialog.show();
    }

    private void showSettingsDialog() {
        AppSettings settings = database.getSettings();
        SecretStore secrets = new SecretStore(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.paper));
        LinearLayout form = vertical();
        form.setPadding(dp(20), dp(16), dp(20), dp(22));
        scroll.addView(form);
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
        Button test = primaryButton("发送测试邮件");

        form.addView(dialogIntro("提醒由手机直接完成", "系统通知不需要网络；邮件通过你自己的 QQ/163 邮箱发送，授权码只在本机加密保存。"));
        form.addView(sectionLabel("本地提醒"));
        form.addView(labeled("每天提醒时间（北京时间）", hour));
        form.addView(notifications);
        form.addView(sectionLabel("邮件提醒"));
        form.addView(emailEnabled);
        form.addView(labeled("邮箱服务商", provider));
        LinearLayout serverRow = horizontal();
        serverRow.addView(labeled("SMTP 服务器", host), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.7f));
        serverRow.addView(labeled("端口", port), margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f), 10, 0, 0, 0));
        form.addView(serverRow, matchWrap());
        form.addView(labeled("发件邮箱", username));
        form.addView(labeled("SMTP 授权码", code));
        TextView codeHint = text("授权码不是邮箱登录密码；QQ 邮箱可在账号与安全设置中生成。", 11, false);
        codeHint.setTextColor(getColor(R.color.muted));
        form.addView(codeHint, margins(matchWrap(), 2, -2, 0, 6));
        form.addView(labeled("收件邮箱", recipient));
        form.addView(labeled("发件人名称", senderName));
        form.addView(test, margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)), 0, 12, 0, 0));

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
        dialog.setOnShowListener(ignored -> {
            styleDialog(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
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
            });
        });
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
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("删除生日资料")
                .setMessage("确定删除“" + person.name + "”吗？")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (ignoredDialog, which) -> {
                    database.deletePerson(person.id);
                    ReminderScheduler.scheduleAll(this);
                    refresh();
                }).create();
        dialog.setOnShowListener(ignored -> {
            styleDialog(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(0xFFB64D43);
        });
        dialog.show();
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
        TextView title = text(label, 12, true);
        title.setTextColor(0xFF675D62);
        block.addView(title);
        block.addView(input, margins(matchWrap(), 0, 7, 0, 0));
        block.setPadding(0, dp(5), 0, dp(7));
        return block;
    }

    private LinearLayout vertical() {
        LinearLayout value = new LinearLayout(this);
        value.setOrientation(LinearLayout.VERTICAL);
        return value;
    }

    private LinearLayout horizontal() {
        LinearLayout value = new LinearLayout(this);
        value.setOrientation(LinearLayout.HORIZONTAL);
        return value;
    }

    private TextView text(String value, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(getColor(R.color.ink));
        view.setIncludeFontPadding(false);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private Button primaryButton(String label) {
        Button value = baseButton(label);
        value.setTextColor(Color.WHITE);
        value.setBackground(roundRect(getColor(R.color.coral), 12));
        if (Build.VERSION.SDK_INT >= 21) value.setElevation(dp(3));
        return value;
    }

    private Button secondaryButton(String label) {
        Button value = baseButton(label);
        value.setTextColor(0xFF61565D);
        value.setBackground(roundRectWithStroke(getColor(R.color.card), 11, 1, getColor(R.color.line)));
        return value;
    }

    private Button lightButton(String label) {
        Button value = baseButton(label);
        value.setTextColor(getColor(R.color.plum));
        value.setBackground(roundRect(Color.WHITE, 10));
        return value;
    }

    private Button baseButton(String label) {
        Button value = new Button(this);
        value.setText(label);
        value.setTextSize(12);
        value.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        value.setAllCaps(false);
        value.setMinHeight(0);
        value.setMinWidth(0);
        value.setPadding(dp(13), 0, dp(13), 0);
        if (Build.VERSION.SDK_INT >= 21) value.setStateListAnimator(null);
        return value;
    }

    private CheckBox check(String label, boolean checked) {
        CheckBox value = new CheckBox(this);
        value.setText(label);
        value.setTextColor(getColor(R.color.ink));
        value.setTextSize(13);
        value.setChecked(checked);
        value.setPadding(0, dp(7), 0, dp(7));
        value.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{getColor(R.color.coral), 0xFFB9B0AB}));
        return value;
    }

    private EditText edit(String value, String hint) {
        EditText field = new EditText(this);
        field.setText(value);
        field.setHint(hint);
        field.setTextSize(14);
        field.setTextColor(getColor(R.color.ink));
        field.setHintTextColor(0xFF9B9196);
        field.setSingleLine(true);
        field.setMinHeight(dp(49));
        field.setPadding(dp(13), dp(10), dp(13), dp(10));
        field.setBackground(roundRectWithStroke(Color.WHITE, 10, 1, 0xFFDED5CE));
        return field;
    }
    private EditText number(String value, String hint) { EditText field = edit(value, hint); field.setInputType(InputType.TYPE_CLASS_NUMBER); field.setSingleLine(true); return field; }

    private Spinner spinner(String[] labels, int selected) {
        Spinner value = new Spinner(this);
        ArrayAdapter<String> choices = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        value.setAdapter(choices);
        value.setSelection(Math.max(0, selected));
        value.setMinimumHeight(dp(49));
        value.setPadding(dp(10), 0, dp(10), 0);
        value.setPopupBackgroundDrawable(roundRect(Color.WHITE, 10));
        value.setBackground(roundRectWithStroke(Color.WHITE, 10, 1, 0xFFDED5CE));
        return value;
    }

    private TextView sectionKicker(String label) {
        TextView value = text(label, 10, true);
        value.setTextColor(getColor(R.color.coral_dark));
        value.setLetterSpacing(0.12f);
        return value;
    }

    private TextView sectionLabel(String label) {
        TextView value = sectionKicker(label);
        value.setPadding(dp(2), dp(20), dp(2), dp(7));
        return value;
    }

    private View dialogIntro(String title, String detail) {
        LinearLayout card = horizontal();
        card.setGravity(Gravity.TOP);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(roundRect(getColor(R.color.cream), 14));

        TextView icon = text("✦", 17, true);
        icon.setTextColor(Color.WHITE);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(roundRect(getColor(R.color.coral), 11));
        card.addView(icon, new LinearLayout.LayoutParams(dp(36), dp(36)));

        LinearLayout copy = vertical();
        copy.addView(text(title, 14, true));
        TextView description = text(detail, 11, false);
        description.setTextColor(getColor(R.color.muted));
        description.setLineSpacing(0, 1.25f);
        copy.addView(description, margins(matchWrap(), 0, 5, 0, 0));
        card.addView(copy, margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 11, 0, 0, 0));
        return card;
    }

    private GradientDrawable roundRect(int color, int radius) {
        GradientDrawable value = new GradientDrawable();
        value.setColor(color);
        value.setCornerRadius(dp(radius));
        return value;
    }

    private GradientDrawable roundRectWithStroke(int color, int radius, int strokeWidth, int strokeColor) {
        GradientDrawable value = roundRect(color, radius);
        value.setStroke(dp(strokeWidth), strokeColor);
        return value;
    }

    private GradientDrawable heroBackground() {
        GradientDrawable value = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF70515E, 0xFF8D6570, 0xFFB37F7E});
        value.setCornerRadius(dp(22));
        return value;
    }

    private void styleDialog(AlertDialog dialog) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(roundRect(getColor(R.color.card), 22));
            int width = getResources().getDisplayMetrics().widthPixels - dp(28);
            dialog.getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        int titleId = getResources().getIdentifier("alertTitle", "id", "android");
        TextView title = dialog.findViewById(titleId);
        if (title != null) {
            title.setTextColor(getColor(R.color.ink));
            title.setTextSize(21);
        }
        Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (positive != null) {
            positive.setAllCaps(false);
            positive.setTextColor(getColor(R.color.coral_dark));
            positive.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        if (negative != null) {
            negative.setAllCaps(false);
            negative.setTextColor(getColor(R.color.muted));
        }
    }

    private String formatToday() {
        return "TODAY · " + LocalDate.now(CHINA_ZONE).format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA));
    }

    private String formatDate(LocalDate value) {
        return value.format(DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA));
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
            LinearLayout outer = convertView instanceof LinearLayout ? (LinearLayout) convertView : vertical();
            outer.removeAllViews();
            outer.setPadding(dp(18), dp(5), dp(18), dp(5));
            Person person = getItem(position);

            LinearLayout card = horizontal();
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(13), dp(13), dp(12), dp(13));
            card.setBackground(roundRectWithStroke(getColor(R.color.card), 16, 1, getColor(R.color.line)));
            if (Build.VERSION.SDK_INT >= 21) card.setElevation(dp(1));
            card.setAlpha(person.active ? 1f : 0.56f);

            BirthdayCalculator.Occurrence next = null;
            try {
                next = BirthdayCalculator.nextOccurrence(person, LocalDate.now(CHINA_ZONE));
            } catch (RuntimeException ignored) { }

            LinearLayout dateBadge = vertical();
            dateBadge.setGravity(Gravity.CENTER);
            int[] badgeColors = new int[]{getColor(R.color.coral), getColor(R.color.plum), getColor(R.color.sage), getColor(R.color.gold)};
            dateBadge.setBackground(roundRect(person.active ? badgeColors[position % badgeColors.length] : 0xFFAAA2A4, 12));
            TextView month = text(next == null ? "--" : next.date.getMonthValue() + "月", 10, true);
            month.setTextColor(Color.WHITE);
            month.setGravity(Gravity.CENTER);
            TextView day = text(next == null ? "?" : String.valueOf(next.date.getDayOfMonth()), 21, true);
            day.setTextColor(Color.WHITE);
            day.setGravity(Gravity.CENTER);
            dateBadge.addView(month);
            dateBadge.addView(day);
            card.addView(dateBadge, new LinearLayout.LayoutParams(dp(52), dp(62)));

            TextView avatar = text(person.name == null || person.name.isBlank() ? "?" : person.name.substring(0, 1), 15, true);
            avatar.setTextColor(Color.WHITE);
            avatar.setGravity(Gravity.CENTER);
            avatar.setBackground(roundRect(0xFF9A7883, 99));
            card.addView(avatar, margins(new LinearLayout.LayoutParams(dp(40), dp(40)), 10, 0, 10, 0));

            LinearLayout copy = vertical();
            TextView name = text(person.name + (person.active ? "" : " · 已停用"), 15, true);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            copy.addView(name);
            String relationship = person.relationship == null || person.relationship.isBlank() ? "重要的人" : person.relationship;
            TextView birthday = text(relationship + " · " + person.birthdayLabel(), 11, false);
            birthday.setTextColor(getColor(R.color.muted));
            birthday.setSingleLine(true);
            birthday.setEllipsize(android.text.TextUtils.TruncateAt.END);
            copy.addView(birthday, margins(matchWrap(), 0, 5, 0, 0));
            TextView nextLabel = text(next == null ? "日期需要检查" : "下次 · " + formatDate(next.date), 10, false);
            nextLabel.setTextColor(getColor(R.color.coral_dark));
            copy.addView(nextLabel, margins(matchWrap(), 0, 6, 0, 0));
            card.addView(copy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            TextView chevron = text("›", 27, false);
            chevron.setTextColor(0xFFB3A8AD);
            chevron.setGravity(Gravity.CENTER);
            card.addView(chevron, new LinearLayout.LayoutParams(dp(25), dp(48)));

            outer.addView(card, matchWrap());
            return outer;
        }
    }

    private static final class SimpleSelectedListener implements AdapterView.OnItemSelectedListener {
        private final Runnable action;
        SimpleSelectedListener(Runnable action) { this.action = action; }
        @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { action.run(); }
        @Override public void onNothingSelected(AdapterView<?> parent) { }
    }
}

