package com.jingping.clean;

import android.content.Context;

/** 双主题配色表，与 res/values/styles.xml 中的属性值保持一致 */
public final class Palette {

    public final int bg, card, card2, line, text, muted, subtle, footer;
    public final int accent, onAccent, danger, input;

    private Palette(int bg, int card, int card2, int line, int text, int muted,
                    int subtle, int footer, int accent, int onAccent, int danger, int input) {
        this.bg = bg; this.card = card; this.card2 = card2; this.line = line;
        this.text = text; this.muted = muted; this.subtle = subtle; this.footer = footer;
        this.accent = accent; this.onAccent = onAccent; this.danger = danger; this.input = input;
    }

    public static final Palette DARK = new Palette(
            0xFF0A0D13, 0xFF141A24, 0xFF1B2331, 0xFF212B3A,
            0xFFF2F6FF, 0xFF8A94A6, 0xFF5A6577, 0xFF4E5869,
            0xFF22E5A0, 0xFF04231A, 0xFFFF5D6C, 0xFF101620);

    public static final Palette LIGHT = new Palette(
            0xFFF4F6FA, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFE6EBF2,
            0xFF101720, 0xFF6B7789, 0xFF96A0B0, 0xFFA7B0BE,
            0xFF0BAE79, 0xFFFFFFFF, 0xFFE23D4E, 0xFFF7F9FC);

    public static Palette of(Context c) {
        return Prefs.dark(c) ? DARK : LIGHT;
    }
}