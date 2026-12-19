package com.eshan.bornix;

import android.graphics.Color;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Bornix theme presets — original color arrangements.
 * Each preset carries background / key / function-key / foreground colors,
 * an optional per-key color palette (keys cycle through it), and optional
 * gradient background colors. "glass" uses translucent keys.
 */
public final class Themes {
    private Themes() {}

    public static final class Theme {
        public final String id;
        public final String name;      // Bangla + English display name
        public final int bg;
        public final int keyBg;
        public final int fnBg;
        public final int fg;
        public final int[] palette;    // null = uniform keys
        public final int[] gradient;   // null = solid bg
        public final boolean glass;    // translucent keys
        public final boolean light;    // light background (dark text)

        Theme(String id, String name, int bg, int keyBg, int fnBg, int fg,
              int[] palette, int[] gradient, boolean glass, boolean light) {
            this.id = id; this.name = name; this.bg = bg; this.keyBg = keyBg;
            this.fnBg = fnBg; this.fg = fg; this.palette = palette;
            this.gradient = gradient; this.glass = glass; this.light = light;
        }
    }

    private static Theme t(String id, String name, int bg, int keyBg, int fnBg, int fg) {
        return new Theme(id, name, bg, keyBg, fnBg, fg, null, null, false, isLight(bg));
    }
    private static Theme tp(String id, String name, int bg, int keyBg, int fnBg, int fg, int... palette) {
        return new Theme(id, name, bg, keyBg, fnBg, fg, palette, null, false, isLight(bg));
    }
    private static Theme tg(String id, String name, int keyBg, int fnBg, int fg, int... gradient) {
        return new Theme(id, name, gradient[0], keyBg, fnBg, fg, null, gradient, false, isLight(gradient[0]));
    }
    private static Theme tgp(String id, String name, int keyBg, int fnBg, int fg, int[] gradient, int... palette) {
        return new Theme(id, name, gradient[0], keyBg, fnBg, fg, palette, gradient, false, isLight(gradient[0]));
    }

    public static boolean isLight(int color) {
        double lum = (0.299 * Color.red(color) + 0.587 * Color.green(color)
                + 0.114 * Color.blue(color)) / 255.0;
        return lum > 0.6;
    }

    /** Readable text color on top of {@code face}. */
    public static int textOn(int face) {
        return isLight(face) ? 0xFF17191F : 0xFFFFFFFF;
    }

    /** Same color with a new alpha (0-255). */
    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private static final List<Theme> ALL = new ArrayList<>();
    static {
        // Original Bornix colorful: yellow, blue, black, white, red on near-black.
        ALL.add(tp("colorful", "রঙিন Colorful", 0xFF050607, 0xFF23262E, 0xFF1C1E24, 0xFFEAE6E1,
                0xFFF2C230, 0xFF2A6FDB, 0xFF1C1E24, 0xFFF5F1E8, 0xFFD93A2B));
        ALL.add(t("dark", "ডার্ক Dark", 0xFF0B0C0F, 0xFF23262E, 0xFF171A21, 0xFFEAE6E1));
        ALL.add(t("amoled", "অ্যামোলেড AMOLED", 0xFF000000, 0xFF0E0F12, 0xFF000000, 0xFFEAE6E1));
        ALL.add(t("light", "লাইট Light", 0xFFF2EFE9, 0xFFFFFFFF, 0xFFE3DED2, 0xFF17191F));
        ALL.add(tgp("neon", "নিয়ন Neon", 0xFF101820, 0xFF0A0F16, 0xFFD8FFF4,
                new int[]{0xFF050A14, 0xFF0A1428},
                0xFF00E5FF, 0xFFFF2E9A, 0xFF7C4DFF, 0xFF00FF9D, 0xFFFFEA00));
        ALL.add(tp("rgb", "আরজিবি RGB", 0xFF0A0A0C, 0xFF1A1A20, 0xFF121216, 0xFFFFFFFF,
                0xFFFF1744, 0xFFFF9100, 0xFFFFEA00, 0xFF00E676, 0xFF00B0FF, 0xFF651FFF));
        ALL.add(t("carbon", "কার্বন Carbon", 0xFF141518, 0xFF232529, 0xFF1A1B1F, 0xFFE8E8EA));
        ALL.add(new Theme("glass", "গ্লাস Glass", 0xFF1B2430, 0x66FFFFFF, 0x40FFFFFF,
                0xFFFFFFFF, null, new int[]{0xFF2C3E55, 0xFF141C28}, true, false));
        ALL.add(tg("sunset", "সূর্যাস্ত Sunset", 0x66FFFFFF, 0x4D000000, 0xFFFFFFFF,
                0xFFFF7E5F, 0xFFFEB47B));
        ALL.add(tg("ocean", "সাগর Ocean", 0x4DFFFFFF, 0x3300334D, 0xFFFFFFFF,
                0xFF0F4C81, 0xFF00A8CC));
        ALL.add(tg("forest", "বন Forest", 0xFF22382A, 0xFF16241B, 0xFFE9F5EC,
                0xFF0E2418, 0xFF1E4630));
        ALL.add(tg("rose", "গোলাপ Rose", 0xFFFFFFFF, 0xFFF6D7DE, 0xFF4A1622,
                0xFFF9E3E8, 0xFFF3C6D3));
        ALL.add(tg("royal", "রাজকীয় Royal", 0xFF2A1B4A, 0xFF1C1135, 0xFFF3E9FF,
                0xFF160A2E, 0xFF3B1D6E));
        ALL.add(t("gold", "সোনালি Gold", 0xFF141005, 0xFF2A2008, 0xFF1C1504, 0xFFFFE9A8));
        ALL.add(tgp("lava", "লাভা Lava", 0xFF2B0D05, 0xFF1A0703, 0xFFFFE3D6,
                new int[]{0xFF1A0500, 0xFF3D0E02},
                0xFFFF5722, 0xFFFF9800, 0xFFD84315, 0xFFFFC107, 0xFF212121));
        ALL.add(tg("aqua", "আকোয়া Aqua", 0xFFFFFFFF, 0xFFCDEFF2, 0xFF06333A,
                0xFFD9F7FA, 0xFFA8E6EC));
        ALL.add(tg("violet", "বেগুনি Violet", 0xFF33204F, 0xFF241538, 0xFFF1E8FF,
                0xFF1E1033, 0xFF4A2A7A));
        ALL.add(t("mint", "পুদিনা Mint", 0xFFE4F5EC, 0xFFFFFFFF, 0xFFCDEBDA, 0xFF0E2E1F));
        ALL.add(tg("peach", "পিচ Peach", 0xFFFFFFFF, 0xFFFBDCC4, 0xFF4A2A14,
                0xFFFFE8D6, 0xFFFFCFA8));
        ALL.add(t("mono", "মনো Mono", 0xFF101010, 0xFF2A2A2A, 0xFF1A1A1A, 0xFFF5F5F5));
        ALL.add(tp("redblack", "লাল-কালো Red Black", 0xFF0A0505, 0xFF1E0B0B, 0xFF140707, 0xFFFFE8E8,
                0xFFD32F2F, 0xFF212121, 0xFF8E1414, 0xFF2E2E2E));
        ALL.add(tgp("bluepink", "নীল-গোলাপি Blue Pink", 0x66FFFFFF, 0x40000000, 0xFFFFFFFF,
                new int[]{0xFF2A6FDB, 0xFFFF5E9C},
                0xFF2A6FDB, 0xFFFF5E9C, 0xFF7C4DFF, 0xFFFFFFFF));
        ALL.add(tg("emerald", "পান্না Emerald", 0xFF0C3527, 0xFF07241B, 0xFFDFF7EC,
                0xFF041F16, 0xFF0E4A35));
        ALL.add(t("sand", "বালু Sand", 0xFFF3EAD8, 0xFFFFFBF2, 0xFFE8DCC2, 0xFF3A2E18));
        ALL.add(tg("midnight", "মধ্যরাত Midnight", 0xFF161E33, 0xFF0E1424, 0xFFDCE6FF,
                0xFF050A18, 0xFF14204A));
        ALL.add(tgp("candy", "ক্যান্ডি Candy", 0xFFFFFFFF, 0xFFF6D7F0, 0xFF4A1440,
                new int[]{0xFFFFE3F3, 0xFFDFF3FF},
                0xFFFF8FC7, 0xFF8FD8FF, 0xFFFFE28F, 0xFFB5F2C0, 0xFFD3B5FF));
    }

    public static List<Theme> all() { return Collections.unmodifiableList(ALL); }

    /** Look up by id; unknown ids fall back to colorful. */
    public static Theme get(String id) {
        if (id != null) for (Theme th : ALL) if (th.id.equals(id)) return th;
        return ALL.get(0);
    }
}
