package com.tokyonight.hud.live;

import java.util.ArrayList;

/**
 * Number-nerd clock: what is special about the time read as a number (14:09 is 1409, 01:10 is 110 and "0110"):
 * prime, a palindrome, a Fibonacci number, a perfect square or cube, a power of two, a repdigit (11:11), a straight
 * (12:34), pi (03:14) and 13:37.
 * The clock tile glitches for a moment at the start of such a minute and names it; its detail face says why.
 * All of it is worked out on the phone.
 */
final class Nerd {
    private Nerd() { }

    /** the properties of the minute h:m, most interesting first; empty when it is an ordinary number */
    static ArrayList<String[]> of(int h, int m) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        int n = h * 100 + m;
        String s = String.format(java.util.Locale.ROOT, "%02d%02d", h, m);
        if (n == 1337) out.add(new String[]{"LEET", "13:37 is 1337, leet"});
        if (n == 314) out.add(new String[]{"PI", "03:14, the first digits of π"});
        if (s.equals("1234") || s.equals("2345") || s.equals("0123")) out.add(new String[]{"STRAIGHT", s + ": four digits in a row"});
        if (s.charAt(0) == s.charAt(1) && s.charAt(1) == s.charAt(2) && s.charAt(2) == s.charAt(3)) out.add(new String[]{"REPDIGIT", s + ": one digit four times"});
        else if (s.equals(new StringBuilder(s).reverse().toString())) out.add(new String[]{"PALINDROME", s + " reads the same backwards"});
        if (n > 1 && prime(n)) out.add(new String[]{"PRIME", n + " is prime" + (twin(n) ? ", one of a twin pair" : "")});
        if (fib(n) && n > 3) out.add(new String[]{"FIBONACCI", n + " is a Fibonacci number"});
        int sq = (int) Math.round(Math.sqrt(n));
        if (n > 1 && sq * sq == n) out.add(new String[]{"SQUARE", n + " = " + sq + "²"});
        int cb = (int) Math.round(Math.cbrt(n));
        if (n > 1 && cb * cb * cb == n) out.add(new String[]{"CUBE", n + " = " + cb + "³"});
        if (n > 1 && (n & (n - 1)) == 0) out.add(new String[]{"POWER OF TWO", n + " = 2^" + Integer.numberOfTrailingZeros(n)});
        return out;
    }

    static boolean prime(int n) {
        if (n < 2) return false;
        if (n % 2 == 0) return n == 2;
        for (int d = 3; d * d <= n; d += 2) if (n % d == 0) return false;
        return true;
    }

    static boolean twin(int n) { return prime(n - 2) || prime(n + 2); }

    static boolean fib(int n) {
        int a = 0, b = 1;
        while (b < n) { int t = a + b; a = b; b = t; }
        return b == n;
    }

    /** the smallest factorisation, for an ordinary minute's detail face ("1408 = 2^7 · 11") */
    static String factors(int n) {
        if (n < 2) return String.valueOf(n);
        StringBuilder b = new StringBuilder();
        int x = n;
        for (int d = 2; d * d <= x; d++) {
            int e = 0;
            while (x % d == 0) { x /= d; e++; }
            if (e > 0) { if (b.length() > 0) b.append(" · "); b.append(d); if (e > 1) b.append('^').append(e); }
        }
        if (x > 1) { if (b.length() > 0) b.append(" · "); b.append(x); }
        return n + " = " + b;
    }
}
