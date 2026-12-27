package com.tokyonight.hud.live;

import java.util.ArrayList;

/**
 * The keyboard's emoji panel data: eight tabs (recent, faces, gestures, hearts and marks, animals, food and drink, places, things), each a list of emoji
 * built from code points so the source has no emoji characters in it (the compiler's encoding can't matter). Recent ones are kept by the keyboard
 * (pref kbEmoji, the last 24). Plain arithmetic, no Android classes (tested).
 */
final class Emoji {
    private Emoji() { }

    static final String[] TAB = {"🕘", "😀", "👍", "❤", "🐶", "🍕", "🚗", "💡"};   // the tabs' icons

    static String cp(int c) { return new String(Character.toChars(c)); }

    static void range(ArrayList<String> L, int a, int b) { for (int c = a; c <= b; c++) L.add(cp(c)); }

    static void list(ArrayList<String> L, int... cs) { for (int c : cs) L.add(cp(c)); }

    static ArrayList<String> faces() {
        ArrayList<String> L = new ArrayList<String>();
        range(L, 0x1F600, 0x1F644); range(L, 0x1F910, 0x1F917); range(L, 0x1F920, 0x1F92F);
        return L;
    }

    static ArrayList<String> gestures() {
        ArrayList<String> L = new ArrayList<String>();
        range(L, 0x1F44B, 0x1F450); range(L, 0x1F64B, 0x1F64F); range(L, 0x1F918, 0x1F91F); list(L, 0x1F4AA, 0x270A, 0x270B, 0x270C, 0x1F590, 0x1F596, 0x1F9E0, 0x1F440);
        return L;
    }

    static ArrayList<String> hearts() {
        ArrayList<String> L = new ArrayList<String>();
        list(L, 0x2764);
        range(L, 0x1F493, 0x1F49F);
        list(L, 0x1F5A4, 0x1F90D, 0x1F90E, 0x1F9E1, 0x2728, 0x1F525, 0x1F4A5, 0x1F4AF, 0x2705, 0x274C, 0x2757, 0x2753, 0x26A1, 0x1F389, 0x1F38A, 0x1F381, 0x1F31F, 0x2B50, 0x1F308);
        return L;
    }

    static ArrayList<String> animals() {
        ArrayList<String> L = new ArrayList<String>();
        range(L, 0x1F400, 0x1F43F); range(L, 0x1F980, 0x1F98F);
        return L;
    }

    static ArrayList<String> food() {
        ArrayList<String> L = new ArrayList<String>();
        range(L, 0x1F345, 0x1F37F); range(L, 0x1F950, 0x1F96B); list(L, 0x1F32D, 0x1F32E, 0x1F32F, 0x1F9C0, 0x2615, 0x1F9C1);
        return L;
    }

    static ArrayList<String> places() {
        ArrayList<String> L = new ArrayList<String>();
        range(L, 0x1F680, 0x1F6A4); range(L, 0x1F3E0, 0x1F3F0); range(L, 0x1F30D, 0x1F30F); range(L, 0x1F3D4, 0x1F3DF);
        return L;
    }

    static ArrayList<String> things() {
        ArrayList<String> L = new ArrayList<String>();
        list(L, 0x1F4A1, 0x1F4BB, 0x1F4BD, 0x1F4F1, 0x1F4F7, 0x1F4DA, 0x1F4DD, 0x1F4E6, 0x1F527, 0x1F528, 0x1F512, 0x1F511, 0x1F3A7, 0x1F3B5, 0x1F3AE, 0x1F3B2, 0x1F3AC, 0x1F4B0, 0x1F4B3, 0x1F4C5, 0x1F4CE, 0x1F4CC,
                0x1F50B, 0x1F50D, 0x1F3A8, 0x1F3B8, 0x1F3B9, 0x23F0, 0x1F4A4);
        return L;
    }

    /** the lists for tabs 1 to 7 (tab 0 is the recent ones, which the keyboard keeps) */
    static ArrayList<String> tab(int i) {
        switch (i) {
            case 1: return faces();
            case 2: return gestures();
            case 3: return hearts();
            case 4: return animals();
            case 5: return food();
            case 6: return places();
            case 7: return things();
            default: return new ArrayList<String>();
        }
    }

    /** a list of recent emoji with one more at the front (no repeat), at most max */
    static ArrayList<String> recent(ArrayList<String> old, String e, int max) {
        ArrayList<String> L = new ArrayList<String>(old);
        L.remove(e); L.add(0, e);
        while (L.size() > max) L.remove(L.size() - 1);
        return L;
    }
}
