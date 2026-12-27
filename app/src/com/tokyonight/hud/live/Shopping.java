package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Shopping list (search "shopping list"; pref mindShopping with the on-device model). Messages asking you to buy or pick
 * something up ("can you get milk?", "we're out of coffee") add it, with who asked; you can add and tick off by hand.
 * Kept as pref shopList "item\twho\tday\n".
 * At a shop: when the list isn't empty and you stay 3 minutes in one place that isn't home or work, OpenStreetMap
 * (Overpass) is asked once for that ~150 m cell whether a supermarket or grocer is within 80 m (only those coordinates
 * are sent, and only then); the answer is kept per cell. At one, a notification lists what to get, once per visit.
 */
final class Shopping {
    private Shopping() { }
    static final int NOTE_ID = 4791;

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    /** {item, who asked (or ""), epoch day} */
    static ArrayList<String[]> list(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        for (String ln : sp(c).getString("shopList", "").split("\n")) {
            String[] f = ln.split("\t", -1);
            if (f.length >= 3 && !f[0].trim().isEmpty()) L.add(f);
        }
        return L;
    }

    static void save(Context c, ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, L.size() - 60); i < L.size(); i++) {
            String[] f = L.get(i);
            b.append(f[0]).append('\t').append(f[1]).append('\t').append(f[2]);
            if (f.length > 3 && !f[3].isEmpty()) b.append('\t').append(f[3]);
            b.append('\n');
        }
        sp(c).edit().putString("shopList", b.toString()).apply();
    }

    // ---------------------------------------------------------------- what kind of thing: the list is for more than groceries
    /** FOOD groceries, HOME household and tools, HEALTH pharmacy and care, TECH electronics, WEAR clothes and shoes, GIFTS presents and cards */
    static final String[] KINDS = {"FOOD", "HOME", "HEALTH", "TECH", "WEAR", "GIFTS"};
    static final String[] KIND_LABELS = {"GROCERIES", "HOUSEHOLD & TOOLS", "HEALTH & CARE", "TECH", "CLOTHES & SHOES", "GIFTS & CARDS"};
    static final java.util.regex.Pattern[] KIND_RX = {
            null,
            java.util.regex.Pattern.compile("(?iu)\\b(?:batter(?:y|ies)|light ?bulbs?|bulbs?|screws?|nails?|bolts?|drill|tape|glue|paint|brush|cable ties?|extension (?:lead|cord)|hooks?|hammer|wrench|tools?|filters?|detergent|washing (?:powder|liquid)|laundry|dishwasher|bin bags?|bin liners?|bin|sponges?|bleach|cleaner|cleaning|toilet (?:paper|roll)s?|kitchen roll|foil|candles?|matches|lighter|plants?|soil|fertili[sz]er|seeds|mop|broom|bucket|towels?|bedding|sheets|pillow|duvet|curtains?|lamp|fuse|plug|socket|hardware|diy"
                    + "|batterien|gl\u00fchbirne|schrauben?|n\u00e4gel|werkzeug|klebeband|farbe|waschmittel|m\u00fcllbeutel|putzmittel|spiilmittel|kerzen?|streichh\u00f6lzer|handtuch|pærer?|skruer?|verkt\u00f8y|vaskemiddel|s\u00e6pe)\\w*"),
            java.util.regex.Pattern.compile("(?iu)\\b(?:ibuprofen|paracetamol|aspirin|plasters?|bandages?|vitamins?|tablets|medicine|medication|painkillers?|antihistamines?|cough|cold remedy|throat|toothpaste|toothbrush|mouthwash|floss|shampoo|conditioner|shower gel|deodorant|razors?|shaving|sunscreen|suncream|lotion|moisturi[sz]er|tampons?|pads|condoms?|contact lens|nasal|eye drops|lip balm|pharmacy|chemist|first aid|thermometer"
                    + "|tabletten|pflaster|zahnpasta|zahnb\u00fcrste|hustensaft|apotheke|sonnencreme|tannkrem|tannb\u00f8rste|ibux|paracet|plaster)\\w*"),
            java.util.regex.Pattern.compile("(?iu)\\b(?:usb|chargers?|cables?|hdmi|adapters?|headphones|earbuds|keyboard|mouse|sd card|memory card|ssd|hard drive|laptop|phone case|screen protector|power ?bank|router|printer|ink|toner|webcam|monitor|speaker|smart ?plug|airtag|lightning|usb-c|ladeger\u00e4t|kabel|speicherkarte|tastatur|maus|ladekabel|lader|h\u00f8yttalere)\\w*"),
            java.util.regex.Pattern.compile("(?iu)\\b(?:socks?|shirts?|t-shirts?|jeans|jackets?|coats?|shoes?|boots?|trainers|sneakers|hats?|gloves|scarf|dress|underwear|trousers|pants|sweater|jumper|hoodie|belt|swimsuit|swim trunks|pyjamas|schuhe|jacke|hose|socken|str\u00fcmpfe|m\u00fctze|handschuhe|pullover|genser|sko|bukse|lue|votter)\\w*"),
            java.util.regex.Pattern.compile("(?iu)\\b(?:presents?|gifts?|birthday|cards? for|greeting cards?|wrapping|bouquet|flowers? for|souvenirs?|geschenk|geburtstag|gl\u00fcckwunschkarte|geschenkpapier|blumenstrau\u00df|gave|bursdag|presang)\\w*")};

    /** the kind an item belongs to by its words (FOOD when nothing says otherwise) */
    static String kind(String item) {
        if (item == null) return KINDS[0];
        for (int i = 1; i < KIND_RX.length; i++) if (KIND_RX[i].matcher(item).find()) return KINDS[i];
        return KINDS[0];
    }

    static final java.util.regex.Pattern KIND_PREFIX = java.util.regex.Pattern.compile("(?iu)^\\s*(food|groceries|grocery|home|house(?:hold)?|hardware|diy|tools|health|pharmacy|chemist|beauty|care|tech|electronics|clothes|clothing|wear|shoes|gifts?|presents?)\\s*[:\\-\u2013]\\s*(.+)$");

    /** "pharmacy: ibuprofen" names the kind outright: {kind or null, the item} */
    static String[] prefixed(String raw) {
        java.util.regex.Matcher m = raw == null ? null : KIND_PREFIX.matcher(raw);
        if (m == null || !m.find()) return new String[]{null, raw};
        String w = m.group(1).toLowerCase(Locale.ROOT);
        String k = w.startsWith("food") || w.startsWith("groc") ? "FOOD" : w.startsWith("home") || w.startsWith("house") || w.equals("hardware") || w.equals("diy") || w.equals("tools") ? "HOME"
                : w.equals("health") || w.equals("pharmacy") || w.equals("chemist") || w.equals("beauty") || w.equals("care") ? "HEALTH" : w.equals("tech") || w.equals("electronics") ? "TECH"
                : w.startsWith("cloth") || w.equals("wear") || w.equals("shoes") ? "WEAR" : "GIFTS";
        return new String[]{k, m.group(2)};
    }

    /** an entry's kind: the one it was filed under, else by its words */
    static String kindOf(String[] f) { return f.length > 3 && !f[3].isEmpty() ? f[3] : kind(f[0]); }

    static String label(String kind) { for (int i = 0; i < KINDS.length; i++) if (KINDS[i].equals(kind)) return KIND_LABELS[i]; return KIND_LABELS[0]; }

    /** the kinds a shop (OpenStreetMap shop= tag) sells, as a set of kind names */
    static java.util.Set<String> kindsAt(String shop) {
        java.util.HashSet<String> s = new java.util.HashSet<String>();
        String t = shop == null ? "" : shop;
        if (t.matches("supermarket|convenience|greengrocer|grocery|bakery|butcher|deli|farm|health_food|beverages|general")) { s.add("FOOD"); s.add("HOME"); }
        if (t.matches("chemist|drugstore|pharmacy|beauty|cosmetics|perfumery|medical_supply|optician")) { s.add("HEALTH"); s.add("HOME"); }
        if (t.matches("doityourself|hardware|trade|houseware|garden_centre|paint|electrical|furniture")) s.add("HOME");
        if (t.matches("electronics|mobile_phone|computer|hifi|telecommunication")) s.add("TECH");
        if (t.matches("clothes|shoes|fashion|boutique|bag|sports|outdoor")) s.add("WEAR");
        if (t.matches("gift|books|toys|stationery|florist|jewelry|art|variety_store")) s.add("GIFTS");
        if (t.matches("department_store|mall|supermarket_large")) { for (String k : KINDS) s.add(k); }
        return s;
    }

    /** the entries of the list that are of one of these kinds */
    static ArrayList<String[]> ofKinds(ArrayList<String[]> L, java.util.Set<String> kinds) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        for (String[] f : L) if (kinds.contains(kindOf(f))) out.add(f);
        return out;
    }

    /** false when it is already on the list */
    static synchronized boolean add(Context c, String item, String who) { return add(c, item, who, null); }

    static synchronized boolean add(Context c, String item, String who, String kind) {
        String[] pk = prefixed(item);
        if (pk[0] != null) { if (kind == null) kind = pk[0]; item = pk[1]; }
        item = norm(item);
        if (item.isEmpty() || item.length() > 50) return false;
        ArrayList<String[]> L = list(c);
        String k = key(item);
        for (String[] f : L) if (key(f[0]).equals(k)) return false;
        L.add(new String[]{item, who == null ? "" : Bonds.clean(who), String.valueOf(Days.day(System.currentTimeMillis())), kind == null ? "" : kind});
        save(c, L);
        return true;
    }

    /** an item as the list keeps it: no leading amount or article ("2 milk", "some eggs", "noch Kaffee"), no end punctuation */
    static String norm(String s) {
        s = Bonds.clean(s).replaceAll("\\s+", " ");
        s = s.replaceFirst("(?i)^(?:(?:a|an|the|some|more|any|another|a few|a couple of|ein|eine|einen|etwas|noch|neue[ns]?|litt|noen|mer|\\d+(?:[.,]\\d+)?\\s*x?)\\s+)+", "");
        return s.replaceAll("[\\s.!?,;:]+$", "").trim();
    }

    /** words that are not things to buy: who or where to pick up ("pick up the kids", "get me from the station") */
    static final java.util.HashSet<String> NOT_GOODS = new java.util.HashSet<String>(java.util.Arrays.asList(
            "you", "me", "him", "her", "them", "us", "kids", "kid", "children", "child", "baby", "someone", "something", "anything",
            "everything", "things", "stuff", "home", "work", "school", "kindergarten", "station", "airport", "parcel", "package", "car", "keys",
            "kinder", "paket", "bahnhof", "pakke", "barna"));
    static final java.util.regex.Pattern WORD = java.util.regex.Pattern.compile("\\p{L}{3,}");
    static final java.util.regex.Pattern ASK_TO_BUY = java.util.regex.Pattern.compile("(?iu)\\b(?:buy|get|grab|pick(?:ing)? up|bring|need|run(?:ning)? out|ran out|out of|used up"
            + "|kauf|hol|besorg|mitbring|bring|brauch|alle\\b|leer\\b|aufgebraucht|kjøp|hent|ta med|trenger|tom for|slutt på)");

    /** A thing the model read in a message goes on the list only when the message asks for something to be bought or says
     *  something ran out, and names the thing: each word of it (3+ letters) is in the message or its English, by its first
     *  four letters (milk/milch, eggs/egg), and none is a person or place. The small model otherwise fills the list from
     *  messages that ask for nothing ("see you at the station" became things to get). */
    static boolean said(String item, String text, String english) {
        String all = ((text == null ? "" : text) + " " + (english == null ? "" : english)).toLowerCase(Locale.ROOT);
        if (!ASK_TO_BUY.matcher(all).find()) return false;
        java.util.HashSet<String> stems = new java.util.HashSet<String>();
        java.util.regex.Matcher m = WORD.matcher(all);
        while (m.find()) stems.add(stem(m.group()));
        String it = norm(item).toLowerCase(Locale.ROOT);
        if (it.split(" ").length > 4) return false;                           // a sentence, not a thing
        int n = 0;
        m = WORD.matcher(it);
        while (m.find()) {
            String w = m.group();
            if (NOT_GOODS.contains(w)) return false;
            if (w.equals("and") || w.equals("for") || w.equals("the") || w.equals("some") || w.equals("und")) continue;
            if (!stems.contains(stem(w))) return false;
            n++;
        }
        return n > 0;
    }

    static String stem(String w) { return w.length() > 4 ? w.substring(0, 4) : w; }

    /** a word's form for matching what was said against the list: lower case, a plural ending dropped */
    static String key(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : norm(s).toLowerCase(Locale.ROOT).split(" ")) {
            if (w.length() > 4 && w.endsWith("es")) w = w.substring(0, w.length() - 2);
            else if (w.length() > 3 && w.endsWith("s")) w = w.substring(0, w.length() - 1);
            if (b.length() > 0) b.append(' ');
            b.append(w);
        }
        return b.toString();
    }

    /** the items on the list a spoken name means: the same words (ignoring case and plurals), else those containing them */
    static ArrayList<String> find(Context c, String name) {
        String k = key(name);
        ArrayList<String> same = new ArrayList<String>(), part = new ArrayList<String>();
        if (k.isEmpty()) return same;
        for (String[] f : list(c)) {
            String i = key(f[0]);
            if (i.equals(k)) same.add(f[0]);
            else if ((" " + i + " ").contains(" " + k + " ") || (" " + k + " ").contains(" " + i + " ")) part.add(f[0]);
        }
        return same.isEmpty() ? part : same;
    }

    static synchronized void remove(Context c, String item) {
        ArrayList<String[]> L = list(c);
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i)[0].equals(item)) L.remove(i);
        save(c, L);
    }

    static String joined(ArrayList<String[]> L, int max) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < L.size() && i < max; i++) { if (b.length() > 0) b.append(", "); b.append(L.get(i)[0]); }
        if (L.size() > max) b.append(" +").append(L.size() - max);
        return b.toString();
    }

    static String facts(Context c) {
        ArrayList<String[]> L = list(c);
        return L.isEmpty() ? null : "Shopping list: " + joined(L, 30);
    }

    // ---------------------------------------------------------------- shops closed tomorrow (pref shopClosed)
    static final String[][] STATES = {{"baden-w", "DE-BW"}, {"bayern", "DE-BY"}, {"bavaria", "DE-BY"}, {"berlin", "DE-BE"}, {"brandenburg", "DE-BB"},
            {"bremen", "DE-HB"}, {"hamburg", "DE-HH"}, {"hessen", "DE-HE"}, {"hesse", "DE-HE"}, {"mecklenburg", "DE-MV"}, {"niedersachsen", "DE-NI"},
            {"lower saxony", "DE-NI"}, {"nordrhein", "DE-NW"}, {"north rhine", "DE-NW"}, {"rheinland", "DE-RP"}, {"rhineland", "DE-RP"}, {"saarland", "DE-SL"},
            {"sachsen-anhalt", "DE-ST"}, {"saxony-anhalt", "DE-ST"}, {"sachsen", "DE-SN"}, {"saxony", "DE-SN"}, {"schleswig", "DE-SH"}, {"th\u00fcringen", "DE-TH"}, {"thuringia", "DE-TH"}};

    /** where you are for holidays: {country "DE", state "DE-BW" or ""}, from the last fix's address on the phone's
     *  geocoder (so a foreign SIM doesn't matter), kept a day; the SIM's country without a fix */
    static String[] where(Context c) {
        SharedPreferences p = sp(c);
        String cc = p.getString("holWhereCc", "");
        if (cc.isEmpty() || System.currentTimeMillis() - p.getLong("holWhereAt", 0) > 86400000L) {
            Location f = Places.fix;
            if (f != null && android.location.Geocoder.isPresent()) try {
                java.util.List<android.location.Address> a = new android.location.Geocoder(c, Locale.UK).getFromLocation(f.getLatitude(), f.getLongitude(), 1);
                if (a != null && !a.isEmpty() && a.get(0).getCountryCode() != null) {
                    String ncc = a.get(0).getCountryCode().toUpperCase(Locale.ROOT), adm = a.get(0).getAdminArea() == null ? "" : a.get(0).getAdminArea().toLowerCase(Locale.ROOT), code = "";
                    if ("DE".equals(ncc)) for (String[] s : STATES) if (adm.startsWith(s[0])) { code = s[1]; break; }
                    p.edit().putString("holWhereCc", ncc).putString("holWhereRegion", code).putLong("holWhereAt", System.currentTimeMillis()).apply();
                    cc = ncc;
                }
            } catch (Throwable ignored) { }
        }
        if (cc.isEmpty()) { String h = Holidays.home(c); return h == null ? null : new String[]{h, ""}; }
        return new String[]{cc, p.getString("holWhereRegion", "")};
    }

    /** why shops are shut on that day (Sunday, or the holiday's name), or null */
    static String shut(Context c, String cc, String region, java.util.Calendar k) {
        String h = Holidays.here(c, cc, region, k);
        if (h != null) return h;
        return k.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SUNDAY ? "Sunday" : null;
    }

    /** AlertJob: between 14:00 and 19:00, when tomorrow shops are shut and the list has something on it, once */
    static void closedNudge(Context c) {
        SharedPreferences p = sp(c);
        if (!p.getBoolean("shopClosed", true)) return;
        java.util.Calendar now = java.util.Calendar.getInstance();
        int h = now.get(java.util.Calendar.HOUR_OF_DAY);
        if (h < 14 || h >= 19) return;
        ArrayList<String[]> L = list(c);
        if (L.isEmpty()) return;
        String[] w = where(c);
        String cc = w == null ? null : w[0], region = w == null || w[1].isEmpty() ? null : w[1];
        if (cc != null) {
            Holidays.fetch(c, cc, now.get(java.util.Calendar.YEAR));
            if (now.get(java.util.Calendar.MONTH) == java.util.Calendar.DECEMBER) Holidays.fetch(c, cc, now.get(java.util.Calendar.YEAR) + 1);
        }
        java.util.Calendar k = (java.util.Calendar) now.clone(); k.add(java.util.Calendar.DAY_OF_YEAR, 1);
        String why = shut(c, cc, region, k);
        if (why == null) return;
        String key = String.valueOf(Days.day(k.getTimeInMillis()));
        if (key.equals(p.getString("shopClosedTold", ""))) return;
        int n = 1;                                                     // how many days in a row (Easter: Sunday and Monday)
        for (int i = 0; i < 3; i++) { k.add(java.util.Calendar.DAY_OF_YEAR, 1); if (shut(c, cc, region, k) == null) break; n++; }
        p.edit().putString("shopClosedTold", key).apply();
        String reopen = new java.text.SimpleDateFormat("EEEE", Locale.UK).format(k.getTime());
        Alerts.notify(c, NOTE_ID + 1, "Shops shut tomorrow" + (why.equals("Sunday") ? "" : " (" + why + ")") + (n > 1 ? ", open again " + reopen : "")
                + " \u00b7 " + L.size() + (L.size() == 1 ? " thing" : " things"), joined(L, 20), new android.content.Intent(c, ShopAct.class));
    }

    // ---------------------------------------------------------------- at a shop
    static String stayCell; static long stayFrom;

    /** Places.track, on each fix away from home and work (worker thread) */
    static void near(Context c, Location f) {
        try { InSeason.nudge(c, f); } catch (Throwable ignored) { }
        if (f == null || f.getAccuracy() > 100 || list(c).isEmpty()) { stayCell = null; return; }
        String cell = Places.cell(f);
        long now = System.currentTimeMillis();
        if (!cell.equals(stayCell)) { stayCell = cell; stayFrom = now; return; }
        if (now - stayFrom < 3 * 60000L) return;
        SharedPreferences p = sp(c);
        if (cell.equals(p.getString("shopToldCell", "")) && now - p.getLong("shopToldAt", 0) < 3 * 3600000L) return;
        String at = shopAt(c, cell, f);
        if (at == null) return;
        String[] na = at.split("\t", 2);
        String name = na[0];
        ArrayList<String[]> L = ofKinds(list(c), kindsAt(na.length > 1 ? na[1] : "supermarket"));     // only what this kind of shop sells
        if (L.isEmpty()) return;
        p.edit().putString("shopToldCell", cell).putLong("shopToldAt", now).apply();
        Alerts.notify(c, NOTE_ID, "At " + name + ": " + L.size() + (L.size() == 1 ? " thing" : " things") + " to get", joined(L, 20),
                new android.content.Intent(c, ShopAct.class));
    }

    /** the shop's name (or "the shop") if a supermarket or grocer is near this cell, else null; asked once per cell */
    static String shopAt(Context c, String cell, Location f) {
        String v = Cache.get(c, "shops", cell);
        if (v != null) return v.isEmpty() ? null : v;
        try {
            String q = String.format(Locale.US, "[out:json][timeout:15];nwr(around:80,%.5f,%.5f)[shop~\"^(supermarket|convenience|greengrocer|grocery|bakery|chemist|drugstore|beauty|doityourself|hardware|houseware|garden_centre|electronics|mobile_phone|computer|clothes|shoes|gift|books|toys|stationery|florist|department_store|mall)$\"];out tags 1;",
                    f.getLatitude(), f.getLongitude());
            String body = Osm.query(q);
            org.json.JSONArray el = new org.json.JSONObject(body).optJSONArray("elements");
            String name = "";
            if (el != null && el.length() > 0) {
                org.json.JSONObject t = el.getJSONObject(0).optJSONObject("tags");
                name = t == null ? "the shop" : t.optString("name", t.optString("brand", "the shop"));
                name += "\t" + (t == null ? "supermarket" : t.optString("shop", "supermarket"));            // the name, a tab and what it sells
            }
            Cache.put(c, "shops", cell, name, 800);
            return name.isEmpty() ? null : name;
        } catch (Throwable e) { return null; }
    }
}
