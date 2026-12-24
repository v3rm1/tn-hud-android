package com.tokyonight.hud.live;

/** Contract (parse, holds, allow, storage) and PreAnswer (store, due) */
public class ContractTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        long now = 1_000_000_000_000L;
        Contract.K k = Contract.parse("On the train, only VIPs and delays get through, and tell me what you held at the end", now);
        is("train", k == null ? "null" : k.cond + " vip=" + k.vip + " words=" + k.words.contains("delay"), "TRANSIT vip=true words=true");
        k = Contract.parse("for 2 hours, only calls get through", now);
        is("timed", k == null ? "null" : k.cond + " " + (k.until - now) / 60000 + " calls=" + k.calls, "ALWAYS 120 calls=true");
        k = Contract.parse("at work, only Anna and Bob get through", now);
        is("senders", k == null ? "null" : k.cond + " " + k.senders, "WORK [anna, bob]");
        k = Contract.parse("while driving only from mum gets through", now);
        is("from", k == null ? "null" : k.cond + " " + k.senders, "DRIVING [mum]");
        k = Contract.parse("in meetings, only urgent things can come through", now);
        is("urgent", k == null ? "null" : k.cond + " " + k.words.contains("urgent"), "MEETING true");
        is("nothing allowed named", Contract.parse("on the train, only everything gets through", now), "null");
        is("unknown condition", Contract.parse("on a boat, only vips get through", now), "null");
        is("not a contract", Contract.parse("what is the weather", now), "null");
        is("holds transit", Contract.holds("TRANSIT", 4, false, null, 12), true);
        is("not transit", Contract.holds("TRANSIT", 1, false, null, 12), false);
        is("work place", Contract.holds("WORK", 0, false, "work", 12), true);
        is("night", Contract.holds("NIGHT", 0, false, null, 23) && Contract.holds("NIGHT", 0, false, null, 3) && !Contract.holds("NIGHT", 0, false, null, 12), true);
        is("always", Contract.holds("ALWAYS", 0, false, null, 12), true);
        Contract.K v = Contract.parse("on the train, only vips and delays get through", now);
        is("vip through", Contract.allow(v, true, false, false, "Anna", "hi"), true);
        is("delay word through", Contract.allow(v, false, false, false, "DB Navigator", "Your train has a delay of 10 min"), true);
        is("noise held", Contract.allow(v, false, false, false, "Shop", "50% off"), false);
        is("urgent always", Contract.allow(v, false, false, true, "Shop", "x"), true);
        is("call not asked", Contract.allow(v, false, true, false, "Anna", "x"), false);
        Contract.K r = Contract.decode(Contract.encode(v));
        is("round trip", r != null && r.cond.equals("TRANSIT") && r.vip && !r.calls && r.words.equals(v.words) && r.text.equals(v.text), true);
        is("bad", Contract.decode("x"), "null");
        is("describe", Contract.describe(v), "only VIPs, delays get through while transit");
        is("commands", Contract.is("contract off") && Contract.is("contract") && !Contract.is("contract law"), true);
        is("handled by Ask", Extra.handles("on the train, only vips get through") && Extra.handles("contract off"), true);
        // pre-answers
        String s = PreAnswer.put("", "20261224", "What's the weather?", "Rain after 9.\nTake a coat", "05:10", 6);
        String[] g = PreAnswer.get(s, "20261224", "what's the weather");
        is("get", g == null ? "null" : g[0].replace("\n", "|") + " " + g[1], "Rain after 9.|Take a coat 05:10");
        is("other day", PreAnswer.get(s, "20261225", "what's the weather"), "null");
        s = PreAnswer.put(s, "20261224", "what's the weather", "Dry", "06:00", 6);
        is("replaced", PreAnswer.get(s, "20261224", "What's the weather?")[0] + " " + s.split("\n").length, "Dry 1");
        s = PreAnswer.put(s, "20261225", "x", "y", "05:00", 6);
        is("old day dropped", s.split("\n").length, 1);
        is("due at 05:00", PreAnswer.due(5, 0, 80, false, "20261223", "20261224"), true);
        is("done today", PreAnswer.due(5, 0, 80, false, "20261224", "20261224"), false);
        is("too early", PreAnswer.due(3, 59, 80, true, "", "20261224"), false);
        is("too late", PreAnswer.due(7, 31, 80, true, "", "20261224"), false);
        is("low battery", PreAnswer.due(5, 0, 30, false, "", "20261224"), false);
        is("low but charging", PreAnswer.due(5, 0, 30, true, "", "20261224"), true);
        System.out.println(fail == 0 ? "ContractTest ok" : "ContractTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
