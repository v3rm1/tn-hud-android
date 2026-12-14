package com.tokyonight.hud.live;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Keyless VPN & network exit check via https://ipwho.is/:
 * returns public IP, exit country/city, ISP/ASN, and HTTP round-trip latency in 3 crisp mono lines.
 */
final class NetInfo {
    private NetInfo() { }

    static String format(String ip, String city, String country, String isp, String asn, long rttMs) {
        StringBuilder b = new StringBuilder();
        b.append("IP    ").append(ip == null || ip.isEmpty() ? "--" : ip).append("  (").append(rttMs).append(" ms)\n");
        String loc = (city == null || city.isEmpty() ? "" : city + ", ") + (country == null ? "" : country);
        b.append("EXIT  ").append(loc.isEmpty() ? "--" : loc.trim()).append('\n');
        String net = (isp == null ? "" : isp) + (asn == null || asn.isEmpty() ? "" : "  AS" + asn);
        b.append("NET   ").append(net.trim().isEmpty() ? "--" : net.trim());
        return b.toString();
    }

    /** blocking lookup */
    static String fetch() {
        long t0 = System.currentTimeMillis();
        String raw = DbRail.httpGet("https://ipwho.is/");
        long rtt = Math.max(1L, System.currentTimeMillis() - t0);
        if (raw == null) return "Network exit unreachable (offline or timeout).";
        try {
            JSONObject o = new JSONObject(raw);
            if (!o.optBoolean("success", true)) return "ipwho.is error: " + o.optString("message", "unknown");
            JSONObject conn = o.optJSONObject("connection");
            String isp = conn != null ? conn.optString("isp", conn.optString("org", "")) : "";
            String asn = conn != null && conn.optInt("asn", 0) > 0 ? String.valueOf(conn.optInt("asn", 0)) : "";
            return format(o.optString("ip", ""), o.optString("city", ""), o.optString("country_code", o.optString("country", "")), isp, asn, rtt);
        } catch (Throwable t) {
            return String.format(Locale.US, "NetInfo parse error (%d ms).", rtt);
        }
    }
}
