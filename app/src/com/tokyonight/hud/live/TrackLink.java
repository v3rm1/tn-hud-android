package com.tokyonight.hud.live;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Flight & Train Live Track link extractor for EventSheet: detects flight codes (e.g. LH123, SK4712, BA 902)
 * and German/European rail train numbers (ICE 71, IC 2024, RE 1) in calendar event titles or locations.
 */
final class TrackLink {
    private TrackLink() { }

    static final Pattern TRAIN = Pattern.compile("\\b(ICE|IC|EC|RE|RB|TGV|RJ)\\s*(\\d{1,5})\\b", Pattern.CASE_INSENSITIVE);
    static final Pattern FLIGHT = Pattern.compile("\\b([A-Z]{2})\\s*(\\d{2,4})\\b");

    /** returns {label, url} or null */
    static String[] find(String title, String loc) {
        String s = (title == null ? "" : title) + " " + (loc == null ? "" : loc);
        Matcher tm = TRAIN.matcher(s);
        if (tm.find()) {
            String code = (tm.group(1) + " " + tm.group(2)).toUpperCase(Locale.US);
            return new String[]{"Track " + code, "https://bahn.expert/details/" + Integrations.urlEnc(code)};
        }
        Matcher fm = FLIGHT.matcher(s);
        if (fm.find()) {
            String al = fm.group(1), num = fm.group(2);
            // avoid false positives on street/room/postcode tokens like "Q7", "DE", "AM", "PM", "NO", "AT", "IN", "TO"
            if (!"AM".equals(al) && !"PM".equals(al) && !"IN".equals(al) && !"AT".equals(al) && !"TO".equals(al) && !"NO".equals(al) && !"DE".equals(al) && !"ID".equals(al)) {
                String code = al + num;
                return new String[]{"Track flight " + code, "https://www.flightaware.com/live/flight/" + code};
            }
        }
        return null;
    }
}
