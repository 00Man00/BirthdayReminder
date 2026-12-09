package com.manleo.niannian;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.Gravity;
import android.view.Window;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

final class NiannianUi {
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final int[] DISABLED = {-android.R.attr.state_enabled};
    private static final int[] FOCUSED = {android.R.attr.state_focused};

    private NiannianUi() { }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static void styleWindow(Activity activity) {
        Window window = activity.getWindow();
        int paper = activity.getColor(R.color.paper);
        window.setStatusBarColor(paper);
        window.setNavigationBarColor(paper);
        View decor = window.getDecorView();
        int lightBars = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        boolean dark = (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int flags = decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(dark ? flags & ~lightBars : flags | lightBars);
    }

    static TextView text(Context context, String text, int size, boolean bold, int color) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(context.getColor(color));
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    static void showAvatar(FrameLayout frame, String name, byte[] photo, int diameter, boolean thumbnail) {
        Context context = frame.getContext();
        frame.removeAllViews();
        frame.setBackground(shape(context, context.getColor(R.color.brand_gentle), diameter / 2, 0));
        frame.setClipToOutline(true);
        android.graphics.Bitmap bitmap = StoredPhoto.preview(photo, thumbnail);
        if (bitmap == null) {
            String glyph = name.isBlank() ? "念" : name.substring(0, name.offsetByCodePoints(0, 1));
            TextView initial = text(context, glyph, Math.max(13, diameter / 2), true, R.color.brand_deep);
            initial.setGravity(Gravity.CENTER);
            frame.addView(initial, new FrameLayout.LayoutParams(-1, -1));
        } else {
            ImageView image = new ImageView(context);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setImageBitmap(bitmap);
            frame.addView(image, new FrameLayout.LayoutParams(-1, -1));
        }
    }

    static GradientDrawable shape(Context context, int fill, int radius, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(context, radius));
        if (stroke != 0) drawable.setStroke(dp(context, 1), stroke);
        return drawable;
    }

    static Drawable field(Context context) {
        StateListDrawable states = new StateListDrawable();
        int paper = context.getColor(R.color.paper);
        states.addState(FOCUSED, shape(context, paper, 14, context.getColor(R.color.brand)));
        states.addState(new int[0], shape(context, paper, 14, context.getColor(R.color.line)));
        return states;
    }

    static Drawable pressable(Context context, int fill, int radius, int stroke, boolean dark) {
        return new RippleDrawable(ColorStateList.valueOf(dark ? 0x26FFFFFF : context.getColor(R.color.ripple_on_light)),
                shape(context, fill, radius, stroke), null);
    }

    static Button button(Context context, String text, boolean primary) {
        Button button = new Button(context);
        button.setText(text);
        styleButton(button, primary);
        return button;
    }

    static void styleButton(Button button, boolean primary) {
        Context context = button.getContext();
        int ink = context.getColor(primary ? R.color.on_brand : R.color.brand);
        int fill = context.getColor(primary ? R.color.primary_fill : R.color.card);
        int border = primary ? 0 : context.getColor(R.color.line);
        StateListDrawable background = new StateListDrawable();
        background.addState(DISABLED, shape(context, context.getColor(R.color.surface), 23, 0));
        background.addState(new int[0], pressable(context, fill, 23, border, primary));
        button.setBackground(background);
        button.setTextColor(new ColorStateList(new int[][]{DISABLED, new int[0]},
                new int[]{context.getColor(R.color.muted), ink}));
        button.setAllCaps(false);
        button.setTypeface(MEDIUM);
        button.setTextSize(14);
        button.setMinHeight(dp(context, 44));
        button.setMinimumHeight(dp(context, 44));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(context, 14), 0, dp(context, 14), 0);
        button.setStateListAnimator(null);
    }
}
