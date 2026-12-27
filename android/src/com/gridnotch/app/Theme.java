package com.gridnotch.app;

import android.content.Context;

/** The colour themes of the Windows app (Services/Themes.cs). */
final class Theme {
    static final String[] IDS = {"midnight", "graphite", "ocean", "forest", "rose", "light"};
    static final String[] NAMES = {"Midnight", "Graphite", "Ocean", "Forest", "Rose", "Light"};
    // bg, edge, fg, sub, faint, field, card, line, accent, onAccent, focus, rest
    private static final int[][] C = {
            {0x0A0A0B, 0x26262B, 0xF5F5F7, 0x9A9AA3, 0x55555C, 0x1C1C1F, 0x1A1A1D, 0x2C2C31, 0x7DD3FC, 0x0B0B0C, 0xFDBA74, 0x86EFAC},
            {0x1B1B1F, 0x34343A, 0xF2F2F5, 0xA3A3AD, 0x5F5F68, 0x28282E, 0x24242A, 0x3A3A42, 0xA5B4FC, 0x111114, 0xFDBA74, 0x86EFAC},
            {0x07131F, 0x1C3350, 0xEAF4FF, 0x8FA8C4, 0x4A6380, 0x10233A, 0x0E1F33, 0x1D3A5C, 0x38BDF8, 0x04121F, 0xFDBA74, 0x5EEAD4},
            {0x0B1410, 0x1F3A2B, 0xEEF7F0, 0x93AE9C, 0x4E6A57, 0x13261B, 0x112117, 0x21402C, 0x86EFAC, 0x06120B, 0xFCD34D, 0xA7F3D0},
            {0x160D12, 0x3A2230, 0xFFF1F6, 0xC29AAE, 0x6E4B5C, 0x26151D, 0x21131A, 0x42263A, 0xF9A8D4, 0x1A0710, 0xFDBA74, 0x86EFAC},
            {0xF6F6F8, 0xD4D4DA, 0x141417, 0x5C5C66, 0xA1A1AA, 0xEAEAEE, 0xFFFFFF, 0xD9D9DF, 0x2563EB, 0xFFFFFF, 0xEA580C, 0x16A34A},
    };

    static int colour(int theme, int i) { return 0xFF000000 | C[theme][i]; }

    static int current(Context c) {
        String id = Data.prefs(c).getString("theme", "midnight");
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
        return 0;
    }

    static void apply(Context c) {
        int t = current(c);
        Ui.BG = colour(t, 0); Ui.EDGE = colour(t, 1); Ui.FG = colour(t, 2); Ui.SUB = colour(t, 3);
        Ui.FAINT = colour(t, 4); Ui.FIELD = colour(t, 5); Ui.CARD = colour(t, 6); Ui.LINE = colour(t, 7);
        Ui.ACCENT = colour(t, 8); Ui.ONACCENT = colour(t, 9); Ui.FOCUS = colour(t, 10); Ui.REST = colour(t, 11);
    }

    /** The notch background, see-through by the chosen amount (0 to 70 %). */
    static int background(Context c) {
        int alpha = 255 - Data.prefs(c).getInt("transparency", 0) * 255 / 100;
        return (alpha << 24) | (Ui.BG & 0xFFFFFF);
    }
}
