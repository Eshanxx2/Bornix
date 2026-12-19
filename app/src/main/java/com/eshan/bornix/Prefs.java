package com.eshan.bornix;
import android.content.Context;
import android.content.SharedPreferences;
public final class Prefs {
    public static SharedPreferences get(Context c){ return c.getSharedPreferences("bornix", Context.MODE_PRIVATE); }
    public static boolean dark(Context c){ return get(c).getBoolean("dark", true); }
    public static boolean haptics(Context c){ return get(c).getBoolean("haptics", true); }
    public static boolean popup(Context c){ return get(c).getBoolean("popup", true); }
    public static int accent(Context c){ return get(c).getInt("accent", 0xFFE2B438); }
    public static float heightScale(Context c){ return get(c).getFloat("height", 1.0f); }
    public static String banglaMode(Context c){ return get(c).getString("banglaMode", "phonetic"); }
    /** Active layout: en | avro | probhat | jatiyo | bornokrom | arabic */
    public static String layout(Context c){ return get(c).getString("layout", "avro"); }
    /** Keyboard theme id — see Themes for the full preset list. */
    public static String theme(Context c){ return get(c).getString("theme", "colorful"); }
    public static boolean autoCap(Context c){ return get(c).getBoolean("autoCap", false); }
    public static boolean keySound(Context c){ return get(c).getBoolean("keySound", false); }
    public static boolean numberRow(Context c){ return get(c).getBoolean("numberRow", false); }

    // ---- Shared contract (settings UI + IME agree on these keys) ----
    public static boolean snowfall(Context c){ return get(c).getBoolean("snowfall", false); }
    /** off | left | right */
    public static String oneHand(Context c){ String v = get(c).getString("oneHand", "off"); return v == null ? "off" : v; }
    public static float fontScale(Context c){ float v = get(c).getFloat("fontScale", 1.0f); return v <= 0 ? 1.0f : Math.max(0.7f, Math.min(1.6f, v)); }
    /** 0 standard, 1 spacebar, 2 delete, 3 return */
    public static int soundType(Context c){ return get(c).getInt("soundType", 0); }
    public static float soundVolume(Context c){ return Math.max(0f, Math.min(1f, get(c).getFloat("soundVolume", 0.4f))); }
    public static boolean doubleSpaceDari(Context c){ return get(c).getBoolean("doubleSpaceDari", true); }
    public static String photoThemeUri(Context c){ String v = get(c).getString("photoThemeUri", ""); return v == null ? "" : v; }
    public static float photoDim(Context c){ return Math.max(0f, Math.min(0.95f, get(c).getFloat("photoDim", 0.55f))); }
    public static String geminiKey(Context c){ String v = get(c).getString("geminiKey", ""); return v == null ? "" : v; }
    /** Newline-separated custom quick messages. */
    public static String quickMessages(Context c){ String v = get(c).getString("quickMessages", ""); return v == null ? "" : v; }
}
