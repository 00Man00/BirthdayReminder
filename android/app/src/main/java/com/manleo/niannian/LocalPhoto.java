package com.manleo.niannian;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;

import java.io.IOException;
import java.io.InputStream;

final class LocalPhoto {
    private LocalPhoto() { }

    static int[] fitSize(int width, int height, int maxWidth, int maxHeight) {
        float scale = Math.min(1, Math.min((float) maxWidth / width, (float) maxHeight / height));
        return new int[]{Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale))};
    }

    static Bitmap decode(Context context, Uri uri, int longEdge) throws IOException {
        Bitmap photo;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            photo = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(), uri),
                    (decoder, info, source) -> {
                        int[] size = fitSize(info.getSize().getWidth(), info.getSize().getHeight(), longEdge, longEdge);
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        decoder.setTargetSize(size[0], size[1]);
                    });
        } else {
            photo = decodeSampled(context, uri, longEdge);
        }
        if (photo == null) throw new IOException("无法读取这张照片");
        return photo;
    }

    private static Bitmap decodeSampled(Context context, Uri uri, int limit) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        options.inSampleSize = 1;
        int longEdge = Math.max(options.outWidth, options.outHeight);
        while (longEdge / options.inSampleSize > limit) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(input, null, options);
        }
    }
}
