package com.tokyonight.hud.live;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Academic Paper Capture (keyless arXiv Atom API + Crossref REST API):
 * parses an arXiv ID/URL or DOI, fetches title, authors, year, venue, and abstract,
 * writes a clean Obsidian literature note to <Vault.ROOT>/Papers/<citekey>.md, and returns a summary.
 */
final class PaperCapture {
    private PaperCapture() { }

    static final Pattern ARXIV = Pattern.compile("(?:arxiv\\.org/(?:abs|pdf)/|arxiv:)?(\\d{4}\\.\\d{4,5}(?:v\\d+)?)", Pattern.CASE_INSENSITIVE);
    static final Pattern DOI = Pattern.compile("(10\\.\\d{4,9}/[-._;()/:A-Za-z0-9]+)");

    static final class Paper {
        String title = "", authors = "", year = "", venue = "", url = "", abs = "", citekey = "";
    }

    /** blocking fetch + save to Obsidian Papers/<citekey>.md */
    static String capture(Context c, String input) {
        if (input == null || input.trim().isEmpty()) return "Usage: paper <arxiv-id | doi | url>";
        String s = input.trim();
        Paper p = null;
        Matcher am = ARXIV.matcher(s);
        if (am.find()) p = fetchArxiv(am.group(1));
        if (p == null) {
            Matcher dm = DOI.matcher(s);
            if (dm.find()) p = fetchCrossref(dm.group(1));
        }
        if (p == null || p.title.isEmpty()) return "Could not resolve arXiv ID or DOI from: " + s;
        String saved = writeObsidian(p);
        String head = p.title + " (" + p.year + ")\n" + p.authors + (p.venue.isEmpty() ? "" : " · " + p.venue);
        String brief = p.abs.isEmpty() ? "" : "\n\n" + (p.abs.length() > 360 ? p.abs.substring(0, 359) + "\u2026" : p.abs);
        return head + brief + "\n\n" + saved;
    }

    static Paper fetchArxiv(String id) {
        try {
            String xml = httpGet("https://export.arxiv.org/api/query?id_list=" + id);
            if (xml == null || !xml.contains("<entry>")) return null;
            String entry = xml.substring(xml.indexOf("<entry>"));
            Paper p = new Paper();
            p.title = cleanWs(tag(entry, "title"));
            p.abs = cleanWs(tag(entry, "summary"));
            String pub = tag(entry, "published");
            p.year = pub.length() >= 4 ? pub.substring(0, 4) : "";
            p.venue = "arXiv:" + id;
            p.url = "https://arxiv.org/abs/" + id;
            Matcher m = Pattern.compile("<name>([^<]+)</name>").matcher(entry);
            StringBuilder au = new StringBuilder();
            String firstLast = "paper";
            int n = 0;
            while (m.find() && n < 8) {
                String nm = m.group(1).trim();
                if (n == 0) {
                    String[] parts = nm.split("\\s+");
                    firstLast = parts[parts.length - 1].toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
                }
                if (au.length() > 0) au.append(", ");
                au.append(nm);
                n++;
            }
            p.authors = au.toString();
            p.citekey = (firstLast.isEmpty() ? "arxiv" : firstLast) + p.year + "_" + id.replace(".", "");
            return p;
        } catch (Throwable t) {
            return null;
        }
    }

    static Paper fetchCrossref(String doi) {
        try {
            String raw = httpGet("https://api.crossref.org/works/" + java.net.URLEncoder.encode(doi, "UTF-8"));
            if (raw == null || raw.isEmpty()) return null;
            JSONObject msg = new JSONObject(raw).optJSONObject("message");
            if (msg == null) return null;
            Paper p = new Paper();
            JSONArray titles = msg.optJSONArray("title");
            if (titles != null && titles.length() > 0) p.title = cleanWs(titles.optString(0));
            JSONArray ct = msg.optJSONArray("container-title");
            if (ct != null && ct.length() > 0) p.venue = cleanWs(ct.optString(0));
            p.url = "https://doi.org/" + doi;
            p.abs = cleanWs(msg.optString("abstract", "").replaceAll("<[^>]+>", " "));
            JSONObject issued = msg.optJSONObject("issued");
            if (issued != null) {
                JSONArray dp = issued.optJSONArray("date-parts");
                if (dp != null && dp.length() > 0 && dp.optJSONArray(0) != null && dp.optJSONArray(0).length() > 0) {
                    p.year = String.valueOf(dp.optJSONArray(0).optInt(0));
                }
            }
            JSONArray authors = msg.optJSONArray("author");
            StringBuilder au = new StringBuilder();
            String firstLast = "paper";
            if (authors != null) {
                for (int i = 0; i < Math.min(8, authors.length()); i++) {
                    JSONObject a = authors.optJSONObject(i);
                    if (a == null) continue;
                    String fam = a.optString("family", "").trim(), giv = a.optString("given", "").trim();
                    if (i == 0 && !fam.isEmpty()) firstLast = fam.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
                    if (au.length() > 0) au.append(", ");
                    au.append(giv.isEmpty() ? fam : giv + " " + fam);
                }
            }
            p.authors = au.toString();
            p.citekey = (firstLast.isEmpty() ? "doi" : firstLast) + p.year + "_" + Integrations.slugOf(p.title);
            if (p.citekey.length() > 48) p.citekey = p.citekey.substring(0, 48);
            return p;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String writeObsidian(Paper p) {
        try {
            File dir = new File(Vault.ROOT, "Papers");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, p.citekey + ".md");
            StringBuilder md = new StringBuilder();
            md.append("---\n")
              .append("title: \"").append(p.title.replace("\"", "'")).append("\"\n")
              .append("authors: \"").append(p.authors.replace("\"", "'")).append("\"\n")
              .append("year: ").append(p.year.isEmpty() ? "unknown" : p.year).append("\n")
              .append("venue: \"").append(p.venue.replace("\"", "'")).append("\"\n")
              .append("url: ").append(p.url).append("\n")
              .append("captured: ").append(Vault.today()).append("\n")
              .append("---\n\n")
              .append("# ").append(p.title).append("\n\n")
              .append("**Authors:** ").append(p.authors).append("\n")
              .append("**Venue:** ").append(p.venue).append(" (").append(p.year).append(")\n")
              .append("**Link:** ").append(p.url).append("\n\n")
              .append("## Abstract\n").append(p.abs.isEmpty() ? "_No abstract returned._" : p.abs).append("\n\n")
              .append("## Notes\n- \n");
            FileOutputStream out = new FileOutputStream(f);
            out.write(md.toString().getBytes("UTF-8"));
            out.close();
            return "Saved to Papers/" + p.citekey + ".md";
        } catch (Throwable t) {
            return "Fetched (Obsidian write skipped: " + t.getMessage() + ")";
        }
    }

    private static String tag(String xml, String name) {
        String o = "<" + name + ">", c = "</" + name + ">";
        int a = xml.indexOf(o);
        if (a < 0) return "";
        int b = xml.indexOf(c, a + o.length());
        return b < 0 ? "" : xml.substring(a + o.length(), b);
    }

    private static String cleanWs(String s) { return s == null ? "" : s.replaceAll("\\s+", " ").trim(); }

    private static String httpGet(String u) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(8000);
        conn.setRequestProperty("User-Agent", "TN-HUD/1.0 (Android)");
        if (conn.getResponseCode() != 200) return null;
        BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        for (String line; (line = r.readLine()) != null; ) sb.append(line).append('\n');
        r.close();
        return sb.toString();
    }
}
