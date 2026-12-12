package androidx.core.util;

/** The two checks of AndroidX Core's Preconditions that AndroidX Autofill's inline-suggestion styles call (the keyboard's autofill strip); TN-HUD ships no other AndroidX Core. */
public final class Preconditions {
    private Preconditions() { }

    public static <T> T checkNotNull(T reference, Object errorMessage) {
        if (reference == null) throw new NullPointerException(String.valueOf(errorMessage));
        return reference;
    }

    public static int checkArgumentInRange(int value, int lower, int upper, String valueName) {
        if (value < lower) throw new IllegalArgumentException(valueName + " is out of range of [" + lower + ", " + upper + "] (too low)");
        if (value > upper) throw new IllegalArgumentException(valueName + " is out of range of [" + lower + ", " + upper + "] (too high)");
        return value;
    }
}
