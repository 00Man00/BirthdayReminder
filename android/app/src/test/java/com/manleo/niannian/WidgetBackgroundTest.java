package com.manleo.niannian;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;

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
}
