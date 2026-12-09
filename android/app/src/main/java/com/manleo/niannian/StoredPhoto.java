package com.manleo.niannian;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

enum StoredPhoto {
    FULL(640, 192 * 1024),
    AVATAR(320, 80 * 1024);

    private final int longEdge;
    private final int maxBytes;

    StoredPhoto(int longEdge, int maxBytes) {
        this.longEdge = longEdge;
        this.maxBytes = maxBytes;
    }

    @SuppressWarnings("deprecation")
    static void openPicker(Activity activity, int request) {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                activity.startActivityForResult(new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"), request);
                return;
            } catch (ActivityNotFoundException ignored) { }
        }
        activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), request);
    }

    byte[] read(Context context, Uri uri) throws IOException {
        Bitmap photo = LocalPhoto.decode(context, uri, longEdge);
        if (Math.max(photo.getWidth(), photo.getHeight()) > longEdge) {
            int[] size = LocalPhoto.fitSize(photo.getWidth(), photo.getHeight(), longEdge, longEdge);
            Bitmap scaled = Bitmap.createScaledBitmap(photo, size[0], size[1], true);
            photo.recycle();
            photo = scaled;
        }
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            for (int quality = 88; quality >= 40; quality -= 12) {
                output.reset();
                if (photo.compress(Bitmap.CompressFormat.JPEG, quality, output) && output.size() <= maxBytes) {
                    return output.toByteArray();
                }
            }
            throw new IOException("无法将这张照片缩小到可保存的大小");
        } finally {
            photo.recycle();
        }
    }

    static Bitmap preview(byte[] bytes, boolean thumbnail) {
        if (bytes == null) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = thumbnail ? 4 : 1;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    }

    byte[] fromBackup(String value) {
        if (value.length() > ((maxBytes + 2) / 3) * 4) {
            throw new IllegalArgumentException("备份中有过大的图片");
        }
        byte[] bytes = Base64.decode(value, Base64.NO_WRAP);
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if (bytes.length > maxBytes || !"image/jpeg".equals(bounds.outMimeType)
                || bounds.outWidth < 1 || bounds.outHeight < 1
                || Math.max(bounds.outWidth, bounds.outHeight) > longEdge) {
            throw new IllegalArgumentException("备份中的图片无效");
        }
        return bytes;
    }
}
