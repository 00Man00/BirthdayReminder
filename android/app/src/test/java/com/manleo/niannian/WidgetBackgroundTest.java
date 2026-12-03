package com.manleo.niannian;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class WidgetBackgroundTest {
    @Test
    public void fitsEntirePortraitIntoWideWidget() {
        assertArrayEquals(new int[]{60, 120}, WidgetBackground.fitSize(300, 600, 300, 120));
    }

    @Test
    public void fitsEntireLandscapeIntoTallWidget() {
        assertArrayEquals(new int[]{120, 30}, WidgetBackground.fitSize(800, 200, 120, 300));
    }

    @Test
    public void keepsSmallSourceAndNeverRoundsALongSideToZero() {
        assertArrayEquals(new int[]{32, 24}, WidgetBackground.fitSize(32, 24, 300, 120));
        assertArrayEquals(new int[]{1, 120}, WidgetBackground.fitSize(1, 640, 300, 120));
    }

    @Test
    public void transparencyCoversFullyVisibleAndFullyHidden() {
        assertEquals(255, WidgetStyle.DEFAULT.imageAlpha());
        assertEquals(128, new WidgetStyle(WidgetStyle.Tone.MIST, 50, 0).imageAlpha());
        assertEquals(0, new WidgetStyle(WidgetStyle.Tone.GRAPHITE, 100, 0).imageAlpha());
    }

    @Test
    public void blurSoftensAnEdgeWithoutDarkeningOpaqueUniformAreas() {
        int[] pixels = {0xff000000, 0xff000000, 0xff000000, 0xffffffff, 0xffffffff, 0xffffffff};
        WidgetPhotoBlur.blurPixels(pixels, 6, 1, 1);
        assertEquals(0xff000000, pixels[0]);
        assertEquals(0xffffffff, pixels[5]);
        assertTrue((pixels[2] & 255) > 0 && (pixels[3] & 255) < 255);
    }

    @Test
    public void blurDoesNotPullDarkColorFromTransparentPixels() {
        int[] pixels = {0, 0xffff0000, 0};
        WidgetPhotoBlur.blurPixels(pixels, 3, 1, 1);
        for (int pixel : pixels) {
            assertEquals(0xff0000, pixel & 0xffffff);
            assertTrue((pixel >>> 24) > 0 && (pixel >>> 24) < 255);
        }
    }
}
