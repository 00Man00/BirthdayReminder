package com.manleo.niannian;

final class WidgetStyle {
    enum Tone {
        CREAM("奶油白", 0xfff7eee5, 0xff412d29, 0xff74544a, R.drawable.widget_caption_light),
        MIST("雾蓝", 0xffe3edf1, 0xff243942, 0xff45606c, R.drawable.widget_caption_light),
        GRAPHITE("石墨灰", 0xff30343b, 0xfffaf6f2, 0xffe2dcd7, R.drawable.widget_caption_dark);

        final String label;
        final int surface;
        final int foreground;
        final int secondary;
        final int caption;

        Tone(String label, int surface, int foreground, int secondary, int caption) {
            this.label = label;
            this.surface = surface;
            this.foreground = foreground;
            this.secondary = secondary;
            this.caption = caption;
        }
    }

    static final WidgetStyle DEFAULT = new WidgetStyle(Tone.CREAM, 0, 0);
    final Tone tone;
    final int transparency;
    final int blur;

    WidgetStyle(Tone tone, int transparency, int blur) {
        this.tone = tone;
        this.transparency = percent(transparency);
        this.blur = percent(blur);
    }

    int imageAlpha() {
        return Math.round(255 * (100 - transparency) / 100f);
    }

    private static int percent(int value) {
        return Math.max(0, Math.min(100, value));
    }
}
