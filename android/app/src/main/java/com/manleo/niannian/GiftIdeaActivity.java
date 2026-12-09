package com.manleo.niannian;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.window.OnBackInvokedDispatcher;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

public final class GiftIdeaActivity extends Activity {
    private static final int PICK_PHOTO = 31;
    private enum Page { LIBRARY, DETAIL, EDITOR }

    private BirthdayDatabase database;
    private List<Person> people;
    private final Map<String, Person> peopleById = new HashMap<>();
    private String personContext;
    private boolean directEntry;
    private Page page;
    private String ideaId;

    private String search = "";
    // null selects everyone; an empty ID selects ideas with no recipient.
    private String personFilter;
    private GiftIdea.Status statusFilter;
    private boolean newestFirst = true;
    private int listPosition;
    private int listOffset;
    private ListView list;
    private TextView empty;
    private Button filterButton;
    private ArrayAdapter<GiftIdea> adapter;
    private List<GiftIdea> libraryIdeas;

    private EditText name;
    private EditText price;
    private EditText link;
    private EditText source;
    private EditText notes;
    private LinearLayout extraFields;
    private String editorPerson;
    private GiftIdea.Status editorStatus;
    private ImageView photoPreview;
    private Button choosePhoto;
    private Button removePhoto;
    private Button saveButton;
    private byte[] draftPhoto;
    private boolean photoChanged;
    private Uri pendingPhoto;

    static Intent intent(Context context, String personId, String ideaId, boolean create) {
        return new Intent(context, GiftIdeaActivity.class).putExtra("personId", personId)
                .putExtra("ideaId", ideaId).putExtra("create", create);
    }

    static Intent intentForNote(Context context, ContactNote note) {
        return intent(context, note.personId(), null, true).putExtra("noteDraft", note.text());
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        database = new BirthdayDatabase(this);
        NiannianUi.styleWindow(this);
        people = database.listPeople();
        for (Person person : people) peopleById.put(person.id, person);
        personContext = getIntent().getStringExtra("personId");
        if (!peopleById.containsKey(personContext)) personContext = null;
        String initialIdea = getIntent().getStringExtra("ideaId");
        boolean create = getIntent().getBooleanExtra("create", false);
        directEntry = create || initialIdea != null;
        if (state == null) {
            ideaId = initialIdea;
            page = create ? Page.EDITOR : ideaId == null ? Page.LIBRARY : Page.DETAIL;
        } else {
            ideaId = state.getString("ideaId");
            page = Page.valueOf(state.getString("page"));
            search = state.getString("search", "");
            personFilter = state.getString("personFilter");
            if (personFilter != null && !personFilter.isEmpty() && !peopleById.containsKey(personFilter)) personFilter = null;
            String status = state.getString("statusFilter");
            statusFilter = status == null ? null : GiftIdea.Status.valueOf(status);
            newestFirst = state.getBoolean("newestFirst", true);
            listPosition = state.getInt("listPosition");
            listOffset = state.getInt("listOffset");
        }
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
        switch (page) {
            case LIBRARY -> showLibrary();
            case DETAIL -> showDetail();
            case EDITOR -> showEditor(state == null ? null : state.getBundle("draft"));
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (page == Page.LIBRARY) rememberScroll();
        out.putString("page", page.name());
        out.putString("ideaId", ideaId);
        out.putString("search", search);
        out.putString("personFilter", personFilter);
        if (statusFilter != null) out.putString("statusFilter", statusFilter.name());
        out.putBoolean("newestFirst", newestFirst);
        out.putInt("listPosition", listPosition);
        out.putInt("listOffset", listOffset);
        if (page == Page.EDITOR) {
            Bundle draft = new Bundle();
            draft.putString("name", value(name));
            draft.putString("price", value(price));
            draft.putString("link", value(link));
            draft.putString("source", value(source));
            draft.putString("notes", value(notes));
            draft.putString("person", editorPerson);
            draft.putString("status", editorStatus.name());
            draft.putBoolean("more", extraFields.getVisibility() == View.VISIBLE);
            draft.putBoolean("photoChanged", photoChanged);
            draft.putByteArray("photo", draftPhoto);
            if (pendingPhoto != null) draft.putString("pendingPhoto", pendingPhoto.toString());
            out.putBundle("draft", draft);
        }
    }

    @Override
    protected void onDestroy() {
        database.close();
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() { goBack(); }

    private void goBack() {
        hideKeyboard();
        pendingPhoto = null;
        draftPhoto = null;
        if (page == Page.EDITOR && ideaId != null) {
            showDetail();
        } else if (page == Page.LIBRARY || directEntry) {
            finish();
        } else {
            ideaId = null;
            showLibrary();
        }
    }

    private void showLibrary() {
        page = Page.LIBRARY;
        libraryIdeas = database.listIdeas(personContext, personContext != null);
        Person selectedPerson = peopleById.get(personContext);
        String title = selectedPerson == null ? "礼物灵感" : selectedPerson.name + "的礼物灵感";
        LinearLayout screen = screen(title, "＋ 新增", () -> {
            rememberScroll();
            hideKeyboard();
            ideaId = null;
            showEditor(null);
        });
        EditText query = field(search, "搜索礼物名称", InputType.TYPE_CLASS_TEXT);
        screen.addView(query, margins(matchWrap(), 16, 4, 16, 8));
        LinearLayout controls = horizontal();
        filterButton = button(filterLabel(), false, this::showFilters);
        controls.addView(filterButton, weighted());
        Button sort = button(sortLabel(), false, null);
        sort.setOnClickListener(ignored -> {
            newestFirst = !newestFirst;
            sort.setText(sortLabel());
            refreshLibrary();
        });
        controls.addView(sort, margins(weighted(), 8, 0, 0, 0));
        screen.addView(controls, margins(matchWrap(), 16, 0, 16, 6));

        FrameLayout results = new FrameLayout(this);
        screen.addView(results, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        list = new ListView(this);
        list.setDivider(null);
        list.setPadding(dp(16), dp(4), dp(16), dp(12));
        list.setClipToPadding(false);
        results.addView(list, new FrameLayout.LayoutParams(-1, -1));
        empty = text("", 15, false, R.color.muted);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(28), dp(16), dp(28), dp(16));
        results.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        list.setEmptyView(empty);
        adapter = new ArrayAdapter<>(this, 0, new ArrayList<>()) {
            @Override
            public View getView(int position, View recycled, ViewGroup parent) {
                IdeaRow row = recycled instanceof IdeaRow oldRow ? oldRow : new IdeaRow();
                row.bind(Objects.requireNonNull(getItem(position)));
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            rememberScroll();
            hideKeyboard();
            ideaId = Objects.requireNonNull(adapter.getItem(position)).id();
            showDetail();
        });
        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                search = s.toString();
                refreshLibrary();
            }
            @Override public void afterTextChanged(Editable value) { }
        });
        refreshLibrary();
        list.setSelectionFromTop(listPosition, listOffset);
        mount(screen);
    }

    private void rememberScroll() {
        listPosition = list.getFirstVisiblePosition();
        View first = list.getChildAt(0);
        listOffset = first == null ? 0 : first.getTop() - list.getPaddingTop();
    }

    private void refreshLibrary() {
        List<GiftIdea> results = new ArrayList<>();
        String needle = search.trim().toLowerCase(Locale.ROOT);
        for (GiftIdea idea : libraryIdeas) {
            if (statusFilter != null && idea.status() != statusFilter) continue;
            if (personFilter != null && !personFilter.equals(idea.personId() == null ? "" : idea.personId())) continue;
            if (idea.name().toLowerCase(Locale.ROOT).contains(needle)) results.add(idea);
        }
        if (!newestFirst) Collections.reverse(results);
        boolean filtered = !needle.isEmpty() || personFilter != null || statusFilter != null;
        if (filtered) empty.setText("没有符合条件的礼物灵感");
        else if (personContext != null) empty.setText("还没有待送出的礼物灵感");
        else empty.setText("看到适合重要之人的礼物，就先记在这里吧。");
        adapter.setNotifyOnChange(false);
        adapter.clear();
        adapter.addAll(results);
        adapter.notifyDataSetChanged();
        list.setSelection(0);
        filterButton.setText(filterLabel());
    }

    private String sortLabel() { return newestFirst ? "最新优先" : "最早优先"; }

    private String filterLabel() {
        int count = (personFilter == null ? 0 : 1) + (statusFilter == null ? 0 : 1);
        return count == 0 ? "筛选" : "筛选 · " + count;
    }

    private void showFilters() {
        hideKeyboard();
        LinearLayout form = dialogContent();
        String[] pickedPerson = {personFilter};
        GiftIdea.Status[] pickedStatus = {statusFilter};
        if (personContext == null) {
            Button recipients = button(filterPersonLabel(pickedPerson[0]), false, null);
            recipients.setOnClickListener(ignored -> pickPerson(true, true, pickedPerson[0], selected -> {
                pickedPerson[0] = selected;
                recipients.setText(filterPersonLabel(selected));
            }));
            form.addView(labeled("联系人", recipients));
        }
        Button status = button(statusLabel(pickedStatus[0]), false, null);
        status.setOnClickListener(ignored -> pickStatus(pickedStatus[0], true, selected -> {
            pickedStatus[0] = selected;
            status.setText(statusLabel(selected));
        }));
        form.addView(labeled("状态", status));
        showDialog(new AlertDialog.Builder(this).setTitle("筛选灵感").setView(scroll(form))
                .setNegativeButton("取消", null).setNeutralButton("清除筛选", (ignored, which) -> {
                    personFilter = null;
                    statusFilter = null;
                    refreshLibrary();
                }).setPositiveButton("应用", (ignored, which) -> {
                    personFilter = pickedPerson[0];
                    statusFilter = pickedStatus[0];
                    refreshLibrary();
                }).create());
    }

    private String filterPersonLabel(String id) {
        if (id == null) return "全部联系人";
        return id.isEmpty() ? "未指定联系人" : personName(id);
    }

    private static String statusLabel(GiftIdea.Status status) {
        return status == null ? "全部状态" : status.label;
    }

    private void showDetail() {
        GiftIdea idea = database.getIdea(ideaId);
        if (idea == null) {
            toast("这条礼物灵感已删除");
            if (directEntry) finish();
            else showLibrary();
            return;
        }
        page = Page.DETAIL;
        LinearLayout screen = screen("礼物灵感", "编辑", () -> showEditor(null));
        LinearLayout content = vertical();
        content.setPadding(dp(16), dp(8), dp(16), dp(16));
        LinearLayout card = panel();
        content.addView(card, matchWrap());
        if (idea.hasPhoto()) {
            Bitmap image = StoredPhoto.preview(database.getIdeaPhoto(idea.id()), false);
            if (image != null) card.addView(detailPhoto(image), margins(matchWrap(), 0, 0, 0, 16));
        }
        card.addView(text(idea.name(), 25, true, R.color.ink), matchWrap());
        String date = Instant.ofEpochMilli(idea.createdAt()).atZone(ReminderPlan.CHINA_ZONE).toLocalDate().toString();
        card.addView(text("收藏于 " + date, 13, false, R.color.muted), margins(matchWrap(), 0, 6, 0, 14));
        Button status = button(choiceLabel(idea.status().label), false, () -> pickStatus(idea.status(), false, selected -> {
            database.setIdeaStatus(idea.id(), selected);
            showDetail();
        }));
        card.addView(labeled("当前状态", status));
        if (idea.history() == null && idea.status() == GiftIdea.Status.GIVEN) {
            card.addView(button("转入生日礼物", true, () -> showTransfer(idea)),
                    margins(matchWrap(), 0, 2, 0, 8));
        }
        addFact(card, "联系人", personName(idea.personId()));
        if (idea.priceFen() != null) addFact(card, "预计价格", "¥" + idea.priceYuan());
        if (!idea.purchaseSource().isEmpty()) addFact(card, "店铺或平台", idea.purchaseSource());
        if (!idea.productLink().isEmpty()) {
            addFact(card, "商品链接", idea.productLink());
            Uri uri = Uri.parse(idea.productLink());
            if (("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && !TextUtils.isEmpty(uri.getHost())) {
                card.addView(button("打开商品链接", false, () -> openProductLink(uri)), margins(matchWrap(), 0, 4, 0, 4));
            }
        }
        if (!idea.notes().isEmpty()) addFact(card, "灵感备注", idea.notes());

        if (idea.history() != null) {
            BirthdayGift gift = database.getGift(idea.history());
            if (gift != null) {
                LinearLayout history = panel();
                addFact(history, "已转入生日礼物", personName(gift.personId) + " · " + gift.year + " 年 · " + gift.name);
                history.addView(button("查看礼物记录", false, () -> showHistory(gift)), matchWrap());
                content.addView(history, margins(matchWrap(), 0, 12, 0, 0));
            }
        }
        screen.addView(scroll(content), new LinearLayout.LayoutParams(-1, 0, 1));
        mount(screen);
    }

    private void showHistory(BirthdayGift gift) {
        LinearLayout form = dialogContent();
        addFact(form, "礼物名称", gift.name);
        addFact(form, "生日归属", personName(gift.personId) + " · " + gift.year + " 年");
        if (gift.sentOn != null) addFact(form, "实际送礼日期", gift.sentOn.toString());
        if (gift.priceFen != null) addFact(form, "实付金额", "¥" + gift.priceYuan());
        if (!gift.purchaseSource.isEmpty()) addFact(form, "店铺或平台", gift.purchaseSource);
        if (!gift.productLink.isEmpty()) addFact(form, "商品链接", gift.productLink);
        if (!gift.notes.isEmpty()) addFact(form, "备注", gift.notes);
        showDialog(new AlertDialog.Builder(this).setTitle("生日礼物记录").setView(scroll(form))
                .setPositiveButton("关闭", null).create());
    }

    private void showTransfer(GiftIdea idea) {
        if (people.isEmpty()) {
            showDialog(new AlertDialog.Builder(this).setTitle("需要收礼人")
                    .setMessage("请先在首页记下对方的生日，再将灵感转入生日礼物。")
                    .setPositiveButton("知道了", null).create());
            return;
        }
        LinearLayout form = dialogContent();
        addFact(form, "礼物名称", idea.name());
        String[] recipient = {idea.personId()};
        Button recipientButton = button(transferRecipientLabel(recipient[0]), false, null);
        recipientButton.setOnClickListener(ignored -> pickPerson(false, false, recipient[0], selected -> {
            recipient[0] = selected;
            recipientButton.setText(transferRecipientLabel(selected));
        }));
        EditText year = field(String.valueOf(LocalDate.now(ReminderPlan.CHINA_ZONE).getYear()), "例如 2026",
                InputType.TYPE_CLASS_NUMBER);
        EditText amount = field(idea.priceYuan(), "可留空", decimalInput());
        form.addView(labeled("收礼人", recipientButton));
        form.addView(labeled("所属生日年份", year));
        form.addView(labeled("实付金额（元，可选）", amount));
        GiftDateField sentOn = new GiftDateField(this, null);
        form.addView(labeled("实际送礼日期", sentOn.button));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("转入生日礼物").setView(scroll(form))
                .setNegativeButton("取消", null).setPositiveButton("确认转入", null).create();
        showDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(ignored -> {
            try {
                if (recipient[0] == null) throw new IllegalArgumentException("请选择收礼人");
                int birthdayYear;
                try { birthdayYear = Integer.parseInt(value(year).trim()); }
                catch (NumberFormatException error) { throw new IllegalArgumentException("请填写有效的生日年份"); }
                database.convertIdea(idea.id(), recipient[0], birthdayYear, BirthdayGift.parsePriceFen(value(amount)), sentOn.date());
                dialog.dismiss();
                showDetail();
                toast("已转入生日礼物");
            } catch (RuntimeException error) { toast(error.getMessage()); }
        });
    }

    private String transferRecipientLabel(String id) {
        return id == null ? "选择联系人" : personName(id);
    }

    private void showEditor(Bundle draft) {
        GiftIdea existing = ideaId == null ? null : database.getIdea(ideaId);
        if (ideaId != null && existing == null) {
            showDetail();
            return;
        }
        page = Page.EDITOR;
        LinearLayout screen = screen(existing == null ? "新增灵感" : "编辑灵感", null, null);
        LinearLayout form = vertical();
        form.setPadding(dp(16), dp(8), dp(16), dp(12));
        String noteDraft = getIntent().getStringExtra("noteDraft");
        String initialNotes = existing == null ? (noteDraft == null ? "" : noteDraft) : existing.notes();
        boolean moreOpen = !initialNotes.isEmpty() || existing != null && (!existing.productLink().isEmpty()
                || !existing.purchaseSource().isEmpty() || existing.priceFen() != null);
        name = field(draftValue(draft, "name", existing == null ? "" : existing.name()),
                "例如 手工相册", InputType.TYPE_CLASS_TEXT);
        price = field(draftValue(draft, "price", existing == null ? "" : existing.priceYuan()),
                "例如 129.90", decimalInput());
        link = field(draftValue(draft, "link", existing == null ? "" : existing.productLink()),
                "粘贴商品链接", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        source = field(draftValue(draft, "source", existing == null ? "" : existing.purchaseSource()),
                "例如 店铺名或购物平台", InputType.TYPE_CLASS_TEXT);
        notes = field(draftValue(draft, "notes", initialNotes),
                "例如 对方喜欢的颜色", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        notes.setGravity(Gravity.TOP | Gravity.START);
        notes.setMinLines(2);
        notes.setMaxLines(5);
        editorPerson = draft == null ? (existing == null ? personContext : existing.personId()) : draft.getString("person");
        editorStatus = draft == null ? (existing == null ? GiftIdea.Status.CONSIDERING : existing.status())
                : GiftIdea.Status.valueOf(draft.getString("status"));
        form.addView(labeled("礼物名称", name));
        Button recipient = button(choiceLabel(personName(editorPerson)), false, null);
        recipient.setOnClickListener(ignored -> pickPerson(false, true, editorPerson, selected -> {
            editorPerson = selected;
            recipient.setText(choiceLabel(personName(selected)));
        }));
        form.addView(labeled("关联联系人（可选）", recipient));

        photoChanged = draft != null && draft.getBoolean("photoChanged");
        draftPhoto = draft == null ? null : draft.getByteArray("photo");
        String pending = draft == null ? null : draft.getString("pendingPhoto");
        pendingPhoto = pending == null ? null : Uri.parse(pending);
        photoPreview = detailPhoto(null);
        form.addView(photoPreview, margins(matchWrap(), 0, 4, 0, 6));
        LinearLayout photoActions = horizontal();
        choosePhoto = button("添加图片", false, this::openPhotoPicker);
        removePhoto = button("移除图片", false, () -> {
            photoChanged = true;
            draftPhoto = null;
            updateEditorPhoto(existing);
        });
        photoActions.addView(choosePhoto, weighted());
        photoActions.addView(removePhoto, margins(weighted(), 8, 0, 0, 0));
        form.addView(photoActions, margins(matchWrap(), 0, 4, 0, 10));

        extraFields = vertical();
        Button status = button(choiceLabel(editorStatus.label), false, null);
        status.setOnClickListener(ignored -> pickStatus(editorStatus, false, selected -> {
            editorStatus = selected;
            status.setText(choiceLabel(selected.label));
        }));
        if (existing != null) form.addView(labeled("当前状态", status));
        extraFields.addView(labeled("预计价格（元，可选）", price));
        extraFields.addView(labeled("商品链接（可选）", link));
        extraFields.addView(labeled("店铺或平台（可选）", source));
        extraFields.addView(labeled("灵感备注（可选）", notes));
        if (existing == null) extraFields.addView(labeled("当前状态", status));
        if (draft != null) moreOpen = draft.getBoolean("more");
        extraFields.setVisibility(moreOpen ? View.VISIBLE : View.GONE);
        Button more = button(moreOpen ? "收起更多信息" : "更多信息", false, null);
        more.setOnClickListener(ignored -> {
            boolean open = extraFields.getVisibility() == View.GONE;
            extraFields.setVisibility(open ? View.VISIBLE : View.GONE);
            more.setText(open ? "收起更多信息" : "更多信息");
        });
        form.addView(more, matchWrap());
        form.addView(extraFields, matchWrap());
        if (existing != null) {
            Button delete = button("删除这条灵感", false, () -> confirmDelete(existing));
            delete.setTextColor(getColor(R.color.danger));
            form.addView(delete, margins(matchWrap(), 0, 16, 0, 0));
        }

        screen.addView(scroll(form), new LinearLayout.LayoutParams(-1, 0, 1));
        saveButton = button("保存灵感", true, () -> saveIdea(existing));
        screen.addView(saveButton, margins(matchWrap(), 16, 6, 16, 12));
        updateEditorPhoto(existing);
        mount(screen);
        if (pendingPhoto != null) loadEditorPhoto(pendingPhoto, existing);
    }

    private void saveIdea(GiftIdea existing) {
        if (value(name).trim().isEmpty()) {
            name.setError("请填写礼物名称");
            name.requestFocus();
            return;
        }
        try {
            String id = existing == null ? UUID.randomUUID().toString() : existing.id();
            long createdAt = existing == null ? System.currentTimeMillis() : existing.createdAt();
            boolean hasPhoto = photoChanged ? draftPhoto != null : existing != null && existing.hasPhoto();
            GiftIdea idea = new GiftIdea(id, value(name), BirthdayGift.parsePriceFen(value(price)),
                    value(link), value(source), editorPerson, value(notes), createdAt, editorStatus,
                    hasPhoto, existing == null ? null : existing.history());
            database.saveIdea(idea, photoChanged, draftPhoto);
            hideKeyboard();
            draftPhoto = null;
            ideaId = id;
            showDetail();
        } catch (RuntimeException error) { toast(error.getMessage()); }
    }

    private void confirmDelete(GiftIdea idea) {
        String message = "确定删除“" + idea.name() + "”吗？";
        if (idea.history() != null) message += " 已转入的生日礼物记录会保留。";
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("删除礼物灵感").setMessage(message)
                .setNegativeButton("取消", null).setPositiveButton("删除", (ignored, which) -> {
                    database.deleteIdea(idea.id());
                    ideaId = null;
                    goBack();
                }).create();
        showDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(getColor(R.color.danger));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setBackground(
                NiannianUi.pressable(this, getColor(R.color.warning_background), 23, 0, false));
    }

    private void pickPerson(boolean forFilter, boolean allowNone, String current, Consumer<String> onPick) {
        List<String> labels = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        if (forFilter) {
            labels.add("全部联系人");
            ids.add(null);
            labels.add("未指定联系人");
            ids.add("");
        } else if (allowNone) {
            labels.add("暂不指定");
            ids.add(null);
        }
        for (Person person : people) {
            labels.add(person.name + " · " + person.birthdayLabel());
            ids.add(person.id);
        }
        showChoices("选择联系人", labels, ids, current, onPick);
    }

    private void pickStatus(GiftIdea.Status current, boolean forFilter, Consumer<GiftIdea.Status> onPick) {
        List<GiftIdea.Status> options = new ArrayList<>();
        if (forFilter) options.add(null);
        for (GiftIdea.Status status : GiftIdea.Status.values()) {
            if (!forFilter || personContext == null || status != GiftIdea.Status.GIVEN) options.add(status);
        }
        List<String> labels = new ArrayList<>();
        for (GiftIdea.Status option : options) labels.add(statusLabel(option));
        showChoices("选择状态", labels, options, current, onPick);
    }

    private <T> void showChoices(String title, List<String> labels, List<T> options, T current, Consumer<T> onPick) {
        showDialog(new AlertDialog.Builder(this).setTitle(title)
                .setSingleChoiceItems(labels.toArray(new String[0]), options.indexOf(current), (dialog, index) -> {
                    dialog.dismiss();
                    onPick.accept(options.get(index));
                }).setNegativeButton("取消", null).create());
    }

    private void openPhotoPicker() {
        hideKeyboard();
        try {
            StoredPhoto.openPicker(this, PICK_PHOTO);
        } catch (ActivityNotFoundException error) { toast("没有可用的图片选择器"); }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent result) {
        super.onActivityResult(requestCode, resultCode, result);
        if (requestCode == PICK_PHOTO && resultCode == RESULT_OK && page == Page.EDITOR
                && result != null && result.getData() != null) {
            loadEditorPhoto(result.getData(), ideaId == null ? null : database.getIdea(ideaId));
        }
    }

    private void loadEditorPhoto(Uri uri, GiftIdea existing) {
        pendingPhoto = uri;
        updateEditorPhoto(existing);
        new Thread(() -> {
            byte[] photo = null;
            String failure = null;
            try { photo = StoredPhoto.FULL.read(getApplicationContext(), uri); }
            catch (Exception error) { failure = error.getMessage(); }
            byte[] loaded = photo;
            String reason = failure;
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing() || page != Page.EDITOR || pendingPhoto != uri) return;
                pendingPhoto = null;
                if (loaded != null) {
                    photoChanged = true;
                    draftPhoto = loaded;
                } else {
                    toast(reason == null ? "无法读取这张照片" : reason);
                }
                updateEditorPhoto(existing);
            });
        }, "gift-idea-photo").start();
    }

    private void updateEditorPhoto(GiftIdea existing) {
        byte[] bytes = photoChanged ? draftPhoto : existing == null ? null : database.getIdeaPhoto(existing.id());
        Bitmap photo = StoredPhoto.preview(bytes, false);
        photoPreview.setImageBitmap(photo);
        photoPreview.setVisibility(photo == null ? View.GONE : View.VISIBLE);
        boolean loading = pendingPhoto != null;
        choosePhoto.setText(loading ? "正在读取图片…" : photo == null ? "添加图片" : "更换图片");
        choosePhoto.setEnabled(!loading);
        removePhoto.setVisibility(photo == null ? View.GONE : View.VISIBLE);
        removePhoto.setEnabled(!loading);
        saveButton.setEnabled(!loading);
    }

    private void openProductLink(Uri uri) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
        catch (ActivityNotFoundException error) { toast("没有可用的浏览器，可长按复制链接"); }
    }

    private LinearLayout screen(String title, String action, Runnable onAction) {
        LinearLayout screen = vertical();
        screen.setBackgroundColor(getColor(R.color.paper));
        screen.setFitsSystemWindows(true);
        screen.setFocusableInTouchMode(true);
        LinearLayout bar = horizontal();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(8), dp(12), dp(8));
        Button back = button("‹", false, this::goBack);
        back.setPadding(0, 0, 0, 0);
        back.setContentDescription("返回");
        back.setTextSize(28);
        bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView heading = text(title, 22, true, R.color.ink);
        heading.setMaxLines(2);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(heading, margins(weighted(), 10, 0, 8, 0));
        if (action != null) bar.addView(button(action, page == Page.LIBRARY, onAction));
        screen.addView(bar, matchWrap());
        return screen;
    }

    private void mount(LinearLayout screen) {
        setContentView(screen);
        screen.requestFocus();
    }

    private ImageView detailPhoto(Bitmap image) {
        ImageView view = new ImageView(this);
        view.setImageBitmap(image);
        view.setAdjustViewBounds(true);
        view.setMaxHeight(dp(240));
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setBackground(NiannianUi.shape(this, getColor(R.color.surface), 14, 0));
        view.setClipToOutline(true);
        view.setContentDescription("礼物图片");
        return view;
    }

    private LinearLayout panel() {
        LinearLayout panel = vertical();
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));
        panel.setBackground(NiannianUi.shape(this, getColor(R.color.card), 20, getColor(R.color.line)));
        return panel;
    }

    private void addFact(LinearLayout parent, String label, String value) {
        TextView detail = text(value, 15, false, R.color.ink);
        detail.setTextIsSelectable(true);
        detail.setLineSpacing(dp(2), 1f);
        parent.addView(labeled(label, detail));
    }

    private LinearLayout labeled(String label, View content) {
        LinearLayout field = vertical();
        TextView caption = text(label, 13, true, R.color.muted);
        content.setId(View.generateViewId());
        caption.setLabelFor(content.getId());
        field.addView(caption, matchWrap());
        field.addView(content, margins(matchWrap(), 0, 6, 0, 0));
        field.setPadding(0, dp(6), 0, dp(8));
        return field;
    }

    private EditText field(String value, String hint, int inputType) {
        EditText field = new EditText(this);
        field.setSingleLine((inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0);
        field.setInputType(inputType);
        field.setText(value);
        field.setHint(hint);
        field.setTextSize(15);
        field.setTextColor(getColor(R.color.ink));
        field.setHintTextColor(getColor(R.color.muted));
        field.setMinHeight(dp(48));
        field.setPadding(dp(12), dp(10), dp(12), dp(10));
        field.setBackground(NiannianUi.field(this));
        return field;
    }

    private void showDialog(AlertDialog dialog) {
        dialog.show();
        dialog.getWindow().setBackgroundDrawable(NiannianUi.shape(this, getColor(R.color.paper), 24, 0));
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (positive != null && positive.getVisibility() == View.VISIBLE) NiannianUi.styleButton(positive, true);
        if (negative != null && negative.getVisibility() == View.VISIBLE) NiannianUi.styleButton(negative, false);
    }

    private LinearLayout dialogContent() {
        LinearLayout form = vertical();
        form.setPadding(dp(20), dp(12), dp(20), dp(8));
        form.setFocusableInTouchMode(true);
        return form;
    }

    private ScrollView scroll(LinearLayout content) {
        ScrollView view = new ScrollView(this);
        view.addView(content, matchWrap());
        return view;
    }

    private String personName(String id) {
        Person person = peopleById.get(id);
        return person == null ? "暂不指定" : person.name;
    }

    private String choiceLabel(String label) {
        return getString(R.string.choice_arrow, label);
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(focus.getWindowToken(), 0);
            focus.clearFocus();
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message == null ? "操作失败" : message, Toast.LENGTH_SHORT).show();
    }

    private static int decimalInput() { return InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL; }
    private static String value(EditText field) { return field.getText().toString(); }
    private static String draftValue(Bundle draft, String key, String fallback) {
        return draft == null ? fallback : draft.getString(key, fallback);
    }

    private TextView text(String value, int size, boolean bold, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(getColor(color));
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private Button button(String label, boolean primary, Runnable action) {
        Button button = NiannianUi.button(this, label, primary);
        if (action != null) button.setOnClickListener(ignored -> action.run());
        return button;
    }

    private LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout horizontal() { return new LinearLayout(this); }
    private int dp(int value) { return NiannianUi.dp(this, value); }
    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(-1, -2); }
    private LinearLayout.LayoutParams weighted() { return new LinearLayout.LayoutParams(0, -2, 1); }

    private LinearLayout.LayoutParams margins(LinearLayout.LayoutParams params, int left, int top, int right, int bottom) {
        params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return params;
    }

    private final class IdeaRow extends LinearLayout {
        private final ImageView photo;
        private final TextView title;
        private final TextView meta;
        private final TextView recipient;

        IdeaRow() {
            super(GiftIdeaActivity.this);
            setPadding(0, 0, 0, dp(8));
            LinearLayout card = horizontal();
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(12), dp(11), dp(12), dp(11));
            card.setBackground(NiannianUi.shape(GiftIdeaActivity.this, getColor(R.color.card), 17, getColor(R.color.line)));
            addView(card, matchWrap());
            photo = new ImageView(GiftIdeaActivity.this);
            photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            photo.setBackground(NiannianUi.shape(GiftIdeaActivity.this, getColor(R.color.surface), 12, 0));
            photo.setClipToOutline(true);
            card.addView(photo, margins(new LinearLayout.LayoutParams(dp(58), dp(58)), 0, 0, 12, 0));
            LinearLayout words = vertical();
            title = text("", 17, true, R.color.ink);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            meta = text("", 13, true, R.color.brand);
            recipient = text("", 13, false, R.color.muted);
            recipient.setMaxLines(1);
            recipient.setEllipsize(TextUtils.TruncateAt.END);
            words.addView(title, matchWrap());
            words.addView(meta, margins(matchWrap(), 0, 3, 0, 0));
            words.addView(recipient, margins(matchWrap(), 0, 2, 0, 0));
            card.addView(words, weighted());
        }

        void bind(GiftIdea idea) {
            title.setText(idea.name());
            meta.setText(idea.priceFen() == null ? idea.status().label : idea.status().label + " · ¥" + idea.priceYuan());
            recipient.setText(personName(idea.personId()));
            recipient.setVisibility(personContext == null ? View.VISIBLE : View.GONE);
            Bitmap image = idea.hasPhoto() ? StoredPhoto.preview(database.getIdeaPhoto(idea.id()), true) : null;
            photo.setImageBitmap(image);
            photo.setVisibility(image == null ? View.GONE : View.VISIBLE);
        }
    }
}
