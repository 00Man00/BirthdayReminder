package com.manleo.niannian;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.RemoteViews;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.time.LocalDate;
import java.util.function.IntConsumer;

public final class WidgetAppearanceActivity extends Activity {
    private static final int PICK_PHOTO = 41;
    private int widgetId;
    private FrameLayout previewFrame;
    private Button choosePhoto;
    private Button largePreview;
    private Button useDefault;
    private Button done;
    private RadioGroup tones;
    private LinearLayout photoControls;
    private SeekBar transparency;
    private SeekBar blur;
    private BirthdayWidget.LayoutSize widgetSize;
    private PreviewSelection requested;
    private PreviewSelection displayed;
    private Bitmap previewPhoto;
    private Bitmap renderedPhoto;
    private WidgetStyle style;
    private boolean renderPending;

    static Intent intentFor(Context context, int id) {
        return new Intent(context, WidgetAppearanceActivity.class)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        NiannianUi.styleWindow(this);
        widgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        setResult(RESULT_CANCELED, widgetResult());
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        if (!isOurWidget(this, manager, widgetId)) {
            finish();
            return;
        }
        widgetSize = BirthdayWidget.layoutSize(this, manager.getAppWidgetOptions(widgetId));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        scroll.setBackgroundColor(getColor(R.color.paper));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(22), dp(22), dp(22), dp(22));
        scroll.addView(body);
        setContentView(scroll);

        TextView title = new TextView(this);
        title.setText("小组件背景");
        title.setTextSize(27);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(getColor(R.color.ink));
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        done = NiannianUi.button(this, "应用", true);
        done.setOnClickListener(view -> applyBackground());
        heading.addView(done, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        body.addView(heading);

        TextView previewLabel = new TextView(this);
        previewLabel.setText("小组件预览");
        previewLabel.setTextSize(15);
        previewLabel.setTextColor(getColor(R.color.ink));
        previewLabel.setPadding(0, dp(22), 0, 0);
        body.addView(previewLabel);
        previewFrame = new FrameLayout(this);
        previewFrame.setBackgroundResource(R.drawable.birthday_widget_background);
        int available = Math.max(1, Math.min(dp(480), getResources().getDisplayMetrics().widthPixels - dp(44)));
        float scale = Math.min((float) available / widgetSize.widthDp, (float) dp(210) / widgetSize.heightDp);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(
                Math.max(1, Math.round(widgetSize.widthDp * scale)),
                Math.max(1, Math.round(widgetSize.heightDp * scale)));
        previewParams.gravity = Gravity.CENTER_HORIZONTAL;
        previewParams.setMargins(0, dp(10), 0, dp(16));
        body.addView(previewFrame, previewParams);

        LinearLayout photoActions = new LinearLayout(this);
        choosePhoto = NiannianUi.button(this, "选择照片", true);
        choosePhoto.setOnClickListener(view -> pickPhoto());
        photoActions.addView(choosePhoto, new LinearLayout.LayoutParams(0, dp(48), 1));
        largePreview = NiannianUi.button(this, "预览图片", false);
        largePreview.setOnClickListener(view -> showLargePhoto());
        LinearLayout.LayoutParams previewButton = new LinearLayout.LayoutParams(0, dp(48), 1);
        previewButton.setMarginStart(dp(8));
        photoActions.addView(largePreview, previewButton);
        body.addView(photoActions);
        previewFrame.setOnClickListener(view -> showLargePhoto());
        previewFrame.setContentDescription("打开背景大图预览");
        addToneControls(body);
        photoControls = new LinearLayout(this);
        photoControls.setOrientation(LinearLayout.VERTICAL);
        body.addView(photoControls);
        transparency = addSlider("照片透明度", value -> {
            style = new WidgetStyle(style.tone, value, style.blur);
            updatePreviewAppearance();
        });
        blur = addSlider("模糊程度", value -> {
            style = new WidgetStyle(style.tone, style.transparency, value);
            renderPhotoPreview();
        });
        useDefault = NiannianUi.button(this, "移除照片", false);
        useDefault.setOnClickListener(view -> requestPreview(new PreviewSelection(null, true)));
        photoControls.addView(useDefault, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        String pendingUri = state == null ? null : state.getString("photoUri");
        if (state != null && state.containsKey("tone")) {
            style = new WidgetStyle(WidgetStyle.Tone.valueOf(state.getString("tone")),
                    state.getInt("transparency"), state.getInt("blur"));
        }
        requested = new PreviewSelection(pendingUri == null ? null : Uri.parse(pendingUri),
                state != null && state.getBoolean("useDefault"));
        requestPreview(requested);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (requested != null) {
            if (requested.uri != null) state.putString("photoUri", requested.uri.toString());
            state.putBoolean("useDefault", requested.useDefault);
        }
        if (style != null) {
            state.putString("tone", style.tone.name());
            state.putInt("transparency", style.transparency);
            state.putInt("blur", style.blur);
        }
    }

    private void addToneControls(LinearLayout body) {
        TextView label = new TextView(this);
        label.setText("底色");
        label.setTextSize(15);
        label.setTextColor(getColor(R.color.ink));
        label.setPadding(0, dp(18), 0, dp(4));
        body.addView(label);
        tones = new RadioGroup(this);
        tones.setOrientation(LinearLayout.HORIZONTAL);
        for (WidgetStyle.Tone tone : WidgetStyle.Tone.values()) {
            RadioButton option = new RadioButton(this);
            option.setId(View.generateViewId());
            option.setTag(tone);
            option.setText(tone.label);
            option.setTextColor(tone.foreground);
            option.setButtonTintList(ColorStateList.valueOf(tone.foreground));
            option.setBackground(NiannianUi.shape(this, tone.surface, 12, getColor(R.color.line)));
            option.setGravity(Gravity.CENTER_VERTICAL);
            option.setPadding(dp(4), 0, dp(4), 0);
            RadioGroup.LayoutParams params = new RadioGroup.LayoutParams(0, dp(46), 1);
            if (tones.getChildCount() > 0) params.setMarginStart(dp(5));
            tones.addView(option, params);
        }
        tones.setOnCheckedChangeListener((group, id) -> {
            View selected = group.findViewById(id);
            if (style == null || selected == null || selected.getTag() == style.tone) return;
            style = new WidgetStyle((WidgetStyle.Tone) selected.getTag(), style.transparency, style.blur);
            updatePreviewAppearance();
        });
        body.addView(tones);
    }

    private SeekBar addSlider(String label, IntConsumer onChange) {
        TextView value = new TextView(this);
        value.setTextSize(15);
        value.setTextColor(getColor(R.color.ink));
        value.setPadding(0, dp(12), 0, 0);
        photoControls.addView(value);
        SeekBar slider = new SeekBar(this);
        slider.setContentDescription(label);
        slider.setMax(100);
        slider.setProgressTintList(ColorStateList.valueOf(getColor(R.color.brand)));
        slider.setThumbTintList(ColorStateList.valueOf(getColor(R.color.brand)));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                value.setText(label + "  " + progress + "%");
                if (fromUser) onChange.accept(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        value.setText(label + "  0%");
        photoControls.addView(slider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        return slider;
    }

    @SuppressWarnings("deprecation")
    private void pickPhoto() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*")
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true);
        try {
            startActivityForResult(pick, PICK_PHOTO);
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "手机上没有可用的照片选择器。", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_PHOTO && resultCode == RESULT_OK && data != null && data.getData() != null) {
            requestPreview(new PreviewSelection(data.getData(), false));
        }
    }

    private void requestPreview(PreviewSelection selection) {
        requested = selection;
        setBusy(true);
        Context app = getApplicationContext();
        WidgetStyle draftStyle = style;
        BirthdayWidget.runInBackground(() -> {
            Bitmap bitmap = null;
            try (BirthdayDatabase database = new BirthdayDatabase(app)) {
                WidgetBackground saved = draftStyle == null || (selection.uri == null && !selection.useDefault)
                        ? WidgetBackground.load(app, widgetId) : null;
                WidgetStyle activeStyle = draftStyle == null ? saved.style : draftStyle;
                if (selection.uri != null) {
                    bitmap = WidgetBackground.decode(app, selection.uri);
                } else if (!selection.useDefault) {
                    bitmap = saved.photo;
                }
                LocalDate today = LocalDate.now(BirthdayWidget.CHINA_ZONE);
                BirthdayCalculator.Upcoming next = BirthdayCalculator.nextUpcoming(database.listPeople(), today);
                Bitmap rendered = WidgetBackground.renderPhoto(app, bitmap, widgetSize, activeStyle.blur);
                RemoteViews views = BirthdayWidget.buildViews(app, next, today, widgetSize, rendered, activeStyle);
                Bitmap photo = bitmap;
                runOnUiThread(() -> showWidgetPreview(selection, views, photo, rendered, activeStyle));
            } catch (IOException | RuntimeException error) {
                if (bitmap != null) bitmap.recycle();
                runOnUiThread(() -> previewFailed(selection));
            }
        });
    }

    private void showWidgetPreview(PreviewSelection selection, RemoteViews views, Bitmap photo,
                                   Bitmap rendered, WidgetStyle activeStyle) {
        if (isFinishing() || isDestroyed() || requested != selection) {
            if (photo != null) photo.recycle();
            return;
        }
        try {
            View content = views.apply(this, previewFrame);
            previewFrame.removeAllViews();
            previewFrame.addView(content, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            displayed = selection;
            previewPhoto = photo;
            renderedPhoto = rendered;
            style = activeStyle;
            RadioButton option = tones.findViewWithTag(style.tone);
            tones.check(option.getId());
            transparency.setProgress(style.transparency);
            blur.setProgress(style.blur);
            setBusy(false);
        } catch (RuntimeException error) {
            if (photo != null) photo.recycle();
            previewFailed(selection);
        }
    }

    private void renderPhotoPreview() {
        if (renderPending || previewPhoto == null || requested != displayed) return;
        renderPending = true;
        Context app = getApplicationContext();
        Bitmap source = previewPhoto;
        int amount = style.blur;
        BirthdayWidget.runInBackground(() -> {
            Bitmap bitmap = WidgetBackground.renderPhoto(app, source, widgetSize, amount);
            runOnUiThread(() -> {
                renderPending = false;
                if (isFinishing() || isDestroyed() || source != previewPhoto || requested != displayed) return;
                renderedPhoto = bitmap;
                updatePreviewAppearance();
                if (style.blur != amount) renderPhotoPreview();
            });
        });
    }

    private void updatePreviewAppearance() {
        View content = previewFrame.getChildAt(0);
        if (content == null) return;
        RemoteViews views = new RemoteViews(getPackageName(), R.layout.birthday_widget);
        BirthdayWidget.applyAppearance(views, widgetSize, renderedPhoto, style);
        views.reapply(this, content);
    }

    private void previewFailed(PreviewSelection selection) {
        if (isFinishing() || isDestroyed() || requested != selection) return;
        if (displayed != null) {
            requested = displayed;
            setBusy(false);
        } else if (selection.uri != null) {
            requestPreview(new PreviewSelection(null, false));
        } else {
            setBusy(false);
        }
        Toast.makeText(this, "无法预览这张图片，请试试另一张。", Toast.LENGTH_LONG).show();
    }

    private void showLargePhoto() {
        if (!largePreview.isEnabled() || previewPhoto == null) return;
        ImageView image = new ImageView(this);
        image.setContentDescription("完整背景照片");
        image.setImageBitmap(previewPhoto);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setAdjustViewBounds(true);
        int height = Math.min(dp(440), Math.round(getResources().getDisplayMetrics().heightPixels * 0.55f));
        image.setMaxHeight(height);
        FrameLayout panel = new FrameLayout(this);
        panel.setPadding(dp(16), 0, dp(16), 0);
        panel.addView(image, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("预览图片")
                .setView(panel)
                .setPositiveButton("关闭", null)
                .show();
    }

    private void applyBackground() {
        if (displayed == null) return;
        Bitmap photo = previewPhoto;
        WidgetStyle selectedStyle = style;
        setBusy(true);
        Context app = getApplicationContext();
        BirthdayWidget.runInBackground(() -> {
            AppWidgetManager manager = AppWidgetManager.getInstance(app);
            try {
                if (!isOurWidget(app, manager, widgetId)) throw new IOException("Widget no longer exists");
                WidgetBackground.save(app, widgetId, photo, selectedStyle);
                BirthdayWidget.updateWidgets(app, manager, new int[]{widgetId});
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) finishWithResult();
                });
            } catch (IOException | RuntimeException error) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setBusy(false);
                    Toast.makeText(this, "无法应用背景，请试试另一张照片。", Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void setBusy(boolean busy) {
        choosePhoto.setEnabled(!busy);
        useDefault.setEnabled(!busy);
        done.setEnabled(!busy && displayed != null);
        largePreview.setEnabled(!busy && previewPhoto != null);
        previewFrame.setClickable(largePreview.isEnabled());
        photoControls.setVisibility(previewPhoto != null ? View.VISIBLE : View.GONE);
        transparency.setEnabled(!busy);
        blur.setEnabled(!busy);
        for (int index = 0; index < tones.getChildCount(); index++) {
            tones.getChildAt(index).setEnabled(!busy);
        }
    }

    private void finishWithResult() {
        setResult(RESULT_OK, widgetResult());
        finish();
    }

    private Intent widgetResult() {
        return new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
    }

    private static boolean isOurWidget(Context context, AppWidgetManager manager, int id) {
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        return info != null && new ComponentName(context, BirthdayWidget.class).equals(info.provider);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static final class PreviewSelection {
        final Uri uri;
        final boolean useDefault;

        PreviewSelection(Uri uri, boolean useDefault) {
            this.uri = uri;
            this.useDefault = useDefault;
        }
    }
}
