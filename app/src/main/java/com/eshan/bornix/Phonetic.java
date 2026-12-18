package com.eshan.bornix;

import java.util.HashMap;
import java.util.Map;

/** Original Avro-style Bangla phonetic transliterator written for Bornix. */
public final class Phonetic {
    private static final Map<String,String> WORDS = new HashMap<>();
    private static final Map<String,String> CONS = new HashMap<>();
    private static final Map<String,String> VOWEL = new HashMap<>();      // independent
    private static final Map<String,String> SIGN = new HashMap<>();       // dependent
    static {
        String[][] w = {
            {"ami","আমি"},{"tumi","তুমি"},{"apni","আপনি"},{"kemon","কেমন"},{"acho","আছো"},
            {"achen","আছেন"},{"bhalo","ভালো"},{"valo","ভালো"},{"dhonnobad","ধন্যবাদ"},
            {"bangla","বাংলা"},{"bangladesh","বাংলাদেশ"},{"ki","কি"},{"keno","কেন"},
            {"kothay","কোথায়"},{"ekhon","এখন"},{"ajke","আজকে"},{"kalke","কালকে"},
            {"manush","মানুষ"},{"bhai","ভাই"},{"bondhu","বন্ধু"},{"basa","বাসা"},
            {"bari","বাড়ি"},{"khabo","খাবো"},{"jabo","যাবো"},{"korbo","করবো"},
            {"hobe","হবে"},{"ache","আছে"},{"nai","নাই"},{"na","না"},{"ha","হ্যাঁ"},
            {"boss","বস"},{"eshan","ইশান"},{"allah","আল্লাহ"},{"inshallah","ইনশাআল্লাহ"},
            {"assalamu","আসসালামু"},{"alaikum","আলাইকুম"},{"shokal","সকাল"},{"rat","রাত"},
            {"din","দিন"},{"somoy","সময়"},{"kaj","কাজ"},{"taka","টাকা"},{"phone","ফোন"}
        };
        for (String[] p : w) WORDS.put(p[0], p[1]);

        String[][] c = {
            {"kkh","ক্ষ"},{"khy","ক্ষ"},{"ng","ং"},{"nk","ঙ্ক"},{"ngg","ঙ্গ"},
            {"chh","ছ"},{"ch","চ"},{"jh","ঝ"},{"kh","খ"},{"gh","ঘ"},{"th","থ"},
            {"dh","ধ"},{"ph","ফ"},{"bh","ভ"},{"sh","শ"},{"Sh","ষ"},{"Th","ঠ"},
            {"Dh","ঢ"},{"Rh","ঢ়"},{"NG","ঞ"},{"Ng","ঙ"},
            {"k","ক"},{"g","গ"},{"c","চ"},{"j","জ"},{"T","ট"},{"D","ড"},{"N","ণ"},
            {"t","ত"},{"d","দ"},{"n","ন"},{"p","প"},{"f","ফ"},{"b","ব"},{"v","ভ"},
            {"m","ম"},{"z","য"},{"y","য়"},{"r","র"},{"l","ল"},{"s","স"},{"h","হ"},
            {"R","ড়"},{"Y","য়"},{"x","ক্স"},{"q","ক"}
        };
        for (String[] p : c) CONS.put(p[0], p[1]);

        String[][] v = {
            {"aa","আ"},{"ee","ঈ"},{"oo","ঊ"},{"oi","ঐ"},{"ou","ঔ"},{"ri","ঋ"},
            {"a","অ"},{"i","ই"},{"u","উ"},{"e","এ"},{"o","ও"}
        };
        for (String[] p : v) VOWEL.put(p[0], p[1]);

        String[][] s = {
            {"aa","া"},{"ee","ী"},{"oo","ূ"},{"oi","ৈ"},{"ou","ৌ"},{"ri","ৃ"},
            {"a","",""},{"i","ি"},{"u","ু"},{"e","ে"},{"o","ো"}
        };
        for (String[] p : s) if (p.length > 1) SIGN.put(p[0], p[1]);
        SIGN.put("a", "া"); // consonant + a -> া (ka -> কা); inherent handled by 'o'/none
    }

    public static String convert(String in) {
        if (in == null || in.isEmpty()) return "";
        String lower = in.toLowerCase();
        if (WORDS.containsKey(lower)) return WORDS.get(lower);
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < in.length()) {
            String cons = match(CONS, in, i);
            if (cons != null) {
                int j = i + cons.length();
                String vow = match(VOWEL, in, j);
                out.append(CONS.get(cons));
                if (vow != null) {
                    // 'o' after consonant is usually inherent (kemon -> কেমন handled by dictionary;
                    // bhalo etc. too). Use ো only at word end after single consonant handled by dict.
                    if (!vow.equals("o")) out.append(SIGN.get(vow));
                    i = j + vow.length();
                } else {
                    // consonant cluster: add virama if another consonant follows
                    if (j < in.length() && match(CONS, in, j) != null) out.append("্");
                    i = j;
                }
                continue;
            }
            String vow = match(VOWEL, in, i);
            if (vow != null) { out.append(VOWEL.get(vow)); i += vow.length(); continue; }
            char ch = in.charAt(i);
            if (ch >= '0' && ch <= '9') out.append("০১২৩৪৫৬৭৮৯".charAt(ch - '0'));
            else out.append(ch);
            i++;
        }
        return out.toString();
    }

    private static String match(Map<String,String> map, String in, int i) {
        for (int len = Math.min(3, in.length() - i); len >= 1; len--) {
            String sub = in.substring(i, i + len);
            if (map.containsKey(sub)) return sub;
        }
        return null;
    }
}
