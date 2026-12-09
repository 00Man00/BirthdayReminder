package com.manleo.niannian;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

final class AnnualCard {
    private static final int PAPER = 0xFFFBF1E8;
    private static final int PANEL = 0xFFFFFAF4;
    private static final int INK = 0xFF382522;
    private static final int BRAND = 0xFF884353;
    private static final int MUTED = 0xFF6D5148;
    private static final int LINE = 0xFFE6CFC0;
    private static final int WIDTH = 360;
    private static final int SCALE = 3;

    private AnnualCard() { }

    static Bitmap render(AnnualCardContent content) {
        StaticLayout amount = content.amount() == null ? null : paragraph(content.amount(), 15);
        StaticLayout people = content.names() == null ? null : paragraph(content.names(), 15);
        int height = 304 + extraHeight(amount) + extraHeight(people);
        Bitmap image = Bitmap.createBitmap(WIDTH * SCALE, height * SCALE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        canvas.scale(SCALE, SCALE);
        canvas.drawColor(PAPER);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(PANEL);
        canvas.drawRoundRect(14, 14, 346, height - 14, 24, 24, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1);
        paint.setColor(LINE);
        canvas.drawRoundRect(14, 14, 346, height - 14, 24, 24, paint);
        paint.setStyle(Paint.Style.FILL);

        drawText(canvas, paint, "念念", 34, 53, 14, BRAND, true, Paint.Align.LEFT);
        drawText(canvas, paint, content.year() + " 年度心意", 34, 100, 30, INK, true, Paint.Align.LEFT);
        divider(canvas, paint, 120);
        metric(canvas, paint, content.gifts(), "送出的礼物", 78);
        metric(canvas, paint, content.notes(), "留下的随手记", 180);
        metric(canvas, paint, content.recipients(), "涉及的亲友", 282);
        divider(canvas, paint, 217);

        int top = 236;
        if (amount != null) top = optional(canvas, paint, "已记录金额", amount, top);
        if (people != null) top = optional(canvas, paint, "亲友姓名", people, top);
        drawText(canvas, paint, "每一份惦念，都值得被记住。", 180, top + 27, 15, BRAND, false, Paint.Align.CENTER);
        return image;
    }

    private static int extraHeight(StaticLayout layout) { return layout == null ? 0 : layout.getHeight() + 37; }

    private static StaticLayout paragraph(String text, int size) {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(INK);
        paint.setTextSize(size);
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, 292)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build();
    }

    private static int optional(Canvas canvas, Paint paint, String label, StaticLayout layout, int top) {
        drawText(canvas, paint, label, 34, top + 10, 11, MUTED, true, Paint.Align.LEFT);
        canvas.save();
        canvas.translate(34, top + 17);
        layout.draw(canvas);
        canvas.restore();
        return top + extraHeight(layout);
    }

    private static void metric(Canvas canvas, Paint paint, int value, String label, int x) {
        drawText(canvas, paint, String.valueOf(value), x, 166, 29, BRAND, true, Paint.Align.CENTER);
        drawText(canvas, paint, label, x, 191, 12, MUTED, false, Paint.Align.CENTER);
    }

    private static void divider(Canvas canvas, Paint paint, int y) {
        paint.setColor(LINE);
        paint.setStrokeWidth(1);
        canvas.drawLine(34, y, 326, y, paint);
    }

    private static void drawText(Canvas canvas, Paint paint, String text, int x, int y, int size, int color,
                                 boolean bold, Paint.Align align) {
        paint.setTextAlign(align);
        paint.setTextSize(size);
        paint.setColor(color);
        paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        canvas.drawText(text, x, y, paint);
    }
}
