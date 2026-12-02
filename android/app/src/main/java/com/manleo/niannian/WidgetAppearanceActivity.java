package com.manleo.niannian;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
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
import android.widget.RemoteViews;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.time.LocalDate;

public final class WidgetAppearanceActivity extends Activity {
    private static final int PICK_PHOTO = 41;
    private int widgetId;
    private FrameLayout previewFrame;
    private Button choosePhoto;
    private Button largePreview;
    private Button useDefault;
    private Button done;
    private BirthdayWidget.LayoutSize widgetSize;
    private PreviewSelection requested;
    private PreviewSelection displayed;
    private Bitmap previewPhoto;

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

        choosePhoto = addButton(body, "选择照片", true, view -> pickPhoto());
        largePreview = addButton(body, "预览图片", false, view -> showLargePhoto());
        previewFrame.setOnClickListener(view -> showLargePhoto());
        previewFrame.setContentDescription("打开背景大图预览");
        useDefault = addButton(body, "恢复默认背景", false,
                view -> requestPreview(new PreviewSelection(null, true)));
        TextView hint = new TextView(this);
        hint.setText("照片会按比例完整显示。选好后，点「应用」更新桌面小组件。");
        hint.setTextColor(getColor(R.color.muted));
        hint.setPadding(0, dp(12), 0, 0);
        body.addView(hint);

        String pendingUri = state == null ? null : state.getString("photoUri");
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
    }

    private Button addButton(LinearLayout parent, String label, boolean primary, View.OnClickListener click) {
        Button button = NiannianUi.button(this, label, primary);
        button.setOnClickListener(click);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        params.bottomMargin = dp(8);
        parent.addView(button, params);
        return button;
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
        BirthdayWidget.runInBackground(() -> {
            Bitmap bitmap = null;
            try (BirthdayDatabase database = new BirthdayDatabase(app)) {
                if (selection.uri != null) {
                    bitmap = WidgetBackground.decode(app, selection.uri);
                } else if (!selection.useDefault) {
                    bitmap = WidgetBackground.load(app, widgetId);
                }
                LocalDate today = LocalDate.now(BirthdayWidget.CHINA_ZONE);
                BirthdayCalculator.Upcoming next = BirthdayCalculator.nextUpcoming(database.listPeople(), today);
                RemoteViews views = BirthdayWidget.buildViews(app, next, today, widgetSize, bitmap);
                Bitmap photo = bitmap;
                runOnUiThread(() -> showWidgetPreview(selection, views, photo));
            } catch (IOException | RuntimeException error) {
                if (bitmap != null) bitmap.recycle();
                runOnUiThread(() -> previewFailed(selection));
            }
        });
    }

    private void showWidgetPreview(PreviewSelection selection, RemoteViews views, Bitmap photo) {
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
            setBusy(false);
        } catch (RuntimeException error) {
            if (photo != null) photo.recycle();
            previewFailed(selection);
        }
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
        PreviewSelection selection = displayed;
        Bitmap photo = previewPhoto;
        setBusy(true);
        Context app = getApplicationContext();
        BirthdayWidget.runInBackground(() -> {
            AppWidgetManager manager = AppWidgetManager.getInstance(app);
            try {
                if (!isOurWidget(app, manager, widgetId)) throw new IOException("Widget no longer exists");
                if (selection.useDefault) WidgetBackground.remove(app, widgetId);
                else if (selection.uri != null) WidgetBackground.save(app, widgetId, photo);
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
