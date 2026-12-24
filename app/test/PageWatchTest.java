package com.tokyonight.hud.live;

/** PageWatch: the request, the page text, the number, the alert */
public class PageWatchTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        PageWatch.Watch w = PageWatch.parse("watch https://shop.example/bike price under 900");
        is("url", w.url, "https://shop.example/bike"); is("key", w.key, "price"); is("op", w.op, "<"); is("th", w.th, "900.0");
        w = PageWatch.parse("watch https://x.example/a level over 3,5");
        is("over", w.op + " " + w.th + " " + w.key, "> 3.5 level");
        w = PageWatch.parse("watch https://x.example/a");
        is("change only", w.op.isEmpty() && w.key.isEmpty(), true);
        w = PageWatch.parse("tell me when https://x.example/a goes below 40");
        is("tell me when", w.op + " " + w.th, "< 40.0");
        w = PageWatch.parse("watch https://x.example/a < 12");
        is("symbol", w.op + " " + w.th, "< 12.0");
        is("not a watch", PageWatch.parse("watch the weather"), "null");
        is("stop", PageWatch.isStop("stop watching 2"), true);
        is("list", PageWatch.isList("watches"), true);
        is("strip", PageWatch.strip("<html><head><title>x</title></head><body><script>var p=5;</script><p>Price:&nbsp;<b>39,90</b> &euro;</p></body></html>"), "Price: 39,90 \u20ac");
        is("num de", PageWatch.num("1.299,00"), "1299.0"); is("num en", PageWatch.num("1,299.50"), "1299.5"); is("num comma dec", PageWatch.num("39,90"), "39.9");
        is("num thousands", PageWatch.num("1.299"), "1299.0"); is("num plain", PageWatch.num("40"), "40.0"); is("num none", PageWatch.num("abc"), "NaN");
        String page = "Bike Pro 3000 Price: 1.049,00 \u20ac (was 1.199,00 \u20ac) Stock: 4 in stock";
        is("after keyword", PageWatch.numberAfter(page, "price"), "1049.0");
        is("stock", PageWatch.numberAfter(page, "stock"), "4.0");
        is("first price", PageWatch.numberAfter(page, ""), "1049.0");
        is("no keyword hit", PageWatch.numberAfter(page, "weight"), "NaN");
        PageWatch.Watch t = new PageWatch.Watch(); t.op = "<"; t.th = 900;
        is("above: no alert", PageWatch.apply(t, 950, 1), "null");
        is("below: alert once", PageWatch.apply(t, 899, 2), "899, under 900");
        is("still below: silent", PageWatch.apply(t, 890, 3), "null");
        is("above again", PageWatch.apply(t, 920, 4), "null");
        is("below again: alert", PageWatch.apply(t, 880, 5), "880, under 900");
        PageWatch.Watch ch = new PageWatch.Watch();
        is("first reading silent", PageWatch.apply(ch, 5, 1), "null");
        is("same", PageWatch.apply(ch, 5, 2), "null");
        is("changed", PageWatch.apply(ch, 6.5, 3), "changed from 5 to 6.50");
        for (int i = 0; i < 30; i++) PageWatch.apply(ch, i, 10 + i);
        is("history is capped", ch.hist.size(), 24);
        PageWatch.Watch r = PageWatch.decode(PageWatch.encode(t));
        is("round trip", r != null && r.url.equals(t.url) && r.op.equals("<") && r.th == 900 && r.hist.size() == t.hist.size() && r.met == t.met, true);
        is("bad line", PageWatch.decode("x\ty"), "null");
        System.out.println(fail == 0 ? "PageWatchTest ok" : "PageWatchTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
