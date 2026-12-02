package com.manleo.niannian;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.util.AtomicFile;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

final class WidgetBackground {
    private static final int STORED_LONG_EDGE = 640;

    private WidgetBackground() { }

    static Bitmap load(Context context, int id) {
        try (FileInputStream input = fileFor(context, id).openRead()) {
            return BitmapFactory.decodeStream(input);
        } catch (IOException error) {
            return null;
        }
    }

    static Bitmap forWidget(Context context, int id, int widthDp, int heightDp) {
        Bitmap source = load(context, id);
        if (source == null) return null;
        float density = context.getResources().getDisplayMetrics().density;
        // Send a smaller copy of the entire photo to the launcher.
        int maxWidth = Math.max(1, Math.min(400, (int) (widthDp * density * 0.8f)));
        int maxHeight = Math.max(1, Math.min(180, (int) (heightDp * density * 0.8f)));
        int[] size = fitSize(source.getWidth(), source.getHeight(), maxWidth, maxHeight);
        Bitmap result = Bitmap.createScaledBitmap(source, size[0], size[1], true);
        if (result != source) source.recycle();
        return result;
    }

    static int[] fitSize(int width, int height, int maxWidth, int maxHeight) {
        float scale = Math.min(1, Math.min((float) maxWidth / width, (float) maxHeight / height));
        return new int[]{Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale))};
    }

    static void save(Context context, int id, Bitmap photo) throws IOException {
        AtomicFile file = fileFor(context, id);
        FileOutputStream output = null;
        try {
            output = file.startWrite();
            if (!photo.compress(Bitmap.CompressFormat.PNG, 100, output)) throw new IOException("Unable to save widget photo");
            file.finishWrite(output);
        } catch (IOException | RuntimeException error) {
            if (output != null) file.failWrite(output);
            throw error;
        }
    }

    static void remove(Context context, int id) {
        fileFor(context, id).delete();
    }

    private static AtomicFile fileFor(Context context, int id) {
        return new AtomicFile(new File(context.getFilesDir(), "birthday-widget-" + id + ".png"));
    }

    static Bitmap decode(Context context, Uri uri) throws IOException {
        Bitmap photo;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            photo = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(), uri),
                    (decoder, info, source) -> {
                        int width = info.getSize().getWidth();
                        int height = info.getSize().getHeight();
                        int[] size = fitSize(width, height, STORED_LONG_EDGE, STORED_LONG_EDGE);
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        decoder.setTargetSize(size[0], size[1]);
                    });
        } else {
            photo = decodeSampled(context, uri);
        }
        if (photo == null) throw new IOException("Unable to decode widget photo");
        return photo;
    }

    private static Bitmap decodeSampled(Context context, Uri uri) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        options.inSampleSize = 1;
        int longEdge = Math.max(options.outWidth, options.outHeight);
        while (longEdge / options.inSampleSize > STORED_LONG_EDGE) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(input, null, options);
        }
    }
}
