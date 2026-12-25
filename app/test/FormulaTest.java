package com.tokyonight.hud.live;

import java.util.Calendar;

/** Formula: sums over figures, with their kinds */
public class FormulaTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static final long DAY; static { Calendar k = Calendar.getInstance(); k.set(2026, 5, 10, 0, 0, 0); k.set(Calendar.MILLISECOND, 0); DAY = k.getTimeInMillis(); }
    static long at(int h, int m) { return DAY + (h * 60 + m) * 60000L; }
    static final Formula.Env E = new Formula.Env() {
        public Formula.Val get(String n) throws Formula.Bad {
            double v = n.equals("cell") ? 60 : n.equals("steps") ? 6400 : n.equals("free") ? 90 : n.equals("next") ? FormulaTest.at(14, 0) : n.equals("now") ? FormulaTest.at(12, 0) : n.equals("way") ? 25 : n.equals("due") ? 3 : n.equals("temp") ? 7 : Double.NaN;
            if (Double.isNaN(v)) throw new Formula.Bad("no reading of " + n + " yet");
            return new Formula.Val(v, Formula.kindOf(n));
        }
        public Formula.Val at(String n, long ms) { return new Formula.Val(60 - (ms - FormulaTest.at(12, 0)) / 3600000.0 * 5, 'p', true); }
        public long time(int h, int m) { return FormulaTest.at(h, m); }
    };
    static String f(String s) { try { Formula.Val v = Formula.eval(s, E); return Formula.say(v) + (v.forecast ? "~" : ""); } catch (Formula.Bad e) { return "! " + e.getMessage(); } }
    public static void main(String[] a) {
        is("the charge then", f("cell at 22:00"), "10 %~");
        is("what is left, spread over the free time", f("steps to 10000 / free"), "40 a minute");
        is("the margin", f("next - now - way"), "1 h 35");
        is("a time from a time and a span", f("next - way - 5 min"), "13:30");
        is("a span first", f("30 min + now"), "12:30");
        is("brackets and precedence", f("(2 + 3) * 4 - 6 / 4"), "18.5");
        is("percent", f("cell - 20%") + ", " + f("cell / 2"), "40 %, 30 %");
        is("a bare number takes the kind", f("cell - 20") + ", " + f("way * 2") + ", " + f("free - 100"), "40 %, 50 min, \u221210 min");
        is("the lesser", f("min(free, next - now)"), "1 h 30");
        is("a ratio", f("steps / 10000"), "0.6");
        is("a rate over time", f("steps to 10000 / free * 30 min"), "1,200");

        is("two times", f("next + now"), "! two times don't add up; take one from the other");
        is("mixed kinds", f("cell + free"), "! a percentage and a span don't go together");
        is("an unknown name", f("fish + 1").startsWith("! \u201cfish\u201d isn't a figure; there are cell,"), true);
        is("left over", f("cell 5"), "! \u201c5\u201d is left over");
        is("cut short", f("cell -"), "! something is missing at the end");
        is("divided by nothing", f("cell / 0"), "! divided by nothing");
        is("no reading", f("alarm - now"), "! no reading of alarm yet");
        is("no such time", f("cell at 25:00"), "! no such time");

        for (String s : new String[]{"cell at 22:00", "steps to 10000", "next - now", "sunset - now", "due * 2"}) is("a sum: " + s, Formula.is(s), true);
        for (String s : new String[]{"cell", "next", "2 + 2", "note buy milk", "what is on next", "free time", "cell | copy", "min"}) is("not a sum: " + s, Formula.is(s), false);
        is("named", String.join("|", Formula.named("Margin = next - now")) + " " + String.join("|", Formula.named("margin =")) + " " + Formula.named("= cell") + " " + Formula.named("two words = 3"), "margin|next - now margin| null null");
        java.util.Map<String, String> K = Formula.kept("a\tcell / 2\nb\tnext - now\n"); K.remove("a");
        is("kept and written", Formula.write(K), "b\tnext - now\n");
        System.out.println(fail == 0 ? "FormulaTest ok" : "FormulaTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
