package com.manleo.niannian;

import android.graphics.Bitmap;

final class WidgetPhotoBlur {
    private WidgetPhotoBlur() { }

    static Bitmap apply(Bitmap source, int amount) {
        int width = source.getWidth();
        int height = source.getHeight();
        int radius = Math.max(1, Math.round(Math.max(width, height) * amount / 1300f));
        int[] pixels = new int[width * height];
        source.getPixels(pixels, 0, width, 0, 0, width, height);
        blurPixels(pixels, width, height, radius);
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
    }

    static void blurPixels(int[] pixels, int width, int height, int radius) {
        int[] buffer = new int[pixels.length];
        // Blur premultiplied colors to keep transparent PNG edges free of dark fringes.
        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];
            int alpha = pixel >>> 24;
            pixels[index] = argb(alpha, red(pixel) * alpha / 255, green(pixel) * alpha / 255, blue(pixel) * alpha / 255);
        }
        for (int pass = 0; pass < 2; pass++) {
            for (int y = 0; y < height; y++) blurLine(pixels, buffer, y * width, 1, width, radius);
            for (int x = 0; x < width; x++) blurLine(buffer, pixels, x, width, height, radius);
        }
        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];
            int alpha = pixel >>> 24;
            if (alpha > 0) {
                pixels[index] = argb(alpha, red(pixel) * 255 / alpha, green(pixel) * 255 / alpha, blue(pixel) * 255 / alpha);
            }
        }
    }

    private static void blurLine(int[] input, int[] output, int start, int stride, int length, int radius) {
        int alpha = 0;
        int red = 0;
        int green = 0;
        int blue = 0;
        int left = 0;
        int right = 0;
        for (int index = 0; index < length; index++) {
            int end = Math.min(length, index + radius + 1);
            while (right < end) {
                int pixel = input[start + right * stride];
                alpha += pixel >>> 24;
                red += red(pixel);
                green += green(pixel);
                blue += blue(pixel);
                right++;
            }
            int count = right - left;
            output[start + index * stride] = argb(alpha / count, red / count, green / count, blue / count);
            if (index >= radius) {
                int pixel = input[start + left * stride];
                alpha -= pixel >>> 24;
                red -= red(pixel);
                green -= green(pixel);
                blue -= blue(pixel);
                left++;
            }
        }
    }

    private static int red(int pixel) { return (pixel >>> 16) & 255; }
    private static int green(int pixel) { return (pixel >>> 8) & 255; }
    private static int blue(int pixel) { return pixel & 255; }

    private static int argb(int alpha, int red, int green, int blue) {
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }
}
