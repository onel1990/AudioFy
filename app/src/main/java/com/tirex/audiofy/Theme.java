package com.tirex.audiofy;

import android.content.Context;
import android.content.res.Configuration;

/**
 * YouTube Music style palette: near-black surfaces, white type, red accent.
 * Two schemes (dark is the default), no wallpaper dependency.
 */
public final class Theme {

    public static final class Scheme {
        public boolean dark;
        public int bg;            // page background
        public int bgElevated;    // mini player / cards / sheets
        public int bgChip;        // inactive filter chip
        public int bgChipSel;     // active filter chip
        public int chipSelText;   // text on the active chip
        public int textPrimary;
        public int textSecondary;
        public int divider;
        public int accent;        // #FF0000
        public int onAccent;
        public int track;         // inactive slider track
        public int thumb;
        public int ripple;
        public int artwork;       // placeholder artwork fill
        public int artworkIcon;   // placeholder artwork glyph
    }

    private Theme() {}

    public static boolean systemIsDark(Context c) {
        int mask = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mask == Configuration.UI_MODE_NIGHT_YES;
    }

    public static Scheme dark() {
        Scheme s = new Scheme();
        s.dark = true;
        s.bg = 0xFF0F0F0F;
        s.bgElevated = 0xFF212121;
        s.bgChip = 0xFF272727;
        s.bgChipSel = 0xFFF1F1F1;
        s.chipSelText = 0xFF0F0F0F;
        s.textPrimary = 0xFFFFFFFF;
        s.textSecondary = 0xFFAAAAAA;
        s.divider = 0xFF272727;
        s.accent = 0xFFFF0000;
        s.onAccent = 0xFFFFFFFF;
        s.track = 0xFF3F3F3F;
        s.thumb = 0xFFFFFFFF;
        s.ripple = 0x33FFFFFF;
        s.artwork = 0xFF2B2B2B;
        s.artworkIcon = 0xFF7A7A7A;
        return s;
    }

    public static Scheme light() {
        Scheme s = new Scheme();
        s.dark = false;
        s.bg = 0xFFFFFFFF;
        s.bgElevated = 0xFFF1F1F1;
        s.bgChip = 0xFFF2F2F2;
        s.bgChipSel = 0xFF0F0F0F;
        s.chipSelText = 0xFFFFFFFF;
        s.textPrimary = 0xFF0F0F0F;
        s.textSecondary = 0xFF606060;
        s.divider = 0xFFE5E5E5;
        s.accent = 0xFFFF0000;
        s.onAccent = 0xFFFFFFFF;
        s.track = 0xFFD3D3D3;
        s.thumb = 0xFF0F0F0F;
        s.ripple = 0x22000000;
        s.artwork = 0xFFE4E4E4;
        s.artworkIcon = 0xFF9A9A9A;
        return s;
    }
}
