package com.manleo.niannian;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.NotificationManager;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.InputFilter;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.SearchView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

public final class MainActivity extends Activity {
    private static final String ACTION_OPEN_PROFILE = "com.manleo.niannian.OPEN_PROFILE";

    static Intent profileIntent(Context context, String personId) {
        return new Intent(context, MainActivity.class).setAction(ACTION_OPEN_PROFILE)
                .putExtra(ReminderScheduler.EXTRA_PERSON_ID, personId);
    }
    private static final int IMPORT_REQUEST = 21;
    private static final int EXPORT_REQUEST = 22;
    private static final int NOTIFICATION_REQUEST = 23;
    private static final int AVATAR_REQUEST = 24;
    private static final ZoneId CHINA_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter REMINDER_TIME = DateTimeFormatter
            .ofPattern("yyyy年M月d日 HH:mm", Locale.CHINA).withZone(CHINA_ZONE);
    private static final String[] LUNAR_MONTHS = {
            "正月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "冬月", "腊月"
    };
    private static final String[] LUNAR_DAYS = {
            "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
            "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
            "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"
    };
    private static final int[] REMINDER_CHOICES = {30, 7, 3, 1, 0};

    private BirthdayDatabase database;
    private ContactProfileStore profiles;
    private final List<Person> people = new ArrayList<>();
    private final List<Person> visiblePeople = new ArrayList<>();
    private final Map<String, BirthdayCalculator.Occurrence> upcomingById = new HashMap<>();
    private String groupFilter;
    private String profilePersonId;
    private String profileOccurrence;
    private boolean profileBirthdayExpanded;
    private String avatarTarget;
    private String searchQuery = "";
    private boolean sortByDate = true;
    private Button relationshipFilterButton;
    private Button sortButton;
    private PersonAdapter adapter;
    private TextView summary;
    private TextView summaryKicker;
    private TextView summaryMeta;
    private TextView summaryDate;
    private TextView peopleCount;
    private TextView emptyState;
    private Button summaryAction;
    private TextView todayLabel;
    private TextView permissionNotice;
    private boolean exactAlarmsAllowed;
    private AlertDialog birthdayDetailsDialog;
    private AlertDialog reminderSettingsDialog;
    private Runnable refreshOpenProfile;
    private Runnable refreshOpenReminderStatus;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            groupFilter = state.getString("groupFilter");
            avatarTarget = state.getString("avatarTarget");
            searchQuery = state.getString("searchQuery", "");
            sortByDate = state.getBoolean("sortByDate", true);
        }
        database = new BirthdayDatabase(this);
        profiles = database.profiles();
        NiannianUi.styleWindow(this);
        View screen = buildScreen();
        screen.setFitsSystemWindows(true);
        setContentView(screen);
        requestNotificationPermission();
        exactAlarmsAllowed = ReminderScheduler.canScheduleExact(this);
        ReminderScheduler.scheduleAll(this);
        openReminderIntent(getIntent());
        if (state != null && birthdayDetailsDialog == null && reminderSettingsDialog == null) {
            String personId = state.getString("profilePersonId");
            Person person = personId == null ? null : database.getPerson(personId);
            if (person != null) {
                String date = state.getString("profileOccurrence");
                BirthdayCalculator.Occurrence occurrence = date == null ? null
                        : ReminderPlan.occurrenceOn(person, LocalDate.parse(date));
                showBirthdayDetails(person, occurrence, state.getBoolean("profileBirthdayExpanded"));
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean canScheduleExact = ReminderScheduler.canScheduleExact(this);
        if (canScheduleExact != exactAlarmsAllowed) {
            exactAlarmsAllowed = canScheduleExact;
            ReminderScheduler.scheduleAll(this);
        }
        refresh();
        if (refreshOpenProfile != null) refreshOpenProfile.run();
        if (refreshOpenReminderStatus != null) refreshOpenReminderStatus.run();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openReminderIntent(intent);
    }

    private void openReminderIntent(Intent intent) {
        if (intent == null) return;
        if (ACTION_OPEN_PROFILE.equals(intent.getAction())) {
            setIntent(new Intent(this, MainActivity.class));
            String id = intent.getStringExtra(ReminderScheduler.EXTRA_PERSON_ID);
            Person person = id == null ? null : database.getPerson(id);
            if (person == null) toast("这条联系人资料已删除");
            else {
                BirthdayCalculator.Occurrence next = null;
                try { next = BirthdayCalculator.nextOccurrence(person, LocalDate.now(CHINA_ZONE)); }
                catch (IllegalArgumentException ignored) { }
                showBirthdayDetails(person, next);
            }
            return;
        }
        if (ReminderReceiver.ACTION_OPEN_REMINDER_SETTINGS.equals(intent.getAction())) {
            setIntent(new Intent(this, MainActivity.class));
            showSettingsDialog();
            return;
        }
        if (!ReminderReceiver.ACTION_OPEN_BIRTHDAY.equals(intent.getAction())) return;
        setIntent(new Intent(this, MainActivity.class));
        String personId = intent.getStringExtra(ReminderScheduler.EXTRA_PERSON_ID);
        String date = intent.getStringExtra(ReminderScheduler.EXTRA_OCCURRENCE_DATE);
        if (personId == null || date == null) return;
        Person person = database.getPerson(personId);
        if (person == null) {
            toast("这条生日资料已删除");
            return;
        }
        try {
            BirthdayCalculator.Occurrence occurrence = ReminderPlan.occurrenceOn(person, LocalDate.parse(date));
            if (occurrence == null) occurrence = BirthdayCalculator.nextOccurrence(person, LocalDate.now(CHINA_ZONE));
            showBirthdayDetails(person, occurrence, true);
        } catch (DateTimeParseException | IllegalArgumentException error) {
            toast("无法打开这次生日");
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putString("groupFilter", groupFilter);
        state.putString("profilePersonId", profilePersonId);
        state.putString("profileOccurrence", profileOccurrence);
        state.putBoolean("profileBirthdayExpanded", profileBirthdayExpanded);
        state.putString("avatarTarget", avatarTarget);
        state.putString("searchQuery", searchQuery);
        state.putBoolean("sortByDate", sortByDate);
        super.onSaveInstanceState(state);
    }

    private View buildScreen() {
        LinearLayout root = vertical();
        root.setBackgroundColor(getColor(R.color.paper));
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        root.addView(buildAppBar(), matchWrap());

        ListView list = new ListView(this);
        list.setBackgroundColor(Color.TRANSPARENT);
        list.setDivider(new ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(0);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, dp(18));
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.setItemsCanFocus(true);
        list.addHeaderView(buildHomeHeader(), null, false);
        adapter = new PersonAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            int itemPosition = position - list.getHeaderViewsCount();
            if (itemPosition >= 0 && itemPosition < visiblePeople.size()) {
                Person person = visiblePeople.get(itemPosition);
                showBirthdayDetails(person, upcomingById.get(person.id));
            }
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            int itemPosition = position - list.getHeaderViewsCount();
            if (itemPosition < 0 || itemPosition >= visiblePeople.size()) return false;
            confirmDelete(visiblePeople.get(itemPosition));
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return root;
    }

    private View buildAppBar() {
        LinearLayout bar = horizontal();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(18), dp(10), dp(18), dp(8));

        ImageButton mark = new ImageButton(this);
        mark.setImageResource(R.drawable.ic_brand_mark);
        mark.setScaleType(ImageView.ScaleType.CENTER);
        mark.setBackground(NiannianUi.pressable(this, getColor(R.color.hero_start), 16, 0, true));
        mark.setPadding(0, 0, 0, 0);
        mark.setContentDescription("念念，打开侧边菜单");
        mark.setOnClickListener(view -> showSideMenu());
        bar.addView(mark, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout brand = vertical();
        TextView title = text("念念", 23, true);
        title.setLetterSpacing(0.03f);
        brand.addView(title);
        bar.addView(brand, margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 11, 0, 8, 0));

        Button add = primaryButton("＋ 记生日");
        add.setContentDescription("添加生日");
        add.setOnClickListener(view -> showPersonDialog(null));
        bar.addView(add, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
        return bar;
    }

    private void showSideMenu() {
        Dialog drawer = new Dialog(this);
        drawer.requestWindowFeature(Window.FEATURE_NO_TITLE);
        drawer.setCanceledOnTouchOutside(true);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        LinearLayout panel = vertical();
        panel.setBackgroundColor(getColor(R.color.paper));
        panel.setPadding(dp(20), dp(24), dp(20), dp(20));
        scroll.addView(panel, matchWrap());
        drawer.setContentView(scroll);

        LinearLayout heading = horizontal();
        heading.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_brand_mark);
        mark.setScaleType(ImageView.ScaleType.CENTER);
        mark.setBackground(roundRect(getColor(R.color.hero_start), 16));
        heading.addView(mark, new LinearLayout.LayoutParams(dp(48), dp(48)));
        heading.addView(text("念念", 25, true),
                margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 12, 0, 0, 0));
        Button close = secondaryButton("×");
        close.setTextSize(20);
        close.setContentDescription("关闭菜单");
        close.setPadding(0, 0, 0, 0);
        close.setOnClickListener(view -> drawer.dismiss());
        heading.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        panel.addView(heading, margins(matchWrap(), 0, 0, 0, 26));

        LinearLayout reminder = drawerGroup(panel, "提醒");
        addMenuItem(reminder, drawer, "提醒设置", this::showSettingsDialog);
        LinearLayout data = drawerGroup(panel, "生日资料");
        addMenuItem(data, drawer, "年度心意", () -> startActivity(new Intent(this, AnnualReviewActivity.class)));
        addMenuItem(data, drawer, "礼物灵感", () -> startActivity(GiftIdeaActivity.intent(this, null, null, false)));
        addMenuItem(data, drawer, "管理关系分组", this::showGroupManager);
        addMenuItem(data, drawer, "导入备份", this::chooseImport);
        addMenuItem(data, drawer, "导出备份", this::chooseExport);
        LinearLayout widget = drawerGroup(panel, "桌面");
        addMenuItem(widget, drawer, "添加桌面小组件", this::pinBirthdayWidget);
        addMenuItem(widget, drawer, "小组件背景", this::chooseWidgetBackground);

        Window window = drawer.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.START | Gravity.TOP);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(0.32f);
        window.setWindowAnimations(R.style.NiannianDrawerAnimation);
        drawer.show();
        int width = Math.min(dp(320), Math.round(getResources().getDisplayMetrics().widthPixels * 0.84f));
        window.setLayout(width, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private LinearLayout drawerGroup(LinearLayout panel, String title) {
        panel.addView(helperText(title), margins(matchWrap(), 4, 0, 0, 7));
        LinearLayout group = vertical();
        group.setPadding(dp(4), dp(3), dp(4), dp(3));
        group.setBackground(roundRectWithStroke(getColor(R.color.card), 18, 1, getColor(R.color.line)));
        panel.addView(group, margins(matchWrap(), 0, 0, 0, 20));
        return group;
    }

    private void addMenuItem(LinearLayout panel, Dialog drawer, String label, Runnable action) {
        Button row = secondaryButton(label);
        row.setTextSize(15);
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setBackground(NiannianUi.pressable(this, getColor(R.color.card), 14, 0, false));
        row.setOnClickListener(view -> {
            drawer.dismiss();
            action.run();
        });
        panel.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
    }

    private void pinBirthdayWidget() {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        ComponentName widget = new ComponentName(this, BirthdayWidget.class);
        if (!manager.isRequestPinAppWidgetSupported() || !manager.requestPinAppWidget(widget, null, null)) {
            toast("长按手机桌面空白处，在“小组件”中选择“念念生日倒计时”。");
        }
    }

    private void chooseWidgetBackground() {
        int[] ids = AppWidgetManager.getInstance(this)
                .getAppWidgetIds(new ComponentName(this, BirthdayWidget.class));
        if (ids.length == 0) {
            toast("请先添加一个念念桌面小组件。");
        } else if (ids.length == 1) {
            startActivity(WidgetAppearanceActivity.intentFor(this, ids[0]));
        } else {
            // Stable order keeps the labels consistent when reopening the chooser.
            Arrays.sort(ids);
            String[] labels = new String[ids.length];
            for (int i = 0; i < ids.length; i++) labels[i] = "小组件 " + (i + 1);
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("选择要更换背景的小组件")
                    .setItems(labels, (ignored, index) -> startActivity(WidgetAppearanceActivity.intentFor(this, ids[index])))
                    .setNegativeButton("取消", null)
                    .create();
            dialog.setOnShowListener(ignored -> styleDialog(dialog));
            dialog.show();
        }
    }

    private View buildHomeHeader() {
        LinearLayout header = vertical();
        header.setPadding(dp(18), dp(8), dp(18), 0);

        todayLabel = text("", 13, false);
        todayLabel.setTextColor(getColor(R.color.muted));
        header.addView(todayLabel, margins(matchWrap(), 2, 0, 0, 12));

        LinearLayout hero = vertical();
        hero.setPadding(dp(20), dp(18), dp(20), dp(19));
        hero.setBackground(heroBackground());
        summaryKicker = text("下次生日", 13, true);
        summaryKicker.setTextColor(getColor(R.color.amber));
        summary = text("", 50, true);
        summary.setTextColor(getColor(R.color.hero_text));
        summary.setLetterSpacing(-0.02f);
        summaryMeta = text("", 17, true);
        summaryMeta.setTextColor(getColor(R.color.hero_text));
        summaryMeta.setMaxLines(2);
        summaryMeta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        summaryDate = text("", 12, false);
        summaryDate.setTextColor(getColor(R.color.hero_subtext));
        summaryAction = secondaryButton("查看生日");
        summaryAction.setBackground(NiannianUi.pressable(this, getColor(R.color.brand_gentle), 23, 0, false));
        LinearLayout footer = horizontal();
        footer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout identity = vertical();
        identity.addView(summaryMeta);
        identity.addView(summaryDate, margins(matchWrap(), 0, 5, 0, 0));
        footer.addView(identity, margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 0, 0, 8, 0));
        footer.addView(summaryAction, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        hero.addView(summaryKicker);
        hero.addView(summary, margins(matchWrap(), 0, 9, 0, 0));
        hero.addView(footer, margins(matchWrap(), 0, 15, 0, 0));
        header.addView(hero, matchWrap());

        permissionNotice = text("", 12, false);
        permissionNotice.setTextColor(getColor(R.color.warning_text));
        permissionNotice.setLineSpacing(0, 1.2f);
        permissionNotice.setPadding(dp(14), dp(12), dp(14), dp(12));
        permissionNotice.setBackground(NiannianUi.pressable(this, getColor(R.color.warning_background), 16, 0, false));
        permissionNotice.setOnClickListener(view -> openExactAlarmSettings());
        header.addView(permissionNotice, margins(matchWrap(), 0, 14, 0, 0));

        LinearLayout sectionHeading = horizontal();
        sectionHeading.setGravity(Gravity.CENTER_VERTICAL);
        sectionHeading.addView(text("生日列表", 21, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        peopleCount = text("", 12, false);
        peopleCount.setTextColor(getColor(R.color.muted));
        sectionHeading.addView(peopleCount);
        Button calendar = secondaryButton("月历");
        calendar.setOnClickListener(view -> showBirthdayCalendar());
        sectionHeading.addView(calendar, margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)), 10, 0, 0, 0));
        header.addView(sectionHeading, margins(matchWrap(), 0, 20, 0, 6));

        SearchView search = new SearchView(this);
        search.setIconifiedByDefault(false);
        search.setQueryHint("搜索姓名、关系或备注");
        search.setQuery(searchQuery, false);
        search.setBackground(roundRectWithStroke(getColor(R.color.card), 18, 1, getColor(R.color.line)));
        search.setMinimumHeight(dp(48));
        int searchPlateId = getResources().getIdentifier("search_plate", "id", "android");
        View searchPlate = search.findViewById(searchPlateId);
        if (searchPlate != null) searchPlate.setBackground(null);
        search.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override public boolean onQueryTextSubmit(String query) {
                search.clearFocus();
                return true;
            }

            @Override public boolean onQueryTextChange(String query) {
                searchQuery = query;
                applyListFilters();
                return true;
            }
        });
        header.addView(search, margins(matchWrap(), 0, 3, 0, 8));

        LinearLayout filters = horizontal();
        relationshipFilterButton = secondaryButton("全部分组  ▾");
        relationshipFilterButton.setSingleLine(true);
        relationshipFilterButton.setEllipsize(android.text.TextUtils.TruncateAt.END);
        relationshipFilterButton.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        relationshipFilterButton.setOnClickListener(view -> showRelationshipFilter());
        filters.addView(relationshipFilterButton, new LinearLayout.LayoutParams(0, dp(44), 1));
        sortButton = secondaryButton("最近生日  ▾");
        sortButton.setOnClickListener(view -> showSortOptions());
        filters.addView(sortButton, margins(new LinearLayout.LayoutParams(dp(108), dp(44)), 8, 0, 0, 0));
        header.addView(filters, margins(matchWrap(), 0, 0, 0, 9));
        emptyState = text("还没有生日记录", 14, false);
        emptyState.setGravity(Gravity.CENTER);
        emptyState.setTextColor(getColor(R.color.muted));
        emptyState.setLineSpacing(dp(4), 1.15f);
        emptyState.setPadding(dp(22), dp(26), dp(22), dp(26));
        emptyState.setBackground(roundRectWithStroke(getColor(R.color.card), 22, 1, getColor(R.color.line)));
        header.addView(emptyState, margins(matchWrap(), 0, 4, 0, 2));
        return header;
    }

    private void refresh() {
        people.clear();
        people.addAll(database.listPeople());
        LocalDate today = LocalDate.now(CHINA_ZONE);
        upcomingById.clear();
        for (Person person : people) {
            try {
                upcomingById.put(person.id, BirthdayCalculator.nextOccurrence(person, today));
            } catch (IllegalArgumentException ignored) { }
        }
        applyListFilters();
        todayLabel.setText(today.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)));
        BirthdayCalculator.Upcoming next = BirthdayCalculator.nextUpcoming(people, today);
        if (next == null) {
            summaryKicker.setText("下次生日");
            summary.setTextSize(27);
            summary.setText(people.isEmpty() ? "添加第一个生日" : "暂无启用的生日");
            summaryMeta.setVisibility(View.GONE);
            summaryDate.setVisibility(View.GONE);
            summaryAction.setText("＋ 添加生日");
            summaryAction.setOnClickListener(view -> showPersonDialog(null));
        } else {
            long days = next.occurrence.daysFrom(today);
            summaryKicker.setText("下次生日");
            summary.setTextSize(days == 0 ? 39 : 52);
            if (days == 0) {
                summary.setText("就是今天");
            } else {
                String number = Long.toString(days);
                SpannableString countdown = new SpannableString(number + " 天后");
                countdown.setSpan(new RelativeSizeSpan(0.39f), number.length(), countdown.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                summary.setText(countdown);
            }
            summaryMeta.setVisibility(View.VISIBLE);
            summaryMeta.setText(next.person.name + "的生日");
            summaryDate.setVisibility(View.VISIBLE);
            summaryDate.setText(next.occurrence.date.format(DateTimeFormatter.ofPattern("M月d日 EEE", Locale.CHINA)));
            summaryAction.setText("查看生日");
            summaryAction.setOnClickListener(view -> showBirthdayDetails(next));
        }
        updatePermissionNotice();
        BirthdayWidget.requestRefresh(this);
    }

    private void showBirthdayDetails(BirthdayCalculator.Upcoming next) {
        showBirthdayDetails(next.person, next.occurrence);
    }

    private void showBirthdayDetails(Person person, BirthdayCalculator.Occurrence occurrence) {
        showBirthdayDetails(person, occurrence, false);
    }

    private void showBirthdayDetails(Person person, BirthdayCalculator.Occurrence occurrence, boolean expandBirthday) {
        if (birthdayDetailsDialog != null) birthdayDetailsDialog.dismiss();
        LocalDate today = LocalDate.now(CHINA_ZONE);
        LocalDate date = occurrence == null ? null : occurrence.date;
        BirthdayCalculator.Upcoming birthday = occurrence == null ? null : new BirthdayCalculator.Upcoming(person, occurrence);
        profilePersonId = person.id;
        profileOccurrence = date == null ? null : date.toString();
        profileBirthdayExpanded = expandBirthday;
        ScrollView scroll = new ScrollView(this);
        LinearLayout details = vertical();
        details.setPadding(dp(20), dp(12), dp(20), dp(12));
        scroll.addView(details);
        Runnable refreshAvatar = addProfileHeader(details, person);
        LinearLayout facts = formGroup(details, "生日");
        long days = birthday == null ? 0 : birthday.occurrence.daysFrom(today);
        if (birthday != null) {
            String status = days == 0 ? "就是今天" : days > 0 ? "还有 " + days + " 天" : "已过 " + -days + " 天";
            facts.addView(text(formatDate(date), 18, true), margins(matchWrap(), 0, 0, 0, 5));
            TextView countdown = text(status, 14, true);
            countdown.setTextColor(getColor(R.color.brand));
            facts.addView(countdown, margins(matchWrap(), 0, 0, 0, 6));
        }
        TextView birthdayLabel = helperText(person.birthdayLabel());
        if (person.birthYear != null) birthdayLabel.append(" · " + person.birthYear + " 年生");
        Integer birthdayAge = birthday == null ? null : birthday.ageAtBirthday();
        if (birthdayAge != null) birthdayLabel.append(" · " + birthdayAge + " 岁");
        facts.addView(birthdayLabel, matchWrap());
        StringJoiner reminders = new StringJoiner("、");
        for (int day : person.reminderDays) reminders.add(day == 0 ? "当天" : "提前 " + day + " 天");
        facts.addView(helperText("提醒 · " + (person.active ? reminders.toString() : "已暂停")),
                margins(matchWrap(), 0, 8, 0, 5));
        if (birthday != null) {
            LinearLayout actions = vertical();
            addBirthdayActions(actions, birthday, days);
            actions.setVisibility(expandBirthday ? View.VISIBLE : View.GONE);
            Button more = secondaryButton(expandBirthday ? "收起生日操作" : "更多生日操作");
            more.setOnClickListener(view -> {
                profileBirthdayExpanded = !profileBirthdayExpanded;
                actions.setVisibility(profileBirthdayExpanded ? View.VISIBLE : View.GONE);
                more.setText(profileBirthdayExpanded ? "收起生日操作" : "更多生日操作");
            });
            facts.addView(more, margins(matchWrap(), 0, 6, 0, 5));
            facts.addView(actions, matchWrap());
        }
        addPreferencesSection(details, person);
        Runnable refreshNotes = addNotesSection(details, person);
        Runnable refreshIdeas = addGiftIdeasSection(details, person);
        Runnable refreshHistory = addGiftSection(details, person, date == null ? today.getYear() : date.getYear());
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("亲友档案")
                .setView(scroll)
                .setNegativeButton("编辑资料", null)
                .setPositiveButton("关闭", null)
                .create();
        dialog.setOnShowListener(ignored -> {
            styleDialog(dialog);
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(view ->
                    showPersonDialog(person, saved -> {
                        BirthdayCalculator.Occurrence sameBirthday =
                                date == null ? null : ReminderPlan.occurrenceOn(saved, date);
                        showBirthdayDetails(saved, sameBirthday == null ? upcomingById.get(saved.id) : sameBirthday,
                                profileBirthdayExpanded);
                    }));
        });
        dialog.setOnDismissListener(ignored -> {
            if (birthdayDetailsDialog == dialog) {
                birthdayDetailsDialog = null;
                refreshOpenProfile = null;
                profilePersonId = null;
                profileOccurrence = null;
            }
        });
        birthdayDetailsDialog = dialog;
        refreshOpenProfile = () -> {
            refreshAvatar.run();
            refreshHistory.run();
            refreshIdeas.run();
            refreshNotes.run();
        };
        dialog.show();
    }

    private Runnable addProfileHeader(LinearLayout details, Person person) {
        LinearLayout header = horizontal();
        header.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout avatarButton = new FrameLayout(this);
        avatarButton.setContentDescription("编辑头像");
        avatarButton.setFocusable(true);
        avatarButton.setOnClickListener(view -> showAvatarOptions(person));
        FrameLayout avatar = new FrameLayout(this);
        avatarButton.addView(avatar, new FrameLayout.LayoutParams(dp(62), dp(62)));
        TextView pencil = text("✎", 13, true);
        pencil.setGravity(Gravity.CENTER);
        pencil.setTextColor(getColor(R.color.on_brand));
        pencil.setBackground(roundRect(getColor(R.color.primary_fill), 10));
        pencil.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        avatarButton.addView(pencil, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.BOTTOM | Gravity.END));
        header.addView(avatarButton, new LinearLayout.LayoutParams(dp(62), dp(62)));
        LinearLayout copy = vertical();
        TextView name = text(person.name, 24, true);
        name.setMaxLines(3);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        copy.addView(name, matchWrap());
        TextView relation = helperText(person.relationship.isBlank() ? "未分组" : person.relationship);
        relation.setMaxLines(2);
        relation.setEllipsize(android.text.TextUtils.TruncateAt.END);
        copy.addView(relation, margins(matchWrap(), 0, 7, 0, 0));
        header.addView(copy, margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 13, 0, 0, 0));
        details.addView(header, margins(matchWrap(), 2, 0, 2, 12));
        if (!person.notes.isBlank()) {
            TextView notes = text(person.notes, 14, false);
            notes.setMaxLines(3);
            notes.setEllipsize(android.text.TextUtils.TruncateAt.END);
            notes.setOnClickListener(view -> notes.setMaxLines(notes.getMaxLines() == 3 ? Integer.MAX_VALUE : 3));
            details.addView(notes, margins(matchWrap(), 2, 0, 2, 15));
        }
        Runnable refresh = () -> NiannianUi.showAvatar(avatar, person.name, profiles.avatar(person.id), 62, false);
        refresh.run();
        return refresh;
    }

    private void showAvatarOptions(Person person) {
        if (profiles.avatar(person.id) == null) {
            chooseAvatar(person.id);
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("联系人头像")
                .setItems(new String[]{"更换头像", "移除头像"}, (shown, index) -> {
                    if (index == 0) chooseAvatar(person.id);
                    else {
                        profiles.saveAvatar(person.id, null);
                        refreshAvatarDisplays();
                    }
                }).setNegativeButton("取消", null).create();
        dialog.setOnShowListener(ignored -> styleDialog(dialog));
        dialog.show();
    }

    private void chooseAvatar(String personId) {
        avatarTarget = personId;
        try { StoredPhoto.openPicker(this, AVATAR_REQUEST); }
        catch (ActivityNotFoundException error) {
            avatarTarget = null;
            toast("没有可用的图片选择器");
        }
    }

    private void refreshAvatarDisplays() {
        adapter.notifyDataSetChanged();
        if (refreshOpenProfile != null) refreshOpenProfile.run();
    }

    private void addPreferencesSection(LinearLayout details, Person person) {
        LinearLayout card = formGroup(details, "喜好档案");
        LinearLayout content = vertical();
        card.addView(content, matchWrap());
        renderPreferences(content, person.id);
    }

    private void renderPreferences(LinearLayout content, String personId) {
        content.removeAllViews();
        List<ContactPreference> preferences = profiles.preferences(personId);
        Runnable refresh = () -> renderPreferences(content, personId);
        for (ContactPreference.Kind kind : ContactPreference.Kind.values()) {
            LinearLayout row = horizontal();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(text(kind.label, 14, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            Button add = secondaryButton("＋ 添加");
            add.setContentDescription("添加" + kind.label + "标签");
            add.setOnClickListener(view -> editPreference(personId, kind, null, refresh));
            row.addView(add);
            content.addView(row, margins(matchWrap(), 0, 0, 0, 5));
            LinearLayout chips = horizontal();
            for (ContactPreference preference : preferences) {
                if (preference.kind() != kind) continue;
                Button label = secondaryButton(preference.label());
                label.setSingleLine(true);
                label.setMaxWidth(dp(220));
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                label.setContentDescription("编辑" + kind.label + "标签 " + preference.label());
                label.setOnClickListener(view -> editPreference(personId, kind, preference, refresh));
                chips.addView(label, margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 5, 0));
            }
            if (chips.getChildCount() > 0) {
                HorizontalScrollView strip = new HorizontalScrollView(this);
                strip.setHorizontalScrollBarEnabled(false);
                strip.addView(chips);
                content.addView(strip, margins(matchWrap(), 0, 0, 0, 8));
            }
        }
    }

    private void editPreference(String personId, ContactPreference.Kind kind, ContactPreference existing, Runnable refresh) {
        EditText input = edit(existing == null ? "" : existing.label(), "例如 茉莉花");
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle((existing == null ? "添加" : "编辑") + kind.label + "标签")
                .setView(shortForm(input)).setNegativeButton("取消", null).setPositiveButton("保存", null);
        if (existing != null) builder.setNeutralButton("删除", (ignored, which) -> {
            profiles.deletePreference(existing);
            refresh.run();
        });
        showInlineEditor(builder, input, () -> {
            String id = existing == null ? UUID.randomUUID().toString() : existing.id();
            profiles.savePreference(new ContactPreference(id, personId, kind, input.getText().toString()));
            refresh.run();
        });
    }

    private Runnable addNotesSection(LinearLayout details, Person person) {
        LinearLayout section = formGroup(details, "随手记");
        LinearLayout previews = vertical();
        section.addView(previews, matchWrap());
        LinearLayout actions = horizontal();
        Button add = primaryButton("写一条");
        add.setOnClickListener(view -> startActivity(ContactNotesActivity.intent(this, person.id, null, true)));
        actions.addView(add, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button all = secondaryButton("查看随手记");
        all.setOnClickListener(view -> startActivity(ContactNotesActivity.intent(this, person.id, null, false)));
        actions.addView(all, margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 8, 0, 0, 0));
        section.addView(actions, margins(matchWrap(), 0, 5, 0, 0));
        Runnable refresh = () -> {
            List<ContactNote> notes = profiles.notes(person.id, 2);
            all.setVisibility(notes.isEmpty() ? View.GONE : View.VISIBLE);
            previews.removeAllViews();
            for (ContactNote note : notes) {
                Button preview = secondaryButton(note.date().toString() + " · " + note.text());
                preview.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                preview.setMaxLines(2);
                preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
                preview.setOnClickListener(view -> startActivity(ContactNotesActivity.intent(this, person.id, note.id(), false)));
                previews.addView(preview, margins(matchWrap(), 0, 0, 0, 5));
            }
        };
        refresh.run();
        return refresh;
    }

    private void addBirthdayActions(LinearLayout details, BirthdayCalculator.Upcoming next, long days) {
        Person person = next.person;
        LocalDate date = next.occurrence.date;
        Button copyWish = secondaryButton("挑选并复制祝福");
        copyWish.setOnClickListener(view -> showBirthdayWishes(next));
        if (!person.active || days < -1) {
            details.addView(copyWish, margins(matchWrap(), 0, 0, 0, 12));
            return;
        }

        LinearLayout actions = details;
        actions.addView(copyWish, matchWrap());
        Button wished = secondaryButton("");
        Button snooze = secondaryButton("晚点提醒");
        Runnable updateActions = () -> {
            boolean done = database.isBirthdayWished(person.id, date);
            wished.setText(done ? "撤销已祝福" : "标记已祝福");
            snooze.setEnabled(!done);
        };
        wished.setOnClickListener(view -> {
            boolean mark = !database.isBirthdayWished(person.id, date);
            database.setBirthdayWished(person.id, date, mark);
            ReminderScheduler.scheduleAll(this);
            if (mark) ReminderReceiver.clearBirthdayNotifications(this, person.id, date);
            updateActions.run();
            toast(mark ? "已标记，这次生日的后续提醒已停止" : "已恢复这次生日的提醒");
        });
        snooze.setOnClickListener(view -> showSnoozeOptions(person, date));
        if (days >= 0) actions.addView(snooze, margins(matchWrap(), 0, 8, 0, 0));
        actions.addView(wished, margins(matchWrap(), 0, 8, 0, 4));
        updateActions.run();
    }

    private void showSnoozeOptions(Person person, LocalDate birthday) {
        if (!database.getSettings().notificationsEnabled) {
            toast("请先在提醒设置里启用本地系统通知");
            return;
        }
        if (!ReminderReceiver.canPostNotifications(this)) {
            openSystemNotificationSettings();
            return;
        }
        int[] minutes = {30, 60, 180};
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("晚点提醒")
                .setItems(new String[]{"30 分钟后", "1 小时后", "3 小时后"}, (ignored, index) -> {
                    Instant target = Instant.now().plus(Duration.ofMinutes(minutes[index]));
                    if (database.snooze(person.id, birthday, target.toEpochMilli())) {
                        ReminderScheduler.scheduleAll(this);
                        ReminderReceiver.clearBirthdayNotifications(this, person.id, birthday);
                        toast("已安排 " + REMINDER_TIME.format(target) + " 提醒");
                    }
                })
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(ignored -> styleDialog(dialog));
        dialog.show();
    }

    private Runnable addGiftSection(LinearLayout details, Person person, int birthdayYear) {
        LinearLayout section = formGroup(details, "礼物历史");
        TextView preview = helperText("");
        preview.setMaxLines(2);
        preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
        section.addView(preview, margins(matchWrap(), 0, 0, 0, 10));
        Runnable refreshPreview = () -> {
            BirthdayGift gift = database.latestGift(person.id);
            if (gift == null) {
                preview.setText("还没有礼物记录");
                return;
            }
            String price = gift.priceFen == null ? "" : " · ¥" + gift.priceYuan();
            preview.setText("最近记录 · " + gift.year + " 年 · " + gift.name + price);
        };
        refreshPreview.run();

        LinearLayout actions = horizontal();
        Button record = primaryButton("记一笔");
        record.setOnClickListener(view -> showGiftEditor(person, birthdayYear, null, refreshPreview));
        actions.addView(record, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button history = secondaryButton("查看记录");
        history.setOnClickListener(view -> showGiftHistory(person, birthdayYear, refreshPreview));
        actions.addView(history, margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 8, 0, 0, 0));
        section.addView(actions, matchWrap());
        return refreshPreview;
    }

    private Runnable addGiftIdeasSection(LinearLayout details, Person person) {
        LinearLayout section = formGroup(details, "礼物灵感");
        LinearLayout previews = vertical();
        section.addView(previews, matchWrap());
        LinearLayout actions = horizontal();
        Button add = primaryButton("新增灵感");
        add.setOnClickListener(view -> startActivity(GiftIdeaActivity.intent(this, person.id, null, true)));
        actions.addView(add, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button manage = secondaryButton("查看全部");
        manage.setOnClickListener(view -> startActivity(GiftIdeaActivity.intent(this, person.id, null, false)));
        actions.addView(manage, margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 8, 0, 0, 0));
        section.addView(actions, margins(matchWrap(), 0, 6, 0, 0));
        Runnable refresh = () -> {
            List<GiftIdea> ideas = database.listIdeas(person.id, true);
            previews.removeAllViews();
            manage.setVisibility(ideas.isEmpty() ? View.GONE : View.VISIBLE);
            for (int index = 0; index < Math.min(ideas.size(), 2); index++) {
                GiftIdea idea = ideas.get(index);
                Button item = secondaryButton(idea.name() + " · " + idea.status().label);
                item.setMaxLines(2);
                item.setEllipsize(android.text.TextUtils.TruncateAt.END);
                item.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                item.setOnClickListener(view -> startActivity(GiftIdeaActivity.intent(this, person.id, idea.id(), false)));
                previews.addView(item, margins(matchWrap(), 0, 0, 0, 5));
            }
        };
        refresh.run();
        return refresh;
    }

    private void showGiftHistory(Person person, int birthdayYear, Runnable refreshPreview) {
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = vertical();
        content.setPadding(dp(20), dp(12), dp(20), dp(8));
        scroll.addView(content);
        Runnable refreshGifts = () -> renderGiftHistory(content, person, birthdayYear, refreshPreview);
        refreshGifts.run();

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(person.name + "的生日礼物")
                .setView(scroll)
                .setNegativeButton("关闭", null)
                .setPositiveButton("记录礼物", null)
                .create();
        dialog.setOnShowListener(ignored -> {
            styleDialog(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view ->
                    showGiftEditor(person, birthdayYear, null, refreshGifts));
        });
        dialog.show();
    }

    private void renderGiftHistory(LinearLayout content, Person person, int birthdayYear, Runnable refreshPreview) {
        refreshPreview.run();
        content.removeAllViews();
        List<BirthdayGift> gifts = database.listGifts(person.id);
        if (gifts.isEmpty()) {
            content.addView(helperText("还没有礼物记录"), margins(matchWrap(), 0, 0, 0, 12));
            return;
        }

        LinearLayout yearGroup = null;
        int displayedYear = 0;
        for (BirthdayGift gift : gifts) {
            if (gift.year != displayedYear) {
                yearGroup = formGroup(content, gift.year + " 年");
                displayedYear = gift.year;
            }
            LinearLayout item = vertical();
            item.setPadding(dp(12), dp(10), dp(12), dp(10));
            item.setBackground(roundRectWithStroke(getColor(R.color.paper), 14, 1, getColor(R.color.line)));
            item.addView(text(gift.name, 16, true), matchWrap());
            if (gift.sentOn != null) item.addView(helperText("送礼 · " + gift.sentOn), margins(matchWrap(), 0, 5, 0, 0));
            if (gift.priceFen != null) {
                TextView price = text("¥" + gift.priceYuan(), 14, true);
                price.setTextColor(getColor(R.color.brand));
                item.addView(price, margins(matchWrap(), 0, 5, 0, 0));
            }
            if (!gift.purchaseSource.isEmpty()) {
                item.addView(helperText("购买渠道  " + gift.purchaseSource), margins(matchWrap(), 0, 5, 0, 0));
            }
            if (!gift.productLink.isEmpty()) {
                TextView link = helperText("");
                link.setAutoLinkMask(Linkify.WEB_URLS);
                link.setText("商品链接  " + gift.productLink);
                item.addView(link, margins(matchWrap(), 0, 5, 0, 0));
            }
            if (!gift.notes.isEmpty()) item.addView(helperText(gift.notes), margins(matchWrap(), 0, 5, 0, 0));
            Button editGift = secondaryButton("编辑");
            editGift.setContentDescription("编辑礼物 " + gift.name);
            editGift.setOnClickListener(view -> showGiftEditor(person, birthdayYear, gift,
                    () -> renderGiftHistory(content, person, birthdayYear, refreshPreview)));
            item.addView(editGift, margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT), 0, 8, 0, 0));
            yearGroup.addView(item, margins(matchWrap(), 0, 0, 0, 8));
        }
    }

    private void showGiftEditor(Person person, int birthdayYear, BirthdayGift existing, Runnable onChange) {
        ScrollView scroll = new ScrollView(this);
        LinearLayout form = vertical();
        form.setPadding(dp(20), dp(12), dp(20), dp(8));
        scroll.addView(form);

        int[] year = {existing == null ? birthdayYear : existing.year};
        Button yearButton = secondaryButton(giftYearLabel(year[0]));
        yearButton.setOnClickListener(view -> showGiftYearPicker(year[0], picked -> {
            year[0] = picked;
            yearButton.setText(giftYearLabel(picked));
        }));
        EditText name = edit(existing == null ? "" : existing.name, "例如 手工相册");
        EditText price = edit(existing == null ? "" : existing.priceYuan(), "例如 129.90");
        price.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText source = edit(existing == null ? "" : existing.purchaseSource, "例如 店铺名或平台");
        EditText link = edit(existing == null ? "" : existing.productLink, "粘贴商品链接");
        link.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText notes = edit(existing == null ? "" : existing.notes, "例如 款式、尺寸或对方的反馈");
        notes.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        notes.setSingleLine(false);
        notes.setMaxLines(4);
        form.addView(yearButton, margins(matchWrap(), 0, 0, 0, 6));
        form.addView(labeled("礼物名称", name));
        form.addView(labeled("实付金额（元，可选）", price));
        GiftDateField sentOn = new GiftDateField(this, existing == null ? null : existing.sentOn);
        form.addView(labeled("实际送礼日期", sentOn.button));
        Button more = secondaryButton("更多");
        LinearLayout extraFields = vertical();
        extraFields.addView(labeled("店铺或平台（可选）", source));
        extraFields.addView(labeled("商品链接（可选）", link));
        extraFields.addView(labeled("备注（可选）", notes));
        boolean showExtraFields = existing != null && (!existing.purchaseSource.isEmpty()
                || !existing.productLink.isEmpty() || !existing.notes.isEmpty());
        extraFields.setVisibility(showExtraFields ? View.VISIBLE : View.GONE);
        more.setText(showExtraFields ? "收起更多" : "更多");
        more.setOnClickListener(view -> {
            boolean expand = extraFields.getVisibility() == View.GONE;
            extraFields.setVisibility(expand ? View.VISIBLE : View.GONE);
            more.setText(expand ? "收起更多" : "更多");
        });
        form.addView(more, margins(matchWrap(), 0, 4, 0, 0));
        form.addView(extraFields, matchWrap());

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(existing == null ? "记录生日礼物" : "编辑生日礼物")
                .setView(scroll)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();
        if (existing != null) {
            Button delete = secondaryButton("删除这件礼物");
            delete.setTextColor(getColor(R.color.danger));
            delete.setOnClickListener(view -> confirmGiftDelete(existing, dialog, onChange));
            form.addView(delete, margins(matchWrap(), 0, 8, 0, 4));
        }
        dialog.setOnShowListener(ignored -> {
            styleDialog(dialog);
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                try {
                    String id = existing == null ? UUID.randomUUID().toString() : existing.id;
                    long recordedAt = existing == null ? System.currentTimeMillis() : existing.recordedAt;
                    BirthdayGift gift = new BirthdayGift(id, person.id, year[0],
                            name.getText().toString(), BirthdayGift.parsePriceFen(price.getText().toString()),
                            source.getText().toString(), link.getText().toString(), notes.getText().toString(), recordedAt, sentOn.date());
                    database.saveGift(gift);
                    dialog.dismiss();
                    onChange.run();
                } catch (RuntimeException error) { toast(error.getMessage()); }
            });
        });
        dialog.show();
    }

    private static String giftYearLabel(int year) {
        return "归属 " + year + " 年生日";
    }

    private void showGiftYearPicker(int selected, IntConsumer onPicked) {
        LinearLayout content = vertical();
        content.setPadding(dp(20), dp(12), dp(20), dp(8));
        EditText input = number(String.valueOf(selected), "");
        input.setSelectAllOnFocus(true);
        content.addView(labeled("生日年份", input));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("选择礼物归属年份")
                .setView(content)
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", null)
                .create();
        dialog.setOnShowListener(ignored -> {
            styleDialog(dialog);
            input.requestFocus();
            input.selectAll();
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                try {
                    int year = requiredNumber(input, "生日年份");
                    BirthdayGift.validateYear(year);
                    onPicked.accept(year);
                    dialog.dismiss();
                } catch (IllegalArgumentException error) { input.setError(error.getMessage()); }
            });
        });
        dialog.show();
    }

    private void confirmGiftDelete(BirthdayGift gift, AlertDialog editor, Runnable onChange) {
        String linked = database.isGiftLinked(gift) ? " 原礼物灵感会保留，可以重新转入。" : "";
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("删除生日礼物")
                .setMessage("确定删除“" + gift.name + "”这条礼物记录吗？" + linked)
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (ignoredDialog, which) -> {
                    database.deleteGift(gift);
                    editor.dismiss();
                    onChange.run();
                }).create();
        dialog.setOnShowListener(ignored -> styleDeleteDialog(dialog));
        dialog.show();
    }

    private void showBirthdayCalendar() {
        ScrollView scroll = new ScrollView(this);
        BirthdayMonthView monthView = new BirthdayMonthView(this, people, LocalDate.now(CHINA_ZONE), this::showBirthdayDetails);
        scroll.addView(monthView);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("生日月历")
                .setView(scroll)
                .setPositiveButton("关闭", null)
                .create();
        dialog.setOnShowListener(ignored -> styleDialog(dialog));
        dialog.show();
    }

    private void showBirthdayWishes(BirthdayCalculator.Upcoming birthday) {
        BirthdayWishes.Relationship[] relationships = BirthdayWishes.Relationship.values();
        BirthdayWishes.Season[] seasons = BirthdayWishes.Season.values();
        BirthdayWishes.Tone[] tones = BirthdayWishes.Tone.values();
        BirthdayWishes.Relationship suggested = BirthdayWishes.Relationship.forContact(birthday.person.relationship);
        BirthdayWishes.Season season = BirthdayWishes.Season.forBirthday(birthday.occurrence.date);
        BirthdayWishes.Tone tone = suggested == BirthdayWishes.Relationship.CLIENT
                ? BirthdayWishes.Tone.SHORT : BirthdayWishes.Tone.WARM;
        Spinner relationshipChoice = spinner(Arrays.stream(relationships).map(item -> item.label).toArray(String[]::new),
                suggested.ordinal());
        Spinner seasonChoice = spinner(Arrays.stream(seasons).map(item -> item.label).toArray(String[]::new),
                season.ordinal());
        Spinner toneChoice = spinner(Arrays.stream(tones).map(item -> item.label).toArray(String[]::new),
                tone.ordinal());

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = vertical();
        body.setPadding(dp(18), dp(12), dp(18), dp(4));
        scroll.addView(body);
        LinearLayout options = formGroup(body, "挑选条件");
        options.addView(labeled("关系", relationshipChoice));
        LinearLayout row = horizontal();
        row.addView(labeled("季节", seasonChoice), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(labeled("语气", toneChoice),
                margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 10, 0, 0, 0));
        options.addView(row, matchWrap());
        LinearLayout previews = vertical();
        body.addView(previews, matchWrap());

        Runnable render = () -> {
            int relationIndex = relationshipChoice.getSelectedItemPosition();
            int seasonIndex = seasonChoice.getSelectedItemPosition();
            int toneIndex = toneChoice.getSelectedItemPosition();
            if (relationIndex < 0 || seasonIndex < 0 || toneIndex < 0) return;
            List<String> wishes = BirthdayWishes.forSelection(relationships[relationIndex], seasons[seasonIndex], tones[toneIndex]);
            previews.removeAllViews();
            for (int i = 0; i < wishes.size(); i++) {
                String wish = wishes.get(i);
                LinearLayout card = vertical();
                card.setPadding(dp(16), dp(15), dp(16), dp(12));
                card.setBackground(roundRectWithStroke(getColor(R.color.card), 20, 1, getColor(R.color.line)));
                TextView message = text(wish, 15, false);
                message.setLineSpacing(dp(4), 1);
                card.addView(message, matchWrap());
                Button copy = secondaryButton("复制");
                copy.setContentDescription("复制第 " + (i + 1) + " 条祝福");
                copy.setOnClickListener(view -> copyBirthdayWish(wish));
                LinearLayout.LayoutParams button = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
                button.gravity = Gravity.END;
                card.addView(copy, margins(button, 0, 11, 0, 0));
                previews.addView(card, margins(matchWrap(), 0, 0, 0, 10));
            }
        };
        relationshipChoice.setOnItemSelectedListener(new SimpleSelectedListener(render));
        seasonChoice.setOnItemSelectedListener(new SimpleSelectedListener(render));
        toneChoice.setOnItemSelectedListener(new SimpleSelectedListener(render));
        render.run();

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("生日祝福")
                .setView(scroll)
                .setPositiveButton("关闭", null)
                .create();
        dialog.setOnShowListener(ignored -> styleDialog(dialog));
        dialog.show();
    }

    private void copyBirthdayWish(String wish) {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText("生日祝福", wish));
        if (Build.VERSION.SDK_INT < 33) toast("祝福已复制");
    }

    private void showRelationshipFilter() {
        chooseGroup(true, groupFilter, chosen -> {
            groupFilter = chosen;
            applyListFilters();
        });
    }

    private String groupLabel(String id) {
        if (id != null) {
            ContactGroup group = profiles.group(id);
            if (group != null) return group.name();
        }
        return "未分组";
    }

    private void chooseGroup(boolean forFilter, String current, Consumer<String> onSelected) {
        List<String> ids = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        if (forFilter) {
            ids.add(null);
            labels.add("全部分组");
        }
        ids.add(forFilter ? "" : null);
        labels.add("未分组");
        for (ContactGroup group : profiles.groups()) {
            ids.add(group.id());
            labels.add(group.name());
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(forFilter ? "按分组筛选" : "选择关系分组")
                .setSingleChoiceItems(labels.toArray(new String[0]), ids.indexOf(current), (shown, index) -> {
                    shown.dismiss();
                    onSelected.accept(ids.get(index));
                })
                .setNegativeButton("取消", null)
                .setNeutralButton(forFilter ? "管理分组" : "新建分组", (shown, which) -> {
                    if (forFilter) showGroupManager();
                    else editGroup(null, group -> onSelected.accept(group.id()), () -> { });
                }).create();
        dialog.setOnShowListener(ignored -> styleDialog(dialog));
        dialog.show();
    }

    private void showGroupManager() {
        LinearLayout list = vertical();
        list.setPadding(dp(20), dp(10), dp(20), dp(10));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("管理关系分组").setView(scroll)
                .setNegativeButton("关闭", null).setPositiveButton("新建分组", null).create();
        Runnable refreshGroups = () -> renderGroups(list);
        refreshGroups.run();
        dialog.setOnShowListener(ignored -> {
            styleDialog(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view ->
                    editGroup(null, group -> refreshGroups.run(), refreshGroups));
        });
        dialog.show();
    }

    private void renderGroups(LinearLayout list) {
        list.removeAllViews();
        list.addView(helperText("自定义分组"), margins(matchWrap(), 0, 0, 0, 5));
        boolean hasCustom = false;
        for (ContactGroup group : profiles.groups()) {
            if (group.builtIn()) continue;
            hasCustom = true;
            Button row = secondaryButton(group.name());
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.setContentDescription("编辑分组 " + group.name());
            row.setOnClickListener(view -> editGroup(group, saved -> renderGroups(list), () -> renderGroups(list)));
            list.addView(row, margins(matchWrap(), 0, 0, 0, 6));
        }
        if (!hasCustom) list.addView(helperText("还没有自定义分组"));
    }

    private void editGroup(ContactGroup existing, Consumer<ContactGroup> onSaved, Runnable onDeleted) {
        EditText input = edit(existing == null ? "" : existing.name(), "例如 邻居");
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(existing == null ? "新建关系分组" : "编辑关系分组")
                .setView(shortForm(input)).setNegativeButton("取消", null).setPositiveButton("保存", null);
        if (existing != null) builder.setNeutralButton("删除分组", (ignored, which) -> {
            AlertDialog dialog = new AlertDialog.Builder(this).setTitle("删除关系分组")
                    .setMessage("删除“" + existing.name() + "”后，组内联系人会移到未分组，档案会保留。")
                    .setNegativeButton("取消", null).setPositiveButton("删除", (shown, answer) -> {
                        profiles.deleteGroup(existing);
                        refresh();
                        onDeleted.run();
                    }).create();
            dialog.setOnShowListener(shown -> styleDeleteDialog(dialog));
            dialog.show();
        });
        showInlineEditor(builder, input, () -> {
            String id = existing == null ? UUID.randomUUID().toString() : existing.id();
            ContactGroup saved = profiles.saveGroup(new ContactGroup(id, input.getText().toString(), false));
            refresh();
            onSaved.accept(saved);
        });
    }

    private LinearLayout shortForm(View field) {
        LinearLayout form = vertical();
        form.setPadding(dp(20), dp(12), dp(20), dp(8));
        form.addView(field, matchWrap());
        return form;
    }

    private void showInlineEditor(AlertDialog.Builder builder, EditText input, Runnable save) {
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> {
            styleDialog(dialog);
            input.requestFocus();
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                try {
                    save.run();
                    dialog.dismiss();
                } catch (IllegalArgumentException error) {
                    input.setError(error.getMessage());
                }
            });
        });
        dialog.show();
    }

    private void showSortOptions() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("生日列表排序")
                .setSingleChoiceItems(new String[]{"最近生日", "按姓名"}, sortByDate ? 0 : 1, (choiceDialog, index) -> {
                    sortByDate = index == 0;
                    applyListFilters();
                    choiceDialog.dismiss();
                })
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(ignored -> styleDialog(dialog));
        dialog.show();
    }

    private void applyListFilters() {
        if (adapter == null) return;
        String filterLabel = "全部分组";
        if ("".equals(groupFilter)) filterLabel = "未分组";
        else if (groupFilter != null) {
            ContactGroup group = profiles.group(groupFilter);
            if (group == null) groupFilter = null;
            else filterLabel = group.name();
        }
        String query = searchQuery.trim().toLowerCase(Locale.ROOT);
        visiblePeople.clear();
        for (Person person : people) {
            if (groupFilter != null && !groupFilter.equals(person.groupId == null ? "" : person.groupId)) continue;
            if (!query.isEmpty() && !person.name.toLowerCase(Locale.ROOT).contains(query)
                    && !person.relationship.toLowerCase(Locale.ROOT).contains(query)
                    && !person.notes.toLowerCase(Locale.ROOT).contains(query)) continue;
            visiblePeople.add(person);
        }
        Comparator<Person> byName = Comparator.comparing(person -> person.name, Collator.getInstance(Locale.CHINA));
        if (sortByDate) {
            visiblePeople.sort(Comparator.comparing((Person person) -> !person.active)
                    .thenComparing(person -> {
                        BirthdayCalculator.Occurrence date = upcomingById.get(person.id);
                        return date == null ? LocalDate.MAX : date.date;
                    }).thenComparing(byName));
        } else {
            visiblePeople.sort(byName);
        }
        adapter.notifyDataSetChanged();
        relationshipFilterButton.setText(getString(R.string.choice_arrow, filterLabel));
        relationshipFilterButton.setContentDescription("按分组筛选，当前为" + filterLabel);
        sortButton.setText(sortByDate ? "最近生日  ▾" : "按姓名  ▾");
        peopleCount.setText(people.isEmpty() ? "" : visiblePeople.size() + " 人");
        emptyState.setText(people.isEmpty() ? "还没有生日记录" : "没有找到符合条件的生日");
        emptyState.setVisibility(visiblePeople.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void updatePermissionNotice() {
        boolean exactMissing = !ReminderScheduler.canScheduleExact(this);
        if (exactMissing) {
            permissionNotice.setVisibility(View.VISIBLE);
            permissionNotice.setText("为保证准时提醒，请点击这里允许“闹钟和提醒”权限。未授权时系统可能延迟提醒。");
        } else permissionNotice.setVisibility(View.GONE);
    }

    private void showPersonDialog(Person existing) {
        showPersonDialog(existing, null);
    }

    private void showPersonDialog(Person existing, Consumer<Person> onSaved) {
        Person draft = existing == null ? new Person() : existing.copy();
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.paper));
        LinearLayout form = vertical();
        form.setPadding(dp(20), dp(16), dp(20), dp(22));
        scroll.addView(form);

        EditText name = edit(draft.name, "例如：林小满");
        if (existing == null) draft.groupId = ContactGroup.FRIENDS_ID;
        Button group = secondaryButton(getString(R.string.choice_arrow, groupLabel(draft.groupId)));
        group.setOnClickListener(view -> chooseGroup(false, draft.groupId, id -> {
            draft.groupId = id;
            group.setText(getString(R.string.choice_arrow, groupLabel(id)));
        }));
        Spinner calendar = spinner(new String[]{"公历", "农历"}, draft.calendarType.equals("lunar") ? 1 : 0);

        int initialSolarYear = draft.birthYear == null ? 0 : draft.birthYear;
        int safeSolarMonth = Math.max(1, Math.min(12, draft.month));
        // The recurring month and day must survive editing even if an old birth year is inconsistent.
        int safeSolarDay = Math.max(1, Math.min(draft.day, YearMonth.of(2000, safeSolarMonth).lengthOfMonth()));
        int[] solarDate = {initialSolarYear, safeSolarMonth, safeSolarDay};
        TextView solarDateSummary = text("", 16, true);
        solarDateSummary.setTextColor(getColor(R.color.brand));
        Button chooseSolarDate = secondaryButton("选择公历生日");
        LinearLayout solarPicker = vertical();
        solarPicker.setPadding(dp(14), dp(13), dp(14), dp(12));
        solarPicker.setBackground(roundRect(getColor(R.color.surface), 16));
        solarPicker.addView(solarDateSummary);
        solarPicker.addView(chooseSolarDate, margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)), 0, 10, 0, 0));

        List<Integer> lunarYears = birthYearChoices(draft.birthYear);
        String[] lunarYearLabels = new String[lunarYears.size()];
        int lunarYearSelection = 0;
        for (int index = 0; index < lunarYears.size(); index++) {
            Integer choice = lunarYears.get(index);
            lunarYearLabels[index] = choice == null ? "不记录出生年份" : choice + " 年";
            if (choice != null && choice.equals(draft.birthYear)) lunarYearSelection = index;
        }
        Spinner lunarYear = spinner(lunarYearLabels, lunarYearSelection);
        Spinner lunarMonth = spinner(LUNAR_MONTHS, Math.max(0, Math.min(11, draft.month - 1)));
        Spinner lunarDay = spinner(LUNAR_DAYS, Math.max(0, Math.min(29, draft.day - 1)));
        LinearLayout lunarPicker = vertical();
        lunarPicker.setPadding(dp(14), dp(12), dp(14), dp(12));
        lunarPicker.setBackground(roundRect(getColor(R.color.surface), 16));
        lunarPicker.addView(helperText("通常只需选择家人告诉你的农历月、日，念念会自动换算每一年的公历日期。出生年份不知道可以不选。"));
        lunarPicker.addView(labeled("出生年份（可不选）", lunarYear));
        LinearLayout lunarDateRow = horizontal();
        lunarDateRow.addView(labeled("农历月份", lunarMonth), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        lunarDateRow.addView(labeled("农历日期", lunarDay), margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 10, 0, 0, 0));
        lunarPicker.addView(lunarDateRow, matchWrap());

        EditText notes = edit(draft.notes, "备注（可不填）");
        notes.setSingleLine(false);
        notes.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        notes.setMaxLines(4);
        notes.setSingleLine(false);
        notes.setMinLines(3);
        notes.setGravity(Gravity.TOP | Gravity.START);
        CheckBox active = check("启用提醒", draft.active);

        LinearLayout lunarOptions = vertical();
        lunarOptions.setPadding(dp(14), dp(10), dp(14), dp(10));
        lunarOptions.setBackground(roundRect(getColor(R.color.surface), 16));
        CheckBox leap = check("家人明确说过这是“闰月生日”", draft.leapMonth);
        Spinner leapPolicy = spinner(new String[]{"没有同名闰月时，按普通同月过（推荐）", "每年都按普通同月过", "只在出现同名闰月时提醒"},
                indexOf(new String[]{"leap_if_exists_else_regular", "regular_every_year", "same_leap_month_only"}, draft.leapMonthPolicy));
        Spinner shortPolicy = spinner(new String[]{"改在本月最后一天（推荐）", "改在下月初一", "当年不提醒"},
                indexOf(new String[]{"last_day", "next_month_first", "skip_year"}, draft.shortMonthPolicy));
        LinearLayout leapPolicyBlock = labeled("没有这个闰月的年份，怎么过", leapPolicy);
        LinearLayout shortPolicyBlock = labeled("当月只有二十九天时，怎么过", shortPolicy);
        lunarOptions.addView(helperText("下面是少数特殊情况。家人没有特别说过“闰几月”，就不要勾选；日期不是三十，也无需设置小月规则。"));
        lunarOptions.addView(leap);
        lunarOptions.addView(leapPolicyBlock);
        lunarOptions.addView(shortPolicyBlock);

        LinearLayout febOptions = vertical();
        febOptions.setPadding(dp(14), dp(8), dp(14), dp(8));
        febOptions.setBackground(roundRect(getColor(R.color.surface), 16));
        Spinner febPolicy = spinner(new String[]{"非闰年按 2 月 28 日", "非闰年按 3 月 1 日", "只在闰年提醒"},
                indexOf(new String[]{"feb_28", "mar_01", "leap_years_only"}, draft.feb29Policy));
        febOptions.addView(labeled("2 月 29 日规则", febPolicy));

        LinearLayout reminderPicker = vertical();
        reminderPicker.setPadding(dp(14), dp(11), dp(14), dp(12));
        reminderPicker.setBackground(roundRect(getColor(R.color.surface), 16));
        reminderPicker.addView(helperText("勾选常用时间，也可以在下方补充其他天数。至少保留一个提醒。"));
        List<CheckBox> reminderChecks = new ArrayList<>();
        LinearLayout firstReminderRow = horizontal();
        LinearLayout secondReminderRow = horizontal();
        for (int index = 0; index < REMINDER_CHOICES.length; index++) {
            int reminderDay = REMINDER_CHOICES[index];
            CheckBox choice = check(reminderDay == 0 ? "当天" : reminderDay + " 天前", draft.reminderDays.contains(reminderDay));
            choice.setTextSize(12);
            reminderChecks.add(choice);
            LinearLayout row = index < 3 ? firstReminderRow : secondReminderRow;
            row.addView(choice, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        reminderPicker.addView(firstReminderRow, matchWrap());
        reminderPicker.addView(secondReminderRow, matchWrap());
        EditText customReminderDays = edit(joinCustomReminderDays(draft.reminderDays), "例如：14,2");
        reminderPicker.addView(labeled("其他提前天数（可不填）", customReminderDays));
        reminderPicker.addView(helperText("格式：填写 0–60 的整数，多个天数用逗号分隔；0 代表生日当天。例如 14,2。"));

        LinearLayout basics = formGroup(form, "联系人");
        basics.addView(labeled("姓名", name));
        basics.addView(labeled("关系分组", group));
        basics.addView(labeled("简介或备注（可选）", notes));
        LinearLayout birthday = formGroup(form, "生日日期");
        birthday.addView(labeled("历法", calendar));
        birthday.addView(solarPicker, margins(matchWrap(), 0, 5, 0, 4));
        birthday.addView(lunarPicker, margins(matchWrap(), 0, 5, 0, 4));
        birthday.addView(lunarOptions, margins(matchWrap(), 0, 5, 0, 4));
        birthday.addView(febOptions, margins(matchWrap(), 0, 5, 0, 4));
        LinearLayout reminders = formGroup(form, "生日提醒");
        reminders.addView(active);
        reminders.addView(labeled("什么时候提醒我", reminderPicker));

        Runnable updateSolarDate = () -> solarDateSummary.setText(solarDate[0] != 0
                ? solarDate[0] + "年" + solarDate[1] + "月" + solarDate[2] + "日"
                : solarDate[1] + "月" + solarDate[2] + "日 · 未记录出生年份");
        leap.setOnCheckedChangeListener((button, checked) -> leapPolicyBlock.setVisibility(checked ? View.VISIBLE : View.GONE));
        Runnable updateOptions = () -> {
            boolean lunar = calendar.getSelectedItemPosition() == 1;
            solarPicker.setVisibility(lunar ? View.GONE : View.VISIBLE);
            lunarPicker.setVisibility(lunar ? View.VISIBLE : View.GONE);
            lunarOptions.setVisibility(lunar ? View.VISIBLE : View.GONE);
            leapPolicyBlock.setVisibility(leap.isChecked() ? View.VISIBLE : View.GONE);
            shortPolicyBlock.setVisibility(lunarDay.getSelectedItemPosition() == 29 ? View.VISIBLE : View.GONE);
            febOptions.setVisibility(!lunar && solarDate[1] == 2 && solarDate[2] == 29 ? View.VISIBLE : View.GONE);
        };
        calendar.setOnItemSelectedListener(new SimpleSelectedListener(updateOptions));
        lunarDay.setOnItemSelectedListener(new SimpleSelectedListener(updateOptions));
        chooseSolarDate.setOnClickListener(view -> showSolarDatePicker(solarDate, () -> {
            updateSolarDate.run();
            updateOptions.run();
        }));
        updateSolarDate.run();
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
                    draft.calendarType = calendar.getSelectedItemPosition() == 1 ? "lunar" : "solar";
                    if (draft.calendarType.equals("solar")) {
                        draft.month = solarDate[1];
                        draft.day = solarDate[2];
                        draft.birthYear = solarDate[0] == 0 ? null : solarDate[0];
                    } else {
                        draft.month = lunarMonth.getSelectedItemPosition() + 1;
                        draft.day = lunarDay.getSelectedItemPosition() + 1;
                        draft.birthYear = lunarYears.get(lunarYear.getSelectedItemPosition());
                    }
                    List<Integer> selectedReminderDays = new ArrayList<>();
                    for (int index = 0; index < REMINDER_CHOICES.length; index++) {
                        if (reminderChecks.get(index).isChecked()) selectedReminderDays.add(REMINDER_CHOICES[index]);
                    }
                    selectedReminderDays.addAll(parseCustomReminderDays(customReminderDays.getText().toString()));
                    if (selectedReminderDays.isEmpty()) throw new IllegalArgumentException("请至少选择或填写一个提醒时间");
                    draft.reminderDays = Person.normalizeReminderDays(selectedReminderDays);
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
                    if (onSaved != null) onSaved.accept(draft);
                } catch (Exception error) { toast(error.getMessage()); }
            });
        });
        dialog.show();
    }

    private void showSolarDatePicker(int[] date, Runnable onConfirmed) {
        int noYear = Math.max(LocalDate.now(CHINA_ZONE).getYear(), date[0]) + 1;
        String[] years = new String[noYear - 1900 + 1];
        for (int year = 1900; year < noYear; year++) years[year - 1900] = String.valueOf(year);
        years[years.length - 1] = "不记录";

        NumberPicker year = dateWheel("年份", 1900, noYear, date[0] == 0 ? noYear : date[0], false);
        year.setDisplayedValues(years);
        NumberPicker month = dateWheel("月份", 1, 12, date[1], true);
        NumberPicker day = dateWheel("日期", 1, 31, date[2], true);

        LinearLayout body = vertical();
        body.setPadding(dp(16), dp(12), dp(16), dp(8));
        TextView hint = helperText("上下滑动任意一列。不知道出生年份时可选“不记录”。");
        hint.setPadding(dp(4), 0, dp(4), dp(12));
        body.addView(hint, matchWrap());
        LinearLayout wheels = horizontal();
        wheels.setBackground(roundRect(getColor(R.color.surface), 20));
        wheels.setPadding(dp(4), dp(11), dp(4), dp(4));
        addDateWheel(wheels, "年", year, 1.35f);
        addDateWheel(wheels, "月", month, 1);
        addDateWheel(wheels, "日", day, 1);
        body.addView(wheels, matchWrap());

        int[] preferredDay = {date[2]};
        Runnable constrainDay = () -> {
            int calendarYear = year.getValue() == noYear ? 2000 : year.getValue();
            int lastDay = YearMonth.of(calendarYear, month.getValue()).lengthOfMonth();
            day.setMaxValue(lastDay);
            day.setValue(Math.min(preferredDay[0], lastDay));
        };
        year.setOnValueChangedListener((picker, previous, current) -> constrainDay.run());
        month.setOnValueChangedListener((picker, previous, current) -> constrainDay.run());
        day.setOnValueChangedListener((picker, previous, current) -> preferredDay[0] = current);
        constrainDay.run();

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("选择公历生日")
                .setView(body)
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", (ignored, action) -> {
                    date[0] = year.getValue() == noYear ? 0 : year.getValue();
                    date[1] = month.getValue();
                    date[2] = day.getValue();
                    onConfirmed.run();
                })
                .create();
        dialog.setOnShowListener(ignored -> styleDialog(dialog));
        dialog.show();
    }

    private NumberPicker dateWheel(String label, int first, int last, int selected, boolean wrap) {
        NumberPicker picker = new NumberPicker(this);
        picker.setMinValue(first);
        picker.setMaxValue(last);
        picker.setValue(selected);
        picker.setWrapSelectorWheel(wrap);
        picker.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        picker.setContentDescription(label);
        return picker;
    }

    private void addDateWheel(LinearLayout row, String label, NumberPicker picker, float weight) {
        LinearLayout column = vertical();
        TextView heading = text(label, 12, true);
        heading.setTextColor(getColor(R.color.brand));
        heading.setGravity(Gravity.CENTER);
        column.addView(heading, matchWrap());
        column.addView(picker, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(136)));
        row.addView(column, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight));
    }

    private void showSettingsDialog() {
        if (reminderSettingsDialog != null && reminderSettingsDialog.isShowing()) {
            refreshOpenReminderStatus.run();
            return;
        }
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

        Runnable refreshStatus = addReminderStatus(form);
        LinearLayout local = formGroup(form, "手机通知");
        local.addView(notifications);
        local.addView(labeled("提醒时间（北京时间）", hour));
        local.addView(helperText("手机通知可离线使用。"));
        LinearLayout mail = formGroup(form, "邮件提醒");
        mail.addView(emailEnabled);
        mail.addView(labeled("邮箱服务商", provider));
        LinearLayout serverRow = horizontal();
        serverRow.addView(labeled("SMTP 服务器", host), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.7f));
        serverRow.addView(labeled("端口", port), margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f), 10, 0, 0, 0));
        mail.addView(serverRow, matchWrap());
        mail.addView(labeled("发件邮箱", username));
        mail.addView(labeled("SMTP 授权码", code));
        TextView codeHint = text("授权码不是邮箱登录密码；QQ 邮箱可在账号与安全设置中生成。", 11, false);
        codeHint.setTextColor(getColor(R.color.muted));
        mail.addView(codeHint, margins(matchWrap(), 2, 0, 0, 6));
        mail.addView(labeled("收件邮箱", recipient));
        mail.addView(labeled("发件人名称", senderName));
        mail.addView(test, margins(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)), 0, 12, 0, 0));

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
        dialog.setOnDismissListener(ignored -> {
            if (reminderSettingsDialog == dialog) {
                reminderSettingsDialog = null;
                refreshOpenReminderStatus = null;
            }
        });
        reminderSettingsDialog = dialog;
        refreshOpenReminderStatus = refreshStatus;
        refreshStatus.run();
        dialog.show();
    }

    private Runnable addReminderStatus(LinearLayout form) {
        LinearLayout status = formGroup(form, "提醒状态");
        TextView next = text("", 16, true);
        TextView phone = helperText("");
        TextView exact = helperText("");
        status.addView(next, margins(matchWrap(), 0, 0, 0, 9));
        status.addView(phone, margins(matchWrap(), 0, 0, 0, 5));
        status.addView(exact, margins(matchWrap(), 0, 0, 0, 9));

        Button notificationSettings = secondaryButton("打开系统通知设置");
        notificationSettings.setOnClickListener(view -> openSystemNotificationSettings());
        status.addView(notificationSettings, margins(matchWrap(), 0, 0, 0, 8));
        Button exactSettings = secondaryButton("开启准时提醒权限");
        exactSettings.setOnClickListener(view -> openExactAlarmSettings());
        status.addView(exactSettings, margins(matchWrap(), 0, 0, 0, 8));
        Button test = secondaryButton("1 分钟后测试通知");
        test.setOnClickListener(view -> {
            if (!ReminderReceiver.canPostNotifications(this)) {
                openSystemNotificationSettings();
                return;
            }
            ReminderScheduler.scheduleTest(this);
            toast("测试已安排，可以锁屏等待");
        });
        status.addView(test, margins(matchWrap(), 0, 0, 0, 5));

        return () -> {
            AppSettings saved = database.getSettings();
            boolean canPost = ReminderReceiver.canPostNotifications(this);
            boolean canSchedule = ReminderScheduler.canScheduleExact(this);
            Instant now = Instant.now();
            ReminderPlan upcoming = ReminderScheduler.nextReminder(database, saved, now);
            if (upcoming == null) {
                next.setText(saved.notificationsEnabled || saved.emailEnabled ? "暂无待办的生日提醒" : "生日提醒已关闭");
            } else {
                String time = upcoming.triggerAt.isAfter(now) ? REMINDER_TIME.format(upcoming.triggerAt) : "即将提醒";
                next.setText("下一次  " + time + "  " + upcoming.person.name);
            }
            phone.setText(canPost ? (saved.notificationsEnabled ? "手机通知已开启" : "念念的手机通知已关闭")
                    : "手机通知受系统设置限制");
            exact.setText(canSchedule ? "准时提醒权限已开启" : "准时提醒权限未开启，通知可能延后");
            notificationSettings.setVisibility(canPost ? View.GONE : View.VISIBLE);
            exactSettings.setVisibility(canSchedule ? View.GONE : View.VISIBLE);
        };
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
        boolean hasGifts = !database.listGifts(person.id).isEmpty();
        boolean hasIdeas = !database.listIdeas(person.id, false).isEmpty();
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("删除联系人")
                .setMessage("确定删除“" + person.name + "”吗？生日、提醒、头像、简介、喜好标签和随手记（含图片）会一并删除。"
                        + (hasGifts ? " 生日礼物记录也会删除。" : "")
                        + (hasIdeas ? " 礼物灵感会保留，联系人将变为暂不指定。" : ""))
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (ignoredDialog, which) -> {
                    database.deletePerson(person.id);
                    ReminderScheduler.scheduleAll(this);
                    refresh();
                }).create();
        dialog.setOnShowListener(ignored -> styleDeleteDialog(dialog));
        dialog.show();
    }

    private void styleDeleteDialog(AlertDialog dialog) {
        styleDialog(dialog);
        Button delete = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        delete.setTextColor(getColor(R.color.danger));
        delete.setBackground(NiannianUi.pressable(this, getColor(R.color.warning_background), 23, 0, false));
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
        if (requestCode == AVATAR_REQUEST) {
            String personId = avatarTarget;
            avatarTarget = null;
            if (personId != null && resultCode == RESULT_OK && data != null && data.getData() != null) {
                savePickedAvatar(personId, data.getData());
            }
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        new Thread(() -> {
            try {
                if (requestCode == IMPORT_REQUEST) {
                    BackupManager.ImportResult result = BackupManager.importFrom(this, uri);
                    runOnUiThread(() -> {
                        refresh();
                        String ideas = result.ideas() == 0 ? "" : "、" + result.ideas() + " 条礼物灵感";
                        toast("已导入 " + result.people() + " 位联系人" + ideas);
                    });
                } else if (requestCode == EXPORT_REQUEST) {
                    BackupManager.exportTo(this, uri);
                    runOnUiThread(() -> toast("备份已导出"));
                }
            } catch (Exception error) { runOnUiThread(() -> toast("操作失败：" + error.getMessage())); }
        }, "backup-io").start();
    }

    private void savePickedAvatar(String personId, Uri uri) {
        new Thread(() -> {
            try (BirthdayDatabase photoDatabase = new BirthdayDatabase(this)) {
                byte[] photo = StoredPhoto.AVATAR.read(getApplicationContext(), uri);
                photoDatabase.profiles().saveAvatar(personId, photo);
                runOnUiThread(() -> {
                    if (!isDestroyed()) {
                        refreshAvatarDisplays();
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (!isDestroyed()) {
                        toast("无法保存头像");
                    }
                });
            }
        }, "contact-avatar").start();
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

    private void openSystemNotificationSettings() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        Intent intent;
        if (manager.areNotificationsEnabled()) {
            intent = new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, ReminderReceiver.CHANNEL_ID);
        } else {
            intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        }
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        try { startActivity(intent); }
        catch (ActivityNotFoundException error) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        }
    }

    private LinearLayout labeled(String label, View input) {
        LinearLayout block = vertical();
        TextView title = text(label, 13, true);
        title.setTextColor(getColor(R.color.muted));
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

    private TextView helperText(String value) {
        TextView view = text(value, 12, false);
        view.setTextColor(getColor(R.color.muted));
        view.setLineSpacing(0, 1.25f);
        return view;
    }

    private Button primaryButton(String label) {
        return NiannianUi.button(this, label, true);
    }

    private Button secondaryButton(String label) {
        return NiannianUi.button(this, label, false);
    }

    private CheckBox check(String label, boolean checked) {
        CheckBox value = new CheckBox(this);
        value.setText(label);
        value.setTextColor(getColor(R.color.ink));
        value.setTextSize(14);
        value.setChecked(checked);
        value.setPadding(0, dp(7), 0, dp(7));
        value.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{getColor(R.color.brand), getColor(R.color.muted)}));
        return value;
    }

    private EditText edit(String value, String hint) {
        EditText field = new EditText(this);
        field.setText(value);
        field.setHint(hint);
        field.setTextSize(15);
        field.setTextColor(getColor(R.color.ink));
        field.setHintTextColor(getColor(R.color.muted));
        field.setSingleLine(true);
        field.setMinHeight(dp(50));
        field.setPadding(dp(14), dp(10), dp(14), dp(10));
        field.setBackground(NiannianUi.field(this));
        return field;
    }
    private EditText number(String value, String hint) { EditText field = edit(value, hint); field.setInputType(InputType.TYPE_CLASS_NUMBER); field.setSingleLine(true); return field; }

    private Spinner spinner(String[] labels, int selected) {
        Spinner value = new Spinner(this);
        ArrayAdapter<String> choices = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        value.setAdapter(choices);
        value.setSelection(Math.max(0, selected));
        value.setMinimumHeight(dp(50));
        value.setPopupBackgroundDrawable(roundRect(getColor(R.color.card), 16));
        LayerDrawable selector = new LayerDrawable(new android.graphics.drawable.Drawable[]{
                NiannianUi.field(this), getDrawable(R.drawable.ic_chevron_down)
        });
        selector.setLayerWidth(1, dp(16));
        selector.setLayerHeight(1, dp(16));
        selector.setLayerGravity(1, Gravity.END | Gravity.CENTER_VERTICAL);
        selector.setLayerInsetEnd(1, dp(12));
        value.setBackground(selector);
        value.setPaddingRelative(dp(10), 0, dp(27), 0);
        return value;
    }

    private LinearLayout formGroup(LinearLayout parent, String label) {
        LinearLayout group = vertical();
        group.setPadding(dp(14), dp(14), dp(14), dp(10));
        group.setBackground(roundRectWithStroke(getColor(R.color.card), 20, 1, getColor(R.color.line)));
        TextView heading = text(label, 16, true);
        heading.setTextColor(getColor(R.color.brand));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) heading.setAccessibilityHeading(true);
        group.addView(heading, margins(matchWrap(), 0, 0, 0, 8));
        parent.addView(group, margins(matchWrap(), 0, 0, 0, 12));
        return group;
    }

    private View dialogIntro(String title, String detail) {
        LinearLayout card = vertical();
        card.setPadding(dp(16), dp(15), dp(16), dp(15));
        card.setBackground(roundRect(getColor(R.color.brand_gentle), 20));
        TextView headline = text(title, 22, true);
        headline.setTextColor(getColor(R.color.brand_deep));
        card.addView(headline, matchWrap());
        TextView description = text(detail, 13, false);
        description.setTextColor(getColor(R.color.brand));
        description.setLineSpacing(0, 1.25f);
        card.addView(description, margins(matchWrap(), 0, 7, 0, 0));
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
                new int[]{getColor(R.color.hero_start), getColor(R.color.hero_end)});
        value.setCornerRadius(dp(28));
        return value;
    }

    private void styleDialog(AlertDialog dialog) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(roundRect(getColor(R.color.paper), 28));
            int width = Math.min(dp(540), getResources().getDisplayMetrics().widthPixels - dp(24));
            dialog.getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        int titleId = getResources().getIdentifier("alertTitle", "id", "android");
        TextView title = dialog.findViewById(titleId);
        if (title != null) {
            title.setTextColor(getColor(R.color.ink));
            title.setTextSize(23);
            title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (positive != null) {
            NiannianUi.styleButton(positive, true);
            if (positive.getParent() instanceof ViewGroup actions) {
                actions.setPaddingRelative(dp(16), dp(6), dp(16), dp(12));
            }
        }
        if (negative != null) {
            NiannianUi.styleButton(negative, false);
            if (positive != null && negative.getLayoutParams() instanceof ViewGroup.MarginLayoutParams layout) {
                layout.setMarginEnd(dp(8));
                negative.setLayoutParams(layout);
            }
        }
    }

    private String formatDate(LocalDate value) {
        return value.format(DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA));
    }

    private static int indexOf(String[] values, String target) {
        for (int index = 0; index < values.length; index++) if (values[index].equals(target)) return index;
        return 0;
    }

    private static int requiredNumber(EditText field, String label) {
        try { return Integer.parseInt(field.getText().toString().trim()); }
        catch (NumberFormatException error) { throw new IllegalArgumentException(label + "必须是整数"); }
    }

    private static List<Integer> parseCustomReminderDays(String value) {
        List<Integer> result = new ArrayList<>();
        for (String part : value.trim().split("[,，\\s]+")) {
            if (part.isBlank()) continue;
            try {
                int day = Integer.parseInt(part);
                if (day < 0 || day > 60) throw new IllegalArgumentException("提醒天数需为 0 到 60 的整数");
                result.add(day);
            } catch (NumberFormatException error) {
                throw new IllegalArgumentException("提醒天数格式无效，请填写整数并用逗号分隔，例如 14,2");
            }
        }
        return result;
    }

    private static String joinCustomReminderDays(List<Integer> values) {
        StringBuilder result = new StringBuilder();
        for (Integer value : values) {
            boolean common = false;
            for (int choice : REMINDER_CHOICES) if (choice == value) common = true;
            if (common) continue;
            if (result.length() > 0) result.append(',');
            result.append(value);
        }
        return result.toString();
    }

    private static List<Integer> birthYearChoices(Integer selectedYear) {
        List<Integer> values = new ArrayList<>();
        values.add(null);
        int currentYear = LocalDate.now(CHINA_ZONE).getYear();
        if (selectedYear != null && (selectedYear > currentYear || selectedYear < 1900)) values.add(selectedYear);
        for (int year = currentYear; year >= 1900; year--) values.add(year);
        return values;
    }

    private void toast(String value) { Toast.makeText(this, value == null ? "操作失败" : value, Toast.LENGTH_LONG).show(); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); }
    private LinearLayout.LayoutParams margins(LinearLayout.LayoutParams params, int left, int top, int right, int bottom) { params.setMargins(dp(left), dp(top), dp(right), dp(bottom)); return params; }

    private final class PersonAdapter extends ArrayAdapter<Person> {
        PersonAdapter() { super(MainActivity.this, android.R.layout.simple_list_item_2, visiblePeople); }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout outer = convertView instanceof LinearLayout ? (LinearLayout) convertView : vertical();
            outer.removeAllViews();
            outer.setPadding(dp(18), dp(4), dp(18), dp(4));
            Person person = getItem(position);

            LinearLayout card = horizontal();
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(12), dp(11), dp(12), dp(11));
            card.setBackground(roundRectWithStroke(getColor(R.color.card), 20, 1, getColor(R.color.line)));

            BirthdayCalculator.Occurrence next = upcomingById.get(person.id);

            LinearLayout dateBadge = vertical();
            dateBadge.setGravity(Gravity.CENTER);
            dateBadge.setBackground(roundRect(getColor(person.active ? R.color.brand_gentle : R.color.surface), 15));
            TextView month = text(next == null ? "—" : next.date.getMonthValue() + "月", 11, true);
            month.setTextColor(getColor(person.active ? R.color.brand : R.color.muted));
            month.setGravity(Gravity.CENTER);
            TextView day = text(next == null ? "?" : String.valueOf(next.date.getDayOfMonth()), 22, true);
            day.setTextColor(getColor(person.active ? R.color.brand_deep : R.color.muted));
            day.setGravity(Gravity.CENTER);
            dateBadge.addView(month);
            dateBadge.addView(day);
            card.addView(dateBadge, new LinearLayout.LayoutParams(dp(51), dp(54)));

            byte[] avatarPhoto = profiles.avatar(person.id);
            if (avatarPhoto != null) {
                FrameLayout avatar = new FrameLayout(MainActivity.this);
                NiannianUi.showAvatar(avatar, person.name, avatarPhoto, 32, true);
                card.addView(avatar, margins(new LinearLayout.LayoutParams(dp(32), dp(32)), 10, 0, 0, 0));
            }
            LinearLayout copy = vertical();
            TextView name = text(person.name, 16, true);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            copy.addView(name);
            String description = person.relationship.isBlank()
                    ? person.birthdayLabel() : person.relationship + " · " + person.birthdayLabel();
            TextView birthday = text(description, 12, false);
            birthday.setTextColor(getColor(R.color.muted));
            birthday.setSingleLine(true);
            birthday.setEllipsize(android.text.TextUtils.TruncateAt.END);
            copy.addView(birthday, margins(matchWrap(), 0, 5, 0, 0));
            card.addView(copy, margins(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 12, 0, 8, 0));

            long days = next == null ? -1 : next.daysFrom(LocalDate.now(CHINA_ZONE));
            String status;
            if (!person.active) status = "已暂停";
            else if (days < 0) status = "待核对";
            else status = days == 0 ? "今天" : days + " 天后";
            boolean soon = person.active && days >= 0 && days <= 7;
            TextView statusView = text(status, 12, true);
            statusView.setTextColor(getColor(soon ? R.color.warning_text : R.color.brand));
            statusView.setPadding(dp(9), dp(7), dp(9), dp(7));
            statusView.setBackground(roundRect(getColor(soon ? R.color.warning_background : R.color.surface), 16));
            card.addView(statusView);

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
