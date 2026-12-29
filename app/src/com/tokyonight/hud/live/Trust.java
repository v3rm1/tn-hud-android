package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * More Wi-Fis and addresses than one each for home and work: a second home, the office's other network, a friend's. Each counts as a
 * place (home, work, one you named) or is only trusted: then the "open Wi-Fi without VPN" warning leaves it alone, and nothing else
 * changes. They are kept with the named places (Spots, pref plNamed), as further lines of the same name; one without a position has none
 * (NaN), one without a Wi-Fi no name. A Wi-Fi is known by its name alone, and anyone can give theirs the same one: an open network is
 * better not trusted. "trust this wifi", "this wifi is home", "wifi CabinNet is home", "add Main street 5, Krakow as home", "trusted",
 * "forget trusted 2". parse is pure (TrustTest).
 */
final class Trust {
    private Trust() { }
    static final String ONLY = "trusted";

    /** {"list"}, {"forget", n}, {"wifi", name or "" for this one, as} or {"address", address, as}; null when it is none of these */
    static String[] parse(String line) {
        String s = line.trim().replaceAll("[.!?]+$", ""), l = s.toLowerCase(Locale.ROOT);
        if (l.matches("(?:show |list )?(?:my )?trusted(?: (?:wi-?fis?|networks|places|addresses))?")) return new String[]{"list"};
        Matcher m = Pattern.compile("^(?:forget|remove) trusted (\\d{1,2})$").matcher(l);
        if (m.find()) return new String[]{"forget", m.group(1)};
        if (l.matches("(?:trust|add|save|remember) (?:this|the|the current|current|my current) wi-?fi(?: (?:to|as|in) (?:the |my )?(?:known|trusted)(?: (?:wi-?fis?|networks?|ones?|places|list))?)?(?: (?:for|of|in) (?:the )?launcher)?")) return new String[]{"wifi", "", ONLY};
        m = Pattern.compile("(?i)^trust (?:the )?wi-?fi (.{1,32})$").matcher(s);
        if (m.find()) return new String[]{"wifi", m.group(1).trim(), ONLY};
        m = Pattern.compile("(?i)^add (?:this|the current|my current) wi-?fi as (?:a |another |my )?(.{2,24})$").matcher(s);
        if (m.find()) return new String[]{"wifi", "", m.group(1).trim().toLowerCase(Locale.ROOT)};
        m = Pattern.compile("(?i)^this wi-?fi is (?:also )?(?:my |at )?(.{2,24})$").matcher(s);
        if (m.find()) return new String[]{"wifi", "", m.group(1).trim().toLowerCase(Locale.ROOT)};
        m = Pattern.compile("(?i)^(?:the )?wi-?fi (.{1,32}?) is (?:also )?(?:my |at )?(home|work)$").matcher(s);
        if (m.find()) return new String[]{"wifi", m.group(1).trim(), m.group(2).toLowerCase(Locale.ROOT)};
        m = Pattern.compile("(?i)^add (?:the address )?(.{5,100}?) as (?:a |another |my )?(home|work|place called (.{2,24}))$").matcher(s);
        return m.find() && m.group(1).matches(".*[ ,].*") ? new String[]{"address", m.group(1).trim(), (m.group(3) != null ? m.group(3) : m.group(2)).toLowerCase(Locale.ROOT)} : null;
    }

    /** a line for the list: what it counts as, and how it is known */
    static String say(Spots.Spot s) {
        String as = s.name.equals(ONLY) ? "only trusted" : "counts as " + s.name;
        return (s.ssid != null ? "Wi-Fi " + s.ssid : "an address") + ", " + as + (s.ssid != null && !Double.isNaN(s.lat) ? ", and its position" : "");
    }

    // ---------------------------------------------------------------- on the phone

    /** the further ones: those of home and work, the only trusted, and every second line of a named place */
    static ArrayList<Spots.Spot> all(Context c) {
        ArrayList<Spots.Spot> R = new ArrayList<Spots.Spot>(); java.util.HashSet<String> had = new java.util.HashSet<String>();
        for (Spots.Spot s : Spots.all(c)) if (s.name.equals("home") || s.name.equals("work") || s.name.equals(ONLY) || !had.add(s.name)) R.add(s);
        return R;
    }

    /** a Wi-Fi that belongs to a place of yours or is trusted */
    static boolean wifi(Context c, String ssid) {
        if (ssid == null) return false;
        if (ssid.equals(Places.wifiOf(c, "home")) || ssid.equals(Places.wifiOf(c, "work"))) return true;
        for (Spots.Spot s : Spots.all(c)) if (ssid.equals(s.ssid)) return true;
        return false;
    }

    /** on a Wi-Fi that counts as this place, whichever of them it is */
    static boolean on(Context c, String place, String ssid) {
        if (ssid == null) return false;
        if (ssid.equals(Places.wifiOf(c, place))) return true;
        for (Spots.Spot s : Spots.all(c)) if (s.name.equals(place) && ssid.equals(s.ssid)) return true;
        return false;
    }

    /** puts one in; as: home, work, ONLY or a name. What to say about it */
    static String add(Context c, String as, String ssid, double lat, double lon) {
        String n = Spots.clean(as);
        if (n.isEmpty()) return "It needs a name.";
        ArrayList<Spots.Spot> L = Spots.all(c);
        for (int i = L.size() - 1; i >= 0; i--) if (ssid != null && ssid.equals(L.get(i).ssid) && Double.isNaN(L.get(i).lat)) L.remove(i);        // it counted as something else until now
        Spots.Spot s = new Spots.Spot();
        s.name = n;
        s.ssid = ssid;
        s.lat = lat;
        s.lon = lon;
        s.acc = -1;
        L.add(s);
        Spots.save(c, L);
        Fences.arm(c);
        return say(s);
    }

    static void remove(Context c, Spots.Spot gone) {
        ArrayList<Spots.Spot> L = Spots.all(c);
        for (int i = L.size() - 1; i >= 0; i--) {
            Spots.Spot s = L.get(i);
            if (s.name.equals(gone.name) && String.valueOf(s.ssid).equals(String.valueOf(gone.ssid)) && Double.compare(s.lat, gone.lat) == 0 && Double.compare(s.lon, gone.lon) == 0) { L.remove(i); break; }
        }
        Spots.save(c, L);
        Fences.arm(c);
    }

    /** where an address is; blocking */
    static double[] find(Context c, String address) {
        try {
            List<android.location.Address> L = new android.location.Geocoder(c, Locale.getDefault()).getFromLocationName(address, 1);
            return L == null || L.isEmpty() ? null : new double[]{L.get(0).getLatitude(), L.get(0).getLongitude()};
        } catch (java.io.IOException offline) { return null; }
    }

    static void run(final Context c, String line, Extra.Out o) {
        final String[] p = parse(line); ArrayList<Spots.Spot> L = all(c);
        if (p[0].equals("list")) {
            StringBuilder b = new StringBuilder(Places.describe(c, "home")).append('\n').append(Places.describe(c, "work"));
            for (int i = 0; i < L.size(); i++) b.append('\n').append(i + 1).append(". ").append(say(L.get(i)));
            o.text(b.append(L.isEmpty() ? "\nNo others yet: \"trust this wifi\", \"this wifi is home\", \"add Main street 5, Krakow as home\"." : "\n\"forget trusted 1\" takes one away.").toString());
        } else if (p[0].equals("forget")) {
            int n = Integer.parseInt(p[1]);
            if (n < 1 || n > L.size()) { o.text("There is no " + n + "."); return; }
            remove(c, L.get(n - 1));
            o.text("Forgotten: " + say(L.get(n - 1)) + ".");
        } else if (p[0].equals("wifi")) {
            String s = p[1].isEmpty() ? Devices.ssid(c) : p[1];
            o.text(s == null ? (Priv.ready() ? "You are not on Wi-Fi." : "Android hides this Wi-Fi's name; start Shizuku, or say \"trust wifi\" and its name.") : "Added: " + add(c, p[2], s, Double.NaN, Double.NaN) + ".");
        } else Trace.later(c, o, new Trace.Work() { public String run() {
            double[] at = find(c, p[1]);
            return at == null ? "That address wasn't found." : "Added: " + p[1] + ", counts as " + p[2] + "." + (add(c, p[2], null, at[0], at[1]).isEmpty() ? "" : "");
        } });
    }
}
