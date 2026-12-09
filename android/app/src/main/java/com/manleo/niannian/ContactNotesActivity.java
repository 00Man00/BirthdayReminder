package com.manleo.niannian;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.window.OnBackInvokedDispatcher;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public final class ContactNotesActivity extends Activity {
    private static final int PICK_PHOTO = 41;
    private enum Page { LIST, NOTE, EDIT }

    private BirthdayDatabase database;
    private ContactProfileStore profiles;
    private Person person;
    private boolean directEntry;
    private Page page;
    private String noteId;

    private EditText body;
    private LocalDate selectedDate;
    private byte[] photo;
    private boolean photoChanged;
    private Uri pendingPhoto;
    private ImageView preview;
    private Button pickPhoto;
    private Button removePhoto;
    private Button save;

    static Intent intent(Context context, String personId, String noteId, boolean create) {
        return new Intent(context, ContactNotesActivity.class).putExtra("personId", personId)
                .putExtra("noteId", noteId).putExtra("create", create);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        NiannianUi.styleWindow(this);
        database = new BirthdayDatabase(this);
        profiles = database.profiles();
        String personId = getIntent().getStringExtra("personId");
        person = personId == null ? null : database.getPerson(personId);
        if (person == null) {
            finish();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
        String initialId = getIntent().getStringExtra("noteId");
        boolean create = getIntent().getBooleanExtra("create", false);
        directEntry = create || initialId != null;
        noteId = state == null ? initialId : state.getString("noteId");
        Page initialPage = create ? Page.EDIT : initialId == null ? Page.LIST : Page.NOTE;
        page = state == null ? initialPage : Page.valueOf(state.getString("page"));
        switch (page) {
            case LIST -> showList();
            case NOTE -> showNote();
            case EDIT -> showEditor(state);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (page == null) return;
        state.putString("page", page.name());
        state.putString("noteId", noteId);
        if (page == Page.EDIT && body != null) {
            state.putString("body", body.getText().toString());
            state.putString("date", selectedDate.toString());
            state.putBoolean("photoChanged", photoChanged);
            state.putByteArray("photo", photo);
            if (pendingPhoto != null) state.putString("pendingPhoto", pendingPhoto.toString());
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
        photo = null;
        if (page == Page.EDIT && noteId != null) showNote();
        else if (page == Page.LIST || directEntry) finish();
        else showList();
    }

    private void showList() {
        page = Page.LIST;
        noteId = null;
        LinearLayout screen = screen("随手记", "＋ 新增", () -> showEditor(null));
        List<ContactNote> notes = profiles.notes(person.id, 0);
        if (notes.isEmpty()) {
            TextView empty = text("记下想留住的小细节。", 15, false, R.color.muted);
            empty.setGravity(Gravity.CENTER);
            screen.addView(empty, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        } else {
            ListView list = new ListView(this);
            list.setDivider(null);
            list.setPadding(dp(16), dp(4), dp(16), dp(12));
            list.setClipToPadding(false);
            list.setAdapter(new ArrayAdapter<ContactNote>(this, 0, notes) {
                @Override
                public View getView(int position, View recycled, ViewGroup parent) {
                    NoteRow row = recycled instanceof NoteRow old ? old : new NoteRow();
                    row.bind(getItem(position));
                    return row;
                }
            });
            list.setOnItemClickListener((parent, row, position, id) -> {
                noteId = notes.get(position).id();
                showNote();
            });
            screen.addView(list, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        }
        mount(screen);
    }

    private void showNote() {
        ContactNote note = currentNote();
        if (note == null) {
            if (directEntry) finish();
            else showList();
            return;
        }
        page = Page.NOTE;
        LinearLayout screen = screen("随手记", "更多", () -> showNoteMenu(note));
        LinearLayout content = content();
        LinearLayout card = vertical();
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        card.setBackground(NiannianUi.shape(this, getColor(R.color.card), 20, getColor(R.color.line)));
        card.addView(text(note.date().toString(), 14, true, R.color.brand), space(10));
        TextView detail = text(note.text(), 17, false, R.color.ink);
        detail.setTextIsSelectable(true);
        detail.setLineSpacing(dp(3), 1f);
        card.addView(detail, space(12));
        Bitmap image = StoredPhoto.preview(profiles.notePhoto(note), false);
        if (image != null) card.addView(photoView(image), space(0));
        content.addView(card, space(0));
        screen.addView(scroll(content), new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        mount(screen);
    }

    private void showNoteMenu(ContactNote note) {
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("随手记操作")
                .setItems(new String[]{"编辑", "转为礼物灵感", "删除"}, (shown, index) -> {
                    switch (index) {
                        case 0 -> showEditor(null);
                        case 1 -> startActivity(GiftIdeaActivity.intentForNote(this, note));
                        case 2 -> confirmDelete(note);
                    }
                }).setNegativeButton("取消", null).create();
        styleAndShow(dialog);
    }

    private void confirmDelete(ContactNote note) {
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("删除随手记")
                .setMessage("这条记录及其中的图片会删除。已保存的礼物灵感会保留。")
                .setNegativeButton("取消", null).setPositiveButton("删除", (shown, which) -> {
                    profiles.deleteNote(note);
                    if (directEntry) finish();
                    else showList();
                }).create();
        styleAndShow(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(getColor(R.color.danger));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setBackground(
                NiannianUi.pressable(this, getColor(R.color.warning_background), 23, 0, false));
    }

    private void showEditor(Bundle state) {
        ContactNote old = currentNote();
        if (noteId != null && old == null) {
            showNote();
            return;
        }
        page = Page.EDIT;
        LinearLayout screen = screen(old == null ? "写随手记" : "编辑随手记", null, null);
        LinearLayout form = content();
        String text = old == null ? "" : old.text();
        LocalDate day = old == null ? LocalDate.now(ReminderPlan.CHINA_ZONE) : old.date();
        selectedDate = state == null ? day : LocalDate.parse(state.getString("date"));
        Button date = button(selectedDate.toString(), false, null);
        date.setContentDescription("修改记录日期");
        date.setOnClickListener(view -> new DatePickerDialog(this, (picker, year, month, dayOfMonth) -> {
            selectedDate = LocalDate.of(year, month + 1, dayOfMonth);
            date.setText(selectedDate.toString());
        }, selectedDate.getYear(), selectedDate.getMonthValue() - 1, selectedDate.getDayOfMonth()).show());
        form.addView(text("记录日期", 13, true, R.color.muted), space(5));
        form.addView(date, space(15));

        body = new EditText(this);
        body.setText(state == null ? text : state.getString("body", text));
        body.setTextSize(16);
        body.setTextColor(getColor(R.color.ink));
        body.setHintTextColor(getColor(R.color.muted));
        body.setHint("记下今天想留住的小事");
        body.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        body.setGravity(Gravity.TOP | Gravity.START);
        body.setMinLines(4);
        body.setMaxLines(8);
        body.setPadding(dp(12), dp(12), dp(12), dp(12));
        body.setBackground(NiannianUi.field(this));
        body.setFilters(new InputFilter[]{new InputFilter.LengthFilter(BirthdayGift.MAX_NOTES)});
        form.addView(body, space(12));

        photoChanged = state != null && state.getBoolean("photoChanged");
        photo = photoChanged ? state.getByteArray("photo") : old == null ? null : profiles.notePhoto(old);
        String pending = state == null ? null : state.getString("pendingPhoto");
        pendingPhoto = pending == null ? null : Uri.parse(pending);
        preview = photoView(null);
        form.addView(preview, space(8));
        LinearLayout actions = new LinearLayout(this);
        pickPhoto = button("添加图片", false, this::choosePhoto);
        actions.addView(pickPhoto, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        removePhoto = button("移除图片", false, () -> {
            photoChanged = true;
            photo = null;
            updateEditorPhoto();
        });
        LinearLayout.LayoutParams removeParams = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        removeParams.setMarginStart(dp(8));
        actions.addView(removePhoto, removeParams);
        form.addView(actions, space(0));
        screen.addView(scroll(form), new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));

        save = button("保存随手记", true, () -> saveNote(old));
        LinearLayout.LayoutParams footer = space(12);
        footer.setMargins(dp(16), dp(6), dp(16), dp(12));
        screen.addView(save, footer);
        updateEditorPhoto();
        mount(screen);
        if (pendingPhoto != null) loadPhoto(pendingPhoto);
    }

    private void saveNote(ContactNote old) {
        try {
            String id = old == null ? UUID.randomUUID().toString() : old.id();
            long created = old == null ? System.currentTimeMillis() : old.createdAt();
            ContactNote note = new ContactNote(id, person.id, body.getText().toString(), selectedDate, created, photo != null);
            profiles.saveNote(note, photoChanged, photo);
            hideKeyboard();
            photo = null;
            noteId = id;
            showNote();
        } catch (IllegalArgumentException error) {
            body.setError(error.getMessage());
            body.requestFocus();
        }
    }

    private ContactNote currentNote() {
        return noteId == null ? null : profiles.note(person.id, noteId);
    }

    private void choosePhoto() {
        hideKeyboard();
        try { StoredPhoto.openPicker(this, PICK_PHOTO); }
        catch (ActivityNotFoundException error) { toast("没有可用的图片选择器"); }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent result) {
        super.onActivityResult(requestCode, resultCode, result);
        if (requestCode == PICK_PHOTO && resultCode == RESULT_OK && page == Page.EDIT
                && result != null && result.getData() != null) loadPhoto(result.getData());
    }

    private void loadPhoto(Uri uri) {
        pendingPhoto = uri;
        updateEditorPhoto();
        new Thread(() -> {
            byte[] loaded = null;
            try { loaded = StoredPhoto.FULL.read(getApplicationContext(), uri); }
            catch (Exception ignored) { }
            byte[] result = loaded;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || page != Page.EDIT || pendingPhoto != uri) return;
                pendingPhoto = null;
                if (result == null) toast("无法读取这张照片");
                else {
                    photoChanged = true;
                    photo = result;
                }
                updateEditorPhoto();
            });
        }, "contact-note-photo").start();
    }

    private void updateEditorPhoto() {
        preview.setImageBitmap(StoredPhoto.preview(photo, false));
        preview.setVisibility(photo == null ? View.GONE : View.VISIBLE);
        removePhoto.setVisibility(photo == null ? View.GONE : View.VISIBLE);
        boolean loading = pendingPhoto != null;
        pickPhoto.setText(loading ? "正在读取图片…" : photo == null ? "添加图片" : "更换图片");
        pickPhoto.setEnabled(!loading);
        removePhoto.setEnabled(!loading);
        save.setEnabled(!loading);
    }

    private LinearLayout screen(String title, String action, Runnable callback) {
        LinearLayout screen = vertical();
        screen.setFitsSystemWindows(true);
        screen.setFocusableInTouchMode(true);
        screen.setBackgroundColor(getColor(R.color.paper));
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(12), dp(8), dp(12), dp(8));
        Button back = button("‹", false, this::goBack);
        back.setPadding(0, 0, 0, 0);
        back.setTextSize(28);
        back.setContentDescription("返回");
        toolbar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout titleBlock = vertical();
        titleBlock.addView(text(title, 22, true, R.color.ink));
        TextView name = text(person.name, 12, false, R.color.muted);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        titleBlock.addView(name);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        titleParams.setMargins(dp(10), 0, dp(8), 0);
        toolbar.addView(titleBlock, titleParams);
        if (action != null) toolbar.addView(button(action, page == Page.LIST, callback));
        screen.addView(toolbar, space(0));
        return screen;
    }

    private void mount(LinearLayout screen) {
        setContentView(screen);
        screen.requestFocus();
    }

    private void styleAndShow(AlertDialog dialog) {
        dialog.show();
        dialog.getWindow().setBackgroundDrawable(NiannianUi.shape(this, getColor(R.color.paper), 24, 0));
        Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (positive != null && positive.getVisibility() == View.VISIBLE) NiannianUi.styleButton(positive, true);
        if (negative != null && negative.getVisibility() == View.VISIBLE) NiannianUi.styleButton(negative, false);
    }

    private ImageView photoView(Bitmap photo) {
        ImageView image = new ImageView(this);
        image.setImageBitmap(photo);
        image.setAdjustViewBounds(true);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setMaxHeight(dp(240));
        image.setBackground(NiannianUi.shape(this, getColor(R.color.surface), 13, 0));
        image.setClipToOutline(true);
        image.setContentDescription("随手记图片");
        return image;
    }

    private LinearLayout content() {
        LinearLayout view = vertical();
        view.setPadding(dp(16), dp(6), dp(16), dp(12));
        return view;
    }

    private ScrollView scroll(LinearLayout content) {
        ScrollView view = new ScrollView(this);
        view.addView(content, space(0));
        return view;
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) getSystemService(InputMethodManager.class).hideSoftInputFromWindow(focus.getWindowToken(), 0);
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }
    private int dp(int value) { return NiannianUi.dp(this, value); }

    private LinearLayout vertical() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout.LayoutParams space(int bottom) {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        layout.bottomMargin = dp(bottom);
        return layout;
    }

    private TextView text(String value, int size, boolean bold, int color) {
        return NiannianUi.text(this, value, size, bold, color);
    }

    private Button button(String label, boolean primary, Runnable onClick) {
        Button view = NiannianUi.button(this, label, primary);
        if (onClick != null) view.setOnClickListener(ignored -> onClick.run());
        return view;
    }

    private final class NoteRow extends LinearLayout {
        private final TextView date;
        private final TextView excerpt;
        private final ImageView thumbnail;

        NoteRow() {
            super(ContactNotesActivity.this);
            setPadding(0, 0, 0, dp(8));
            LinearLayout card = new LinearLayout(ContactNotesActivity.this);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(13), dp(11), dp(13), dp(11));
            card.setBackground(NiannianUi.shape(ContactNotesActivity.this, getColor(R.color.card), 17, getColor(R.color.line)));
            addView(card, space(0));
            LinearLayout copy = vertical();
            date = text("", 13, true, R.color.brand);
            copy.addView(date, space(4));
            excerpt = text("", 15, false, R.color.ink);
            excerpt.setMaxLines(3);
            excerpt.setEllipsize(TextUtils.TruncateAt.END);
            copy.addView(excerpt, space(0));
            card.addView(copy, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
            thumbnail = photoView(null);
            thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(54), dp(54));
            size.setMarginStart(dp(9));
            card.addView(thumbnail, size);
        }

        void bind(ContactNote note) {
            date.setText(note.date().toString());
            excerpt.setText(note.text());
            Bitmap image = note.hasPhoto() ? StoredPhoto.preview(profiles.notePhoto(note), true) : null;
            thumbnail.setImageBitmap(image);
            thumbnail.setVisibility(image == null ? View.GONE : View.VISIBLE);
        }
    }
}
