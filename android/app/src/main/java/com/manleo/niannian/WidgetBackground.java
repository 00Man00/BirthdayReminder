package com.manleo.niannian;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.util.AtomicFile;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

final class WidgetBackground {
    private static final int STORED_LONG_EDGE = 640;
    final Bitmap photo;
    final WidgetStyle style;

    private WidgetBackground(Bitmap photo, WidgetStyle style) {
        this.photo = photo;
        this.style = style;
    }

    static WidgetBackground load(Context context, int id) {
        try (DataInputStream input = new DataInputStream(fileFor(context, id, ".background").openRead())) {
            WidgetStyle style = new WidgetStyle(
                    WidgetStyle.Tone.valueOf(input.readUTF()), input.readUnsignedByte(), input.readUnsignedByte());
            Bitmap photo = input.readBoolean() ? BitmapFactory.decodeStream(input) : null;
            return new WidgetBackground(photo, style);
        } catch (IOException | IllegalArgumentException error) {
            return new WidgetBackground(loadLegacyPhoto(context, id), WidgetStyle.DEFAULT);
        }
    }

    private static Bitmap loadLegacyPhoto(Context context, int id) {
        try (FileInputStream input = fileFor(context, id, ".png").openRead()) {
            return BitmapFactory.decodeStream(input);
        } catch (IOException error) {
            return null;
        }
    }

    static Bitmap renderPhoto(Context context, Bitmap source, BirthdayWidget.LayoutSize layout, int blur) {
        if (source == null) return null;
        float density = context.getResources().getDisplayMetrics().density;
        // Keep the whole photo and limit the size sent through RemoteViews.
        int maxWidth = Math.max(1, Math.min(400, (int) (layout.widthDp * density)));
        int maxHeight = Math.max(1, Math.min(240, (int) (layout.heightDp * density)));
        int[] size = fitSize(source.getWidth(), source.getHeight(), maxWidth, maxHeight);
        Bitmap scaled = Bitmap.createScaledBitmap(source, size[0], size[1], true);
        if (blur == 0) return scaled;
        Bitmap result = WidgetPhotoBlur.apply(scaled, blur);
        if (scaled != source) scaled.recycle();
        return result;
    }

    static int[] fitSize(int width, int height, int maxWidth, int maxHeight) {
        float scale = Math.min(1, Math.min((float) maxWidth / width, (float) maxHeight / height));
        return new int[]{Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale))};
    }

    static void save(Context context, int id, Bitmap photo, WidgetStyle style) throws IOException {
        AtomicFile file = fileFor(context, id, ".background");
        FileOutputStream output = null;
        try {
            output = file.startWrite();
            DataOutputStream data = new DataOutputStream(output);
            data.writeUTF(style.tone.name());
            data.writeByte(style.transparency);
            data.writeByte(style.blur);
            data.writeBoolean(photo != null);
            if (photo != null && !photo.compress(Bitmap.CompressFormat.PNG, 100, data)) {
                throw new IOException("Unable to save widget photo");
            }
            file.finishWrite(output);
            fileFor(context, id, ".png").delete();
        } catch (IOException | RuntimeException error) {
            if (output != null) file.failWrite(output);
            throw error;
        }
    }

    static void remove(Context context, int id) {
        fileFor(context, id, ".background").delete();
        fileFor(context, id, ".png").delete();
    }

    private static AtomicFile fileFor(Context context, int id, String extension) {
        return new AtomicFile(new File(context.getFilesDir(), "birthday-widget-" + id + extension));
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
