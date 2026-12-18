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
}
