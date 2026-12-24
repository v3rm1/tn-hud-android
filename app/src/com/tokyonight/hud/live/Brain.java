package com.tokyonight.hud.live;

import android.content.Context;

import java.util.Calendar;
import java.util.Locale;

/**
 * What the on-device model (Ask) does beyond chatting, all on the phone:
 *   route     a request in plain words becomes one of TN-HUD's own actions (to-do, calendar event, alarm, timer,
 *             a reminder with someone, a Termux command) or a question; the model must answer in a fixed JSON
 *             schema, so it can only pick from these. Nothing runs until you confirm it.
 *   facts     questions about you ("how far did I walk last week?") are answered from a read-only sheet of what
 *             TN-HUD already holds (the daily history, the week in review, learnt routines), and cite it
 *   explain   a notification translated and explained, with the words worth learning
 *   vocab     words from your notifications in the language you are learning, as flash cards
 *   digest    the lock screen's quiet notifications in one sentence (titles only for private ones; secret ones left out)
 */
final class Brain {
    private Brain() { }

    static final String[] INTENTS = {"answer", "data", "todo", "event", "alarm", "timer", "remind", "shell",
            "scene", "focus", "winddown", "escape", "plan", "toggle", "media", "server",
            "open", "call", "text", "navigate", "music", "task", "shop", "unshop", "note", "read", "reply", "level", "claude", "help", "goal"};

    static org.json.JSONObject schema() throws org.json.JSONException {
        org.json.JSONObject p = new org.json.JSONObject();
        p.put("intent", new org.json.JSONObject().put("type", "string").put("enum", new org.json.JSONArray(java.util.Arrays.asList(INTENTS))));
        for (String s : new String[]{"text", "place", "person", "start", "location", "command", "explanation", "when", "app", "dish"}) p.put(s, new org.json.JSONObject().put("type", "string"));
        p.put("control", new org.json.JSONObject().put("type", "string").put("enum", new org.json.JSONArray().put("volume").put("brightness")));
        p.put("name", new org.json.JSONObject().put("type", "string").put("enum", new org.json.JSONArray().put("bed").put("door").put("desk")));
        p.put("setting", new org.json.JSONObject().put("type", "string").put("enum", new org.json.JSONArray(java.util.Arrays.asList(TOGGLES))));
        p.put("on", new org.json.JSONObject().put("type", "boolean"));
        p.put("bought", new org.json.JSONObject().put("type", "boolean"));
        p.put("media", new org.json.JSONObject().put("type", "string").put("enum", new org.json.JSONArray().put("play").put("pause").put("toggle").put("next").put("prev")));
        p.put("check", new org.json.JSONObject().put("type", "string").put("enum", new org.json.JSONArray(java.util.Arrays.asList(Uni.CHECKS))));
        for (String s : new String[]{"minutes", "hour", "minute", "level"}) p.put(s, new org.json.JSONObject().put("type", "integer"));
        return new org.json.JSONObject().put("type", "object").put("properties", p).put("required", new org.json.JSONArray().put("intent"));
    }

    static final String[] TOGGLES = {"wifi", "bluetooth", "mobile_data", "airplane", "battery_saver", "do_not_disturb", "location", "auto_rotate", "torch"};

    static String now() {
        return new java.text.SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.UK).format(new java.util.Date());
    }

    static String places(Context c) {
        StringBuilder b = new StringBuilder("home, work");
        for (Spots.Spot s : Spots.all(c)) if (s.name != null) b.append(", ").append(s.name);
        return b.toString();
    }

    /** the request as {intent, ...}; null when the model gave nothing usable */
    // ---- the home view you asked from (hold the middle of start's app bar): its name and what its lines showed, kept 15 min
    static volatile String viewName, viewLines;
    static volatile long viewAt;

    static void view(String name, String lines) { viewName = name; viewLines = lines; viewAt = System.currentTimeMillis(); }

    /** the home view as context for the model, or "" when none was handed over in the last 15 minutes */
    static String viewNote() {
        String t = viewLines;
        if (t == null || t.isEmpty() || System.currentTimeMillis() - viewAt > 900000L) return "";
        return "The user is looking at the \"" + viewName + "\" view of their home screen. Its lines show now (name: what is written there):\n" + t;
    }

    /** requests whose words leave no doubt, sorted without the model (it would take a few seconds); null when unsure */
    static org.json.JSONObject quick(String said) {
        Object[] r = quickParse(said);
        if (r == null) return null;
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            for (int i = 0; i < r.length; i += 2) o.put((String) r[i], r[i + 1]);
            return o;
        } catch (Throwable t) { return null; }
    }

    /** quick's answer as key, value pairs ("intent", "timer", "minutes", 10), plain Java so it can be tested off the phone */
    static Object[] quickParse(String said) {
        String l = said.toLowerCase(Locale.ROOT).trim().replaceAll("[.!?]+$", "").replaceAll("\\s+", " ");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:(?:set|start) )?(?:an? )?timer (?:for )?(\\d{1,3}) ?(min|mins|minutes?|m|h|hours?|hrs?)$|^(\\d{1,3}) ?(min|mins|minutes?|m|h|hours?|hrs?) timer$").matcher(l);
        if (m.find()) {
            int n = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(3));
            String u = m.group(2) != null ? m.group(2) : m.group(4);
            return new Object[]{"intent", "timer", "minutes", u.startsWith("h") ? n * 60 : n};
        }
        m = java.util.regex.Pattern.compile("^(?:wake me(?: up)?|set (?:an? )?alarm) (\\d{1,3}) ?(?:m|min|mins|minutes?) before (?:my )?(?:first |next )?(?:meeting|event|calendar)$").matcher(l);
        if (m.find()) return new Object[]{"intent", "smart_alarm", "before_min", Integer.parseInt(m.group(1))};
        m = java.util.regex.Pattern.compile("^(?:keep )?note[:,] ?(.{3,400})$").matcher(said.trim().replaceAll("\\s+", " "));
        if (m.find()) return new Object[]{"intent", "note", "text", m.group(1).trim()};
        m = java.util.regex.Pattern.compile("^(?:add )?task[:,] ?(.{3,400})$").matcher(said.trim().replaceAll("\\s+", " "));
        if (m.find()) return new Object[]{"intent", "task", "text", m.group(1).trim()};
        m = java.util.regex.Pattern.compile("^block (\\d{1,3}) ?(?:m|min|mins|minutes?) focus(?: at)? (\\d{1,2})(?:[:.](\\d{2}))? ?(am|pm)?$").matcher(l);
        if (m.find()) {
            int mins = Integer.parseInt(m.group(1));
            int h = Integer.parseInt(m.group(2)), mi = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
            String ap = m.group(4);
            if ("pm".equals(ap) && h < 12) h += 12; else if ("am".equals(ap) && h == 12) h = 0;
            if (h <= 23 && mi <= 59) return new Object[]{"intent", "focus_block", "minutes", mins, "hour", h, "minute", mi};
        }
        m = java.util.regex.Pattern.compile("^(?:(?:set|add) )?(?:an? |my )?alarm (?:for |at )?(\\d{1,2})(?:[:.](\\d{2}))? ?(am|pm)?$|^wake me (?:up )?at (\\d{1,2})(?:[:.](\\d{2}))? ?(am|pm)?$").matcher(l);
        if (m.find()) {
            int o = m.group(1) != null ? 0 : 3;
            int h = Integer.parseInt(m.group(1 + o)), mi = m.group(2 + o) == null ? 0 : Integer.parseInt(m.group(2 + o));
            String ap = m.group(3 + o);
            if ("pm".equals(ap) && h < 12) h += 12; else if ("am".equals(ap) && h == 12) h = 0;
            if (h > 23 || mi > 59) return null;
            return new Object[]{"intent", "alarm", "hour", h, "minute", mi};
        }
        String[][] media = {{"pause", "pause"}, {"pause music", "pause"}, {"play", "play"}, {"play music", "play"}, {"resume", "play"},
                {"next", "next"}, {"next song", "next"}, {"skip", "next"}, {"next track", "next"}, {"previous", "prev"}, {"previous song", "prev"}, {"last song", "prev"}};
        for (String[] x : media) if (l.equals(x[0])) return new Object[]{"intent", "media", "media", x[1]};
        if (l.matches("^(?:help|what can (?:you|i|tn-hud) do|what do you do|commands|what are your commands)$")) return new Object[]{"intent", "help"};
        // ---- whole-phone TN-HUD commands: modes, system/Shizuku, papers, snapshots, scratchpad, DB rail, X-T50, kitchen, brief
        if (l.matches("^(?:mode|modes|active mode|current mode|what mode(?: am i in)?)$")) return new Object[]{"intent", "mode", "mode", "STATUS"};
        if (l.matches("^(?:mode off|clear mode|exit mode|stop mode|turn off mode|no mode)$")) return new Object[]{"intent", "mode", "mode", "OFF"};
        m = java.util.regex.Pattern.compile("^(?:(?:mode|switch to|start|enable|activate) )?(deep work|commute|home evening|photo walk|travel|nightstand)(?: mode)?$").matcher(l);
        if (m.find()) return new Object[]{"intent", "mode", "mode", m.group(1).toUpperCase(Locale.ROOT)};
        if (l.matches("^(?:doctor|run doctor|system health|health check|hud doctor)$")) return new Object[]{"intent", "sysop", "op", "doctor"};
        if (l.matches("^(?:trim caches?|clear caches?|clean caches?)$")) return new Object[]{"intent", "sysop", "op", "trim"};
        if (l.matches("^(?:rebind link|refresh link|reconnect link|fix link)$")) return new Object[]{"intent", "sysop", "op", "rebind"};
        if (l.matches("^(?:(?:set|switch to) )?(60|120) ?hz$")) return new Object[]{"intent", "sysop", "op", l.indexOf("60") >= 0 ? "hz60" : "hz120"};
        if (l.matches("^(?:(?:80%? )?charge guard|protect battery) (on|off)$")) return new Object[]{"intent", "sysop", "op", l.endsWith("on") ? "guard_on" : "guard_off"};
        if (l.matches("^(?:power menu|power sheet|power controls)$")) return new Object[]{"intent", "sysop", "op", "power"};
        m = java.util.regex.Pattern.compile("^(?:capture |save )?paper[: ]+(.{4,160})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "paper", "q", said.trim().replaceFirst("(?i)^(?:capture |save )?paper[:\\s]+", "")};
        if (l.matches("^(?:export snapshot|vault snapshot|backup config|config snapshot|snapshot)$")) return new Object[]{"intent", "snapshot", "how", "export"};
        if (l.matches("^(?:restore snapshot|restore config)$")) return new Object[]{"intent", "snapshot", "how", "restore"};
        if (l.matches("^(?:open )?scratchpad$")) return new Object[]{"intent", "jot", "text", ""};
        m = java.util.regex.Pattern.compile("^(?:jot|quick note)[: ]+(.{2,300})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "jot", "text", said.trim().replaceFirst("(?i)^(?:jot|quick note)[:\\s]+", "")};
        if (l.matches("^(?:next trains?|db departures?|train departures?)$")) return new Object[]{"intent", "rail", "q", ""};
        m = java.util.regex.Pattern.compile("^(?:db|trains?|departures?)(?: from| at)? ([a-z\u00c0-\u017e0-9 .'-]{2,40})$").matcher(l);
        if (m.find() && !l.startsWith("what") && !l.startsWith("when")) return new Object[]{"intent", "rail", "q", m.group(1).trim()};
        if (l.matches("^(?:x-t50|xt50|fuji|film) recipes?$")) return new Object[]{"intent", "photo", "how", "recipes"};
        if (l.matches("^sync (?:x-t50|xt50|fuji|film) recipes?$")) return new Object[]{"intent", "photo", "how", "sync"};
        if (l.matches("^(?:golden hour|blue hour|sunpath|light now)$")) return new Object[]{"intent", "photo", "how", "light"};
        m = java.util.regex.Pattern.compile("^(?:cook|recipe|find recipe)(?: for)? (.{2,50})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "cook", "q", m.group(1).trim()};
        if (l.matches("^(?:daily brief|my brief|morning brief|evening brief|briefing)$")) return new Object[]{"intent", "brief"};
        // ---- privacy kill switch, appops, ad shield
        if (l.matches("^(?:(?:social|privacy) kill switch(?: on)?|lock down social(?: media| apps)?|kill social tracking|strip social(?: media| apps)?)$")) return new Object[]{"intent", "privacy", "how", "kill"};
        if (l.matches("^(?:(?:social|privacy) kill switch off|restore social(?: media| apps)?|unlock social(?: media| apps)?)$")) return new Object[]{"intent", "privacy", "how", "restore"};
        if (l.matches("^(?:block social sensors|social sensor block|block camera audio location|enforce sensor rule)$")) return new Object[]{"intent", "privacy", "how", "sensors_on"};
        if (l.matches("^(?:restore social sensors|unblock social sensors|allow social sensors)$")) return new Object[]{"intent", "privacy", "how", "sensors_off"};
        if (l.matches("^(?:privacy (?:status|audit)|audit (?:social|tracking|privacy))$")) return new Object[]{"intent", "privacy", "how", "audit"};
        m = java.util.regex.Pattern.compile("^(?:allow|grant) ([a-z0-9 ._'-]{2,25}) (camera|mic|microphone|location|gps|clipboard|contacts|background) (?:for )?(\\d{1,3}) ?(?:m|min|mins|minutes?)$").matcher(l);
        if (m.find()) return new Object[]{"intent", "privacy", "how", "grant", "app", m.group(1).trim(), "op", m.group(2), "minutes", Integer.parseInt(m.group(3))};
        m = java.util.regex.Pattern.compile("^(?:strip|lock down) ([a-z0-9 ._'-]{2,25})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "privacy", "how", "lock", "app", m.group(1).trim()};
        m = java.util.regex.Pattern.compile("^restore ([a-z0-9 ._'-]{2,25})$").matcher(l);
        if (m.find() && !m.group(1).equals("snapshot") && !m.group(1).equals("config")) return new Object[]{"intent", "privacy", "how", "unlock", "app", m.group(1).trim()};
        if (l.matches("^(?:ad shield(?: on)?|block(?: targeted)? ads|turn off targeted ads|disable targeted ads|ad shield mullvad)$"))
            return new Object[]{"intent", "adshield", "on", true, "dns", l.indexOf("mullvad") >= 0 ? PrivacyShield.MULLVAD_AD_DNS : ""};
        if (l.matches("^(?:ad shield off|unblock ads|enable targeted ads|allow ads)$")) return new Object[]{"intent", "adshield", "on", false};
        // ---- Gemma system bridges (screen, pilot, inbox triage, dumpsys diagnose, clipboard, vault RAG, EXIF, deep links, routine compiler)
        if (l.matches("^(?:summari[sz]e|explain|translate|read) (?:this |the |my )?screen$|^what'?s on (?:this |my )?screen$")) return new Object[]{"intent", "screen", "q", said.trim()};
        m = java.util.regex.Pattern.compile("^screen[: ]+(.{2,160})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "screen", "q", m.group(1).trim()};
        m = java.util.regex.Pattern.compile("^pilot[: ]+(.{2,160})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "pilot", "q", m.group(1).trim()};
        if (l.matches("^(?:triage inbox|inbox summary|summari[sz]e (?:unread|my unread|messages|my inbox))$")) return new Object[]{"intent", "triage"};
        if (l.matches("^(?:digest notifications|notification digest|summari[sz]e notifications|ghost digest)$")) return new Object[]{"intent", "notif_digest"};
        if (l.matches("^(?:shoot brief|fuji brief|photo brief|x-t50 brief|xt50 brief)$")) return new Object[]{"intent", "shoot_brief"};
        m = java.util.regex.Pattern.compile("^(?:what can i )?cook with (.{2,120})$|^ghost chef[: ]+(.{2,120})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "kitchen_chef", "q", (m.group(1) != null ? m.group(1) : m.group(2)).trim()};
        m = java.util.regex.Pattern.compile("^(?:log )?call note[: ]+(.{3,260})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "call_note", "text", said.trim().replaceFirst("(?i)^(?:log )?call note[:\\s]+", "")};
        if (l.matches("^(?:why is my battery draining|diagnose battery|battery drain cause|wakelocks)$")) return new Object[]{"intent", "diagnose", "kind", "battery"};
        if (l.matches("^(?:why is my phone hot|diagnose thermal|thermal check)$")) return new Object[]{"intent", "diagnose", "kind", "thermal"};
        if (l.matches("^(?:diagnose ram|diagnose memory|why is my phone slow)$")) return new Object[]{"intent", "diagnose", "kind", "mem"};
        if (l.matches("^(?:diagnose wakeups|diagnose alarms)$")) return new Object[]{"intent", "diagnose", "kind", "alarm"};
        m = java.util.regex.Pattern.compile("^dumpsys ([a-z]{3,16})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "diagnose", "kind", m.group(1)};
        if (l.matches("^(?:clipboard|summari[sz]e clipboard|read clipboard)$")) return new Object[]{"intent", "clip", "q", said.trim()};
        m = java.util.regex.Pattern.compile("^(?:clip|clipboard|rewrite clipboard)[: ]+(.{2,160})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "clip", "q", m.group(1).trim()};
        if (l.matches("^(?:rag|memory) (?:sources|stats|status)$")) return new Object[]{"intent", "memory", "how", "rag"};
        if (Smart.parseLeave(l, 0) >= 0 || Replay.when(l, System.currentTimeMillis()) != null || Replay.recall(l) != null || Handoff.parse(l) != null) return new Object[]{"intent", "smart", "q", l};
        if (l.matches("^(?:rag|memory) (?:forget|reset)$")) return new Object[]{"intent", "memory", "how", "ragforget"};
        m = java.util.regex.Pattern.compile("^(?:rag|memory) (on|off) ([a-z ]{2,20})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "memory", "how", "ragmute", "text", m.group(1) + " " + m.group(2).trim()};
        m = java.util.regex.Pattern.compile("^(?:vault|obsidian|rag|search vault for|search obsidian for)[: ]+(.{2,120})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "vault", "q", m.group(1).trim()};
        if (l.matches("^(?:gemma memory|ghost memory|rag status|vault status)$")) return new Object[]{"intent", "memory", "how", "status"};
        m = java.util.regex.Pattern.compile("^(?:remember(?: that)?|save to (?:gemma|ghost) memory)[: ]+(.{3,240})$").matcher(l);
        if (m.find() && !l.startsWith("remember to")) return new Object[]{"intent", "memory", "how", "save", "text", said.trim().replaceFirst("(?i)^(?:remember(?: that)?|save to (?:gemma|ghost) memory)[:\\s]+", "")};
        if (l.matches("^(?:exif stats|photo stats|x-t50 stats|xt50 stats|fuji stats|focal length stats|iso stats)$")) return new Object[]{"intent", "exif", "q", l};
        m = java.util.regex.Pattern.compile("^open (obsidian daily|daily note|wi-?fi settings|bluetooth settings|battery settings|display settings|network settings|private dns|whatsapp .{2,30}|app info .{2,30})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "deep", "q", m.group(1).trim()};
        m = java.util.regex.Pattern.compile("^(?:compile routine|make routine|create routine|automate)[: ]+(.{4,200})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "routine", "q", m.group(1).trim()};
        // ---- GhostSkills (8 RAG + phone workflows)
        if (l.matches("^(?:prep(?: next)? meeting|meeting brief|next meeting brief)$")) return new Object[]{"intent", "meeting_brief", "q", ""};
        m = java.util.regex.Pattern.compile("^(?:prep (?:meeting|call)|meeting brief|brief me on)(?: for| with)? (.{2,80})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "meeting_brief", "q", m.group(1).trim()};
        if (l.matches("^(?:distill (?:today|my day|day)|nightly journal|journal today|distill chronicle)$")) return new Object[]{"intent", "distill"};
        m = java.util.regex.Pattern.compile("^(?:draft reply to|ghost reply|ghost draft) (.{2,50})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "ghost_reply", "person", m.group(1).trim()};
        m = java.util.regex.Pattern.compile("^log research[: ]+(.{3,300})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "research_log", "text", said.trim().replaceFirst("(?i)^log research[:\\s]+", "")};
        m = java.util.regex.Pattern.compile("^(?:research|papers on|vault papers)[: ]+(.{2,120})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "research", "q", m.group(1).trim()};
        if (l.matches("^(?:travel brief|travel copilot|trip brief|travel plan)$")) return new Object[]{"intent", "travel_plan", "q", ""};
        m = java.util.regex.Pattern.compile("^(?:travel brief|travel copilot|trip brief)[: ]+(.{2,100})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "travel_plan", "q", m.group(1).trim()};
        if (l.matches("^(?:habit analysis|sleep analysis|analy[sz]e my sleep|analy[sz]e my habits|correlate my sleep)$")) return new Object[]{"intent", "habit_check", "q", l};
        if (l.matches("^(?:extract bill|extract receipt|extract return|log receipt|screen to ledger|extract ledger)$")) return new Object[]{"intent", "ledger"};
        if (l.matches("^(?:playbooks|list playbooks)$")) return new Object[]{"intent", "playbook_list"};
        m = java.util.regex.Pattern.compile("^(?:run )?playbook[: ]+(.{2,60})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "playbook", "q", m.group(1).trim()};
        m = java.util.regex.Pattern.compile("^(?:make|create|start|write|do|build) (?:me )?(?:a |the )?shopping list (?:for|to make|to cook) (?:a |an |some )?(.{2,60})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "shop", "dish", m.group(1)};
        m = java.util.regex.Pattern.compile("^(?:what do i need|ingredients) (?:for|to make|to cook) (?:a |an |some )?(.{2,60}) (?:on|to) (?:the |my )?shopping(?: list)?$").matcher(l);
        if (m.find()) return new Object[]{"intent", "shop", "dish", m.group(1)};
        if (l.matches("^(?:what'?s|what is|show|read)(?: me)? (?:on )?(?:the |my )?shopping list\\??$")) return new Object[]{"intent", "data"};
        {
            java.util.regex.Matcher hm = java.util.regex.Pattern.compile("^(?:turn )?(?:headphones?|earbuds?|buds) eq (on|off|status)$|^eq (on|off|status)$").matcher(l);
            if (hm.find()) return new Object[]{"intent", "heq", "how", hm.group(1) != null ? hm.group(1) : hm.group(2)};
        }
        if (l.matches("^(?:analy[sz]e|scan) (?:my |the )?(?:music|library|songs|tracks)(?: for (?:keys?|tempo|bpm))?$")) return new Object[]{"intent", "keylib", "how", "start"};
        if (l.matches("^(?:analysis|music analysis|key analysis) status$|^how far is the (?:music )?analysis$")) return new Object[]{"intent", "keylib", "how", "status"};
        if (l.matches("^stop analy[sz]ing(?: (?:my )?music)?$")) return new Object[]{"intent", "keylib", "how", "stop"};
        if (l.matches("^(?:what|which songs?|which tracks?|what songs?|what tracks?) (?:mix|mixes|goes|go|fits?|matches) (?:well )?(?:with|after) (?:this|it|that|the (?:current|playing) (?:song|track))\\??$|^(?:mix|mixes) with (?:this|it)$|^find (?:a )?(?:mix|mixes) (?:for|with) this$")) return new Object[]{"intent", "keylib", "how", "mix"};
        if (SelfTest.asks(l)) return new Object[]{"intent", "selftest"};
        if (Typing.asks(l)) return new Object[]{"intent", "typing"};
        Object[] na = NoteAsk.parse(l);                           // "what did I write about the sourdough starter"
        if (na != null) return na;
        Object[] nl = NoteLog.parse(l);                           // "search notifications for dentist"
        if (nl != null) return nl;
        Object[] dpl = Display.parse(l);                          // "big text", "calm", "normal text"
        if (dpl != null) return dpl;
        if (l.matches("^(?:walk(?:ing)?|run(?:ning)?|jog(?:ging)?) mix$|^(?:a )?mix (?:at|for) my (?:walking |running )?(?:pace|cadence)$|^music (?:at|for) my (?:pace|cadence)$")) return new Object[]{"intent", "keylib", "how", "walk"};
        if (l.matches("^(?:dinner|cooking|kitchen) mix$|^(?:a )?mix (?:for|until|till) (?:dinner|the food|cooking)(?: is ready)?$|^(?:a )?mix that ends (?:when|with) dinner(?: is ready)?$")) return new Object[]{"intent", "keylib", "how", "dinner"};
        java.util.regex.Matcher slm = java.util.regex.Pattern.compile("^(?:build |make |create )?(?:a )?setlist(?: of (\\d{1,2})(?: tracks| songs)?)?$|^setlist (\\d{1,2})$").matcher(l);
        if (slm.find()) return new Object[]{"intent", "keylib", "how", "setlist", "n", slm.group(1) != null ? Integer.parseInt(slm.group(1)) : slm.group(2) != null ? Integer.parseInt(slm.group(2)) : 12};
        Object[] mcr = Macro.parse(l);                            // "record macro bedtime", "run macro bedtime"
        if (mcr != null) return mcr;
        Object[] nc = NetCut.parse(l);                            // "block spotify's network", "unblock spotify"
        if (nc != null) return nc;
        Object[] tr = Trigger.parse(l);                           // "when I plug in, wind down"; "triggers"
        if (tr != null) return tr;
        Object[] sh = Show.parse(l);                              // "show yesterday", "show the day I walked most": the dial scrubs there
        if (sh != null) return sh;
        m = java.util.regex.Pattern.compile("^(?:open|launch|start) (?:the )?(.{2,40}?)(?: app| page)?$").matcher(l);
        if (m.find() && !m.group(1).matches(".*\\b(timer|alarm|focus)\\b.*")) return new Object[]{"intent", "open", "app", m.group(1)};
        m = java.util.regex.Pattern.compile("^(?:call|ring|phone) ([a-z\u00c0-\u017e][a-z\u00c0-\u017e .'-]{1,40})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "call", "person", m.group(1)};
        m = java.util.regex.Pattern.compile("^(?:navigate|directions|take me|get me|route) (?:me )?(?:to |home$)?(.{0,60})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "navigate", "location", l.matches(".*\\bhome$") && m.group(1).isEmpty() ? "home" : m.group(1)};
        m = java.util.regex.Pattern.compile("^(?:add )?(.{2,80}?) to (?:the |my )?shopping(?: list)?$|^(?:buy|we need) (.{2,60})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "shop", "text", m.group(1) != null ? m.group(1) : m.group(2)};
        if (l.matches("^(?:clear|empty|wipe|delete|reset) (?:the |my )?(?:whole )?shopping(?: list)?$")) return new Object[]{"intent", "unshop", "text", "all"};
        m = java.util.regex.Pattern.compile("^(?:remove|delete|take|cross|strike|scratch)(?: off| out)? (.{2,80}?) (?:from|off) (?:the |my )?shopping(?: list)?$").matcher(l);
        if (m.find()) return new Object[]{"intent", "unshop", "text", m.group(1)};
        m = java.util.regex.Pattern.compile("^(?:i )?(?:have )?bought (.{2,60}?)(?: already)?$").matcher(l);
        if (m.find()) return new Object[]{"intent", "unshop", "text", m.group(1), "bought", true};
        m = java.util.regex.Pattern.compile("^(?:set )?(?:the )?(volume|brightness)(?: to)? (\\d{1,3}) ?%?$").matcher(l);
        if (m.find()) return new Object[]{"intent", "level", "control", m.group(1), "level", Math.min(100, Integer.parseInt(m.group(2)))};
        if (l.matches("^(?:read|what are|any) (?:me )?(?:my )?(?:new )?messages\\??$")) return new Object[]{"intent", "read"};
        m = java.util.regex.Pattern.compile("^play (.{2,60})$").matcher(l);
        if (m.find() && !m.group(1).equals("music")) return new Object[]{"intent", "music", "text", m.group(1)};
        m = java.util.regex.Pattern.compile("^ask claude:? (.{4,})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "claude", "text", said.trim().replaceFirst("(?i)^ask claude:?\\s*", "")};
        // ---- Web search, Nearby open places (OSM Overpass), Instant unit/tz/math calc, Shizuku app_op, Timers, Dossier, Bluetooth
        m = java.util.regex.Pattern.compile("^(?:web|web search|search(?: the web)?(?: for)?|look up|google)[: ]+(.{2,160})$").matcher(l);
        if (m.find() && !l.startsWith("search vault") && !l.startsWith("search obsidian") && !l.startsWith("search notifications")) {
            return new Object[]{"intent", "web", "q", said.trim().replaceFirst("(?i)^(?:web|web search|search(?: the web)?(?: for)?|look up|google)[:\\s]+", "")};
        }
        m = java.util.regex.Pattern.compile("^(?:what |which |any )?(shops?|stores?|supermarkets?|groceries|markets?|pharmacies|apotheke|cafes?|coffee|restaurants?|bakeries|atms?|banks?)\\b.*\\b(open|near|nearby|around|hours)\\b.*$|^nearby (shops?|stores?|supermarkets?|groceries|markets?|pharmacies|cafes?|coffee|restaurants?|bakeries|atms?|banks?)$").matcher(l);
        if (m.find()) {
            String kind = m.group(1) != null ? m.group(1) : m.group(3);
            return new Object[]{"intent", "nearby", "kind", kind};
        }
        if (l.matches(".*\\b(open|near me|nearby)\\b.*\\b(shops?|stores?|supermarkets?|markets?|pharmacies|cafes?|restaurants?|bakeries)\\b.*")) {
            java.util.regex.Matcher km = java.util.regex.Pattern.compile("\\b(shops?|stores?|supermarkets?|markets?|pharmacies|cafes?|restaurants?|bakeries)\\b").matcher(l);
            return new Object[]{"intent", "nearby", "kind", km.find() ? km.group(1) : "shop"};
        }
        if (AskWeb.calc(said) != null) return new Object[]{"intent", "calc", "q", said.trim()};
        m = java.util.regex.Pattern.compile("^(force stop|kill app|clear cache|freeze|disable|unfreeze|enable) (?:app )?([a-z0-9 ._'-]{2,32})$").matcher(l);
        if (m.find() && !m.group(2).matches("^(?:wi-?fi|bluetooth|mobile data|airplane|location|auto.?rotate|torch|do not disturb|battery saver|ad shield|ads|targeted ads)$")) {
            String op0 = m.group(1);
            String op = op0.startsWith("force") || op0.startsWith("kill") ? "stop" : op0.startsWith("clear") ? "cache" : (op0.equals("freeze") || op0.equals("disable")) ? "freeze" : "unfreeze";
            return new Object[]{"intent", "app_op", "op", op, "app", m.group(2).trim()};
        }
        if (l.matches("^(?:active|running|list|show|my) (?:kitchen )?timers?$|^timers$")) return new Object[]{"intent", "timers", "how", "list"};
        if (l.matches("^(?:cancel|stop|clear) (?:all )?(?:kitchen )?timers?$")) return new Object[]{"intent", "timers", "how", "cancel"};
        m = java.util.regex.Pattern.compile("^(?:(?:open |show )?(?:the |my )?(?:dossier|profile)(?: of| on| for)?|what do i know about|last time i talked to|when did i last (?:talk|speak|message) (?:to|with)|who is) (.{2,50})$").matcher(l);
        if (m.find() && !m.group(1).matches("^(?:the president|the prime minister|elon|trump|biden).*")) {
            return new Object[]{"intent", "dossier", "q", m.group(1).trim()};
        }
        if (l.matches("^(?:bluetooth devices|bt devices|bt sheet|switch audio|connect earbuds|connect headphones|audio devices)$")) {
            return new Object[]{"intent", "bt"};
        }
        if (l.matches("^(?:(?:set |put |switch )?(?:phone |ringer )?(?:to |on )?)?(?:silent(?: mode)?|mute ringer|ringer silent|ringer off)$")) {
            return new Object[]{"intent", "ringer", "mode", "silent"};
        }
        if (l.matches("^(?:(?:set |put |switch )?(?:phone |ringer )?(?:to |on )?)?(?:vibrate(?: mode)?|vibration(?: mode)?|ringer vibrate)$")) {
            return new Object[]{"intent", "ringer", "mode", "vibrate"};
        }
        if (l.matches("^(?:(?:set |put |switch )?(?:phone |ringer )?(?:to |on )?)?(?:loud(?: mode)?|normal ringer|ring(?: mode)?|sound on|unmute ringer|ringer on|ringer loud)$")) {
            return new Object[]{"intent", "ringer", "mode", "normal"};
        }
        if (l.matches("^(?:ocr|scan image|scan document|scan whiteboard|ocr image)$")) {
            return new Object[]{"intent", "ocr"};
        }
        // a question about the weather or the phone itself, with no request to do something
        boolean question = l.matches("^(what|what's|whats|when|how|how's|hows|is|are|will|do|does|did|am|any|which|where|should|can i)\\b.*") || said.trim().endsWith("?");
        boolean doing = l.matches(".*\\b(set|add|remind|create|schedule|book|turn|switch|start|stop|play|pause|send|text|call|message|plan|meet|run|make|write|tell me a|explain|translate)\\b.*");
        int t = topics(l);
        if (question && !doing && t != ALL && (t & ~(WX | DEVICE | MUSIC | SKY | HEALTH)) == 0) return new Object[]{"intent", "data"};
        return null;
    }

    static org.json.JSONObject route(Context c, String said) throws Exception { return route(c, said, null); }

    /** true only when a message carries an action/phone-data cue; pure general questions skip the 2B JSON router */
    /** loose phrasings with no command word: wishes, plans, worries and states ("I'm heading out", "getting ready for Friday", "too bright in here", "don't let me forget") */
    static final java.util.regex.Pattern LOOSE = java.util.regex.Pattern.compile("\\b(we|we're|let's|lets|going to|gonna|heading|leaving|leave|getting ready|get ready|ready for|prep|prepare|sort out|sort|organi[sz]e|arrange|handle|take care|help me|can you|could you|would you|please|don't forget|dont forget|remember to|make sure|need to|have to|should|want to|wanna|i'd like|trying to|running late|late for|too (?:loud|bright|dark|cold|hot|quiet)|can't|cannot|dinner|lunch|breakfast|trip|travel|pack|party|guests|hosting|having|people|friends|family|monday|tuesday|wednesday|thursday|friday|saturday|sunday|visit|before|after|later|soon|tonight|morning|evening)\\b");

    /** what an instruction points at on the phone: bit 1 the screen in front of Ask ("summarise this page", "what's on screen"), bit 2 the clipboard ("what I copied") */
    static int contextCues(String said) {
        if (said == null) return 0;
        String l = " " + said.toLowerCase(Locale.ROOT).trim() + " ";
        int m = 0;
        if (l.matches(".*\\b(on (?:my |the )?screen|this (?:page|screen|article|post|mail|email|message|thread|text|recipe|photo|picture|site|website|tweet|listing)|these (?:results|comments)|what am i (?:looking at|seeing|reading)|what is this|what's this|read this|summari[sz]e this|translate this|explain this|reply to this)\\b.*")) m |= 1;
        if (l.matches(".*\\b(clipboard|what i copied|what i just copied|the copied|paste)\\b.*")) m |= 2;
        return m;
    }

    /** the steps of a plan from the model's JSON ({"steps":[...]}): one to four of two words or more, else null */
    static String[] parseSteps(String json) {
        if (json == null) return null;
        // plain Java (no org.json), so the checks run against the platform stubs too
        java.util.regex.Matcher arr = java.util.regex.Pattern.compile("\"steps\"\\s*:\\s*\\[(.*?)\\]", java.util.regex.Pattern.DOTALL).matcher(json);
        if (!arr.find()) return null;
        java.util.regex.Matcher q = java.util.regex.Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(arr.group(1));
        java.util.ArrayList<String> out = new java.util.ArrayList<String>();
        while (q.find() && out.size() < 4) {
            String t = q.group(1).replace("\\\"", "\"").replace("\\n", " ").replace("\\\\", "\\").trim();
            if (t.split("\\s+").length >= 2 && !out.contains(t)) out.add(t);
        }
        return out.isEmpty() ? null : out.toArray(new String[0]);
    }

    /** a loose wish broken into steps the router can each take ("get ready for Friday's trip" -> a list, a to-do, the packing page); null if it can't */
    static String[] plan(Context c, String said, String earlier) throws Exception {
        String sys = "You break a phone user's loose wish into one to four short, concrete steps that their phone assistant can each do alone. Each step is one plain imperative sentence of at least two words, in the user's language, using only these abilities:"
                + " set a timer or alarm, add a to-do or a calendar event, add or remove shopping-list items, open an app or one of TN-HUD's pages (" + Actions.titles() + "), call or text someone, get directions, play music,"
                + " switch a setting (wifi, bluetooth, do not disturb, torch, location, auto rotate), set volume or brightness, start a focus session or wind down, keep a note. Never invent times, places or people the user did not give or imply."
                + " If the wish needs none of these, return an empty list. Places they know: " + places(c) + ". Output JSON only: {\"steps\":[\"...\"]}.\n"
                + "Examples:\n\"I'm cooking lasagne tonight\" -> {\"steps\":[\"Add lasagne ingredients to the shopping list\",\"Open the kitchen\",\"Play something for cooking\"]}\n"
                + "\"get me ready for bed\" -> {\"steps\":[\"Start wind down\",\"Turn on do not disturb\",\"Set an alarm for 7:00\"]}\n"
                + "\"what is a roux\" -> {\"steps\":[]}";
        String user = "[" + now() + "]" + (earlier == null || earlier.isEmpty() ? "" : "\nEarlier in this conversation:\n" + earlier + "\nNow the user says:") + "\n" + said;
        org.json.JSONArray m = new org.json.JSONArray()
                .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                .put(new org.json.JSONObject().put("role", "user").put("content", user));
        org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                .put("steps", new org.json.JSONObject().put("type", "array").put("items", new org.json.JSONObject().put("type", "string")))).put("required", new org.json.JSONArray().put("steps"));
        return parseSteps(Ask.complete(c, m, schema, 260));
    }

    static boolean needsRouter(String said) {
        if (said == null) return false;
        String l = " " + said.toLowerCase(Locale.ROOT).trim() + " ";
        if (l.matches(".*\\b(my|me|i|i'm|i've|today|tomorrow|tonight|yesterday|weekend|next week|this week|home|work)\\b.*")) return true;
        if (LOOSE.matcher(l).find()) return true;
        if (l.matches(".*\\b(set|add|remind|create|schedule|book|turn|switch|start|stop|open|launch|call|ring|text|message|send|reply|play|pause|skip|buy|need|bought|got|remove|clear|focus|wind down|escape|plan|meet|shell|termux|command|gpu|server|sweep|claude|volume|brightness|battery|weather|rain|sleep|steps|calendar|alarm|timer|shopping|list|note|todo|to-do|task|bill|parcel|train|bus|flight|photo|x-t50|fuji)\\b.*")) return true;
        return false;
    }

    /** the request routed; earlier: the last exchanges of the conversation ("user: ...\nyou: ..."), so "add those" or
     *  "and tomorrow?" resolve against them; null for none */
    static org.json.JSONObject route(Context c, String said, String earlier) throws Exception {
        org.json.JSONObject q = earlier == null || earlier.isEmpty() || !refersBack(said) ? quick(said) : null;
        if (q != null) return q;
        if (!needsRouter(said) && (earlier == null || earlier.isEmpty() || !refersBack(said))) {
            return new org.json.JSONObject().put("intent", "answer");
        }
        String sys = "You turn a phone user's request into JSON for their launcher." + " Their places: " + places(c) + ".\n"
                + "intent: todo (a to-do; text, and place if tied to one of their places), event (a calendar entry; text = title, start = local ISO time like 2026-12-05T19:00, minutes = length, location),"
                + " alarm (hour, minute), timer (minutes), remind (something to bring up with a person when they next get in touch; person, text),"
                + " shell (a Linux/Termux command they describe; command, explanation),"
                + " scene (an NFC scene: name bed, door or desk), focus (a focus session; minutes), winddown (breathing, then night mode),"
                + " escape (a made-up incoming call to get out of something; minutes until it rings, person = the caller's name if given),"
                + " plan (find free times to meet someone and draft a message; person, when like saturday, tomorrow, weekend, next week),"
                + " toggle (switch a phone setting; setting, on true/false), media (music keys; media),"
                + " server (their university GPU server: is the sweep done, GPU use, failed jobs, disk; check = status, gpu, queue, fail or disk),"
                + " data (a question about their own phone, day or surroundings: weather, rain, sun, sleep, steps, screen time, walks, battery, storage, network, Bluetooth, music, alarms, routines, calendar, what is on, free time today, whether something fits before something else, when to leave, photos taken, the next bus or departure, aurora, satellites),"
                + " open (open an app, or one of TN-HUD's own pages and actions: " + Actions.titles() + "; app = its name), call (phone someone; person), text (write someone a message; person, text = the message),"
                + " navigate (directions; location, e.g. home, work or an address), music (play music in Samsung Music; text = a song, artist, album or mood like calm),"
                + " task (a to-do for Google Tasks; text), shop (ONLY when the user explicitly asks to ADD groceries or any thing to buy (household, tools, pharmacy, tech, clothes, gifts) to their shopping list; keep a kind word the user gives, like \"pharmacy: ibuprofen\" — NEVER for questions about physical stores or what is open; text = the items, comma separated; or dish = a meal to buy the ingredients of),"
                + " unshop (take things off the shopping list: bought, no longer needed, or clear it; text = the items, comma separated, or all; bought = true if they got or bought them), note (a note to keep; text),"
                + " read (read out their latest messages; person if only from one), reply (answer the latest message from someone; person, text),"
                + " level (set volume or brightness; control, level 0 to 100), claude (hand the question to the Claude app; text = the question),"
                + " help (what TN-HUD or you can do), goal (a loose or broad wish that needs several of the above, like getting ready for something; ONLY when no single intent above fits), answer (anything else: a general question or chat). Only use fields that apply. Output JSON only."
                + (viewNote().isEmpty() ? "" : " They asked from their home screen's \"" + viewName + "\" view: a question about what it shows (a line, the weather, what is next) is data.");
        sys += "\n" + ROUTE_EXAMPLES;
        // the system text stays the same from request to request (the model's process keeps it read in); the time and
        // the conversation so far go with the request
        String user = "[" + now() + "]" + (earlier == null || earlier.isEmpty() ? "" : "\nEarlier in this conversation:\n" + earlier + "\nNow the user says:") + "\n" + said;
        org.json.JSONArray m = new org.json.JSONArray()
                .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                .put(new org.json.JSONObject().put("role", "user").put("content", user));
        String out = Ask.complete(c, m, schema(), 200);
        try { return sanitizeRoute(said, new org.json.JSONObject(out)); } catch (Throwable t) { return null; }
    }

    /** Guardrail against small-model intent misfires (e.g. "what shops are open near me" -> intent:"shop") */
    static org.json.JSONObject sanitizeRoute(String said, org.json.JSONObject r) {
        if (r == null || said == null) return r;
        String in = r.optString("intent", "");
        String l = said.toLowerCase(Locale.ROOT).trim();
        if ("shop".equals(in) || "unshop".equals(in)) {
            boolean explicitList = l.indexOf("shopping") >= 0 || l.indexOf("buy") >= 0 || l.indexOf("add ") >= 0
                    || l.indexOf("need ") >= 0 || l.indexOf("ingredients") >= 0 || l.indexOf("bought") >= 0
                    || l.indexOf("got the") >= 0 || l.indexOf("remove ") >= 0 || l.indexOf("clear ") >= 0;
            boolean asksOpenOrPlace = l.indexOf("open") >= 0 || l.indexOf("near") >= 0 || l.indexOf("where") >= 0
                    || l.indexOf("hours") >= 0 || l.indexOf("closing") >= 0 || l.startsWith("what ") || l.startsWith("which ");
            String dish = r.optString("dish", "").trim().toLowerCase(Locale.ROOT);
            boolean badDish = dish.equals("now") || dish.equals("today") || dish.equals("open") || dish.equals("near") || dish.equals("me") || dish.equals("shops") || dish.equals("shop");
            if ((!explicitList && asksOpenOrPlace) || badDish) {
                try { return new org.json.JSONObject().put("intent", "answer"); } catch (Throwable ignored) { }
            }
        }
        if ("open".equals(in) && (l.startsWith("what ") || l.startsWith("which ") || l.startsWith("are ") || l.startsWith("is ") || l.endsWith("?"))) {
            try { return new org.json.JSONObject().put("intent", "answer"); } catch (Throwable ignored) { }
        }
        return r;
    }

    /** a request that leans on what came before ("add those", "that", "it", "and tomorrow?", "same for", "also") */
    static boolean refersBack(String said) {
        return (" " + said.toLowerCase(Locale.ROOT) + " ").matches(".*\\b(those|these|that|them|it|the same|same for|also|too|instead|again|and tomorrow|and today|what about|how about|the list|the recipe|the first|the second|the last one)\\b.*");
    }

    /** a few requests and their JSON: a small model follows examples better than a list of rules */
    static final String ROUTE_EXAMPLES = "Examples:\n"
            + "\"make a shopping list for lasagne\" -> {\"intent\":\"shop\",\"dish\":\"lasagne\"}\n"
            + "\"we need milk, eggs and two onions\" -> {\"intent\":\"shop\",\"text\":\"milk, eggs, onions\"}\n"
            + "\"what's on my shopping list\" -> {\"intent\":\"data\"}\n"
            + "\"got the bread\" -> {\"intent\":\"unshop\",\"text\":\"bread\",\"bought\":true}\n"
            + "\"show me the peaks around here\" -> {\"intent\":\"open\",\"app\":\"Peak finder\"}\n"
            + "\"what should I cook tonight\" -> {\"intent\":\"open\",\"app\":\"Groceries\"}\n"
            + "\"put on something for cooking\" -> {\"intent\":\"music\",\"text\":\"something for cooking\"}\n"
            + "\"can I fit the gym in before dinner\" -> {\"intent\":\"data\"}\n"
            + "\"remind me to call the bank at 3\" -> {\"intent\":\"todo\",\"text\":\"call the bank at 15:00\"}\n"
            + "\"what is a roux\" -> {\"intent\":\"answer\"}\n"
            + "\"I'm hosting five people on Saturday\" -> {\"intent\":\"goal\"}\n"
            + "\"get me ready for the trip\" -> {\"intent\":\"goal\"}\n"
            + "\"what shops are open now near me?\" -> {\"intent\":\"answer\"}\n"
            + "\"shops open near me\" -> {\"intent\":\"answer\"}\n"
            + "(after a list of things to buy) \"add those\" -> {\"intent\":\"shop\",\"text\":\"the things from that list, comma separated\"}";

    /** a read-only sheet of what TN-HUD knows about you, for "data" questions */
    static String facts(Context c) { return facts(c, ALL); }

    // what a data question is about, from its words, so the model reads only those figures (a phone reads its prompt slowly)
    static final int WX = 1, DEVICE = 2, MUSIC = 4, SKY = 8, HEALTH = 16, CAL = 32, TRAVEL = 64, HABITS = 128, PLAN = 256, PHOTO = 512, ALL = 1023;
    static final String[][] TOPIC_WORDS = {
            {"weather", "rain", "umbrella", "wear", "coat", "temperature", "warm", "cold", " hot", "wind", "snow", "sunny", "sunrise", "sunset", "sunshine", "forecast", "degrees", "jacket", "humid", "air quality", "storm", "cloud"},
            {"battery", "charg", "storage", "space", "network", "wifi", "wi-fi", "signal", "vpn", "bluetooth", "headphone", "earbud", "buds", "ringer", "silent", "volume", "do not disturb", "power sav", "phone", "mode", "deep work", "shield", "distraction", "blocked", "thermal", "temp", "guard", "protect", "unread", "inbox", "vip"},
            {"music", "song", "playing", "track", "artist", "album", "listening"},
            {"aurora", "northern lights", "kp", "iss", "satellite", "space station", "starlink", "stars", "sky", "moon"},
            {"sleep", "slept", "bed", "steps", "walk", "screen time", "daylight", "outside", "week", "unlock", "active", "tired"},
            {"calendar", "meeting", "event", "appointment", "schedule", "agenda", "busy", "free", "what's on", "whats on", "plans", "anything on", "have on",
                    "bin", "rubbish", "trash", "garbage", "recycling", "collection", "shopping", "groceries", "buy", "get from the shop", "bill", "due", "pay ", "invoice", "debit", "spent", "spend", "money", "return", "parcel", "order"},
            {"bus", "train", "tram", "metro", "departure", "leave", "commute", "trip", "pack", "travel", "holiday", "stop", "ferry", "get to", "home", "work", "late"},
            {"usually", "routine", "habit", "normally", "learnt", "learned", "pattern", "often"},
            {" fit ", "fit in", "squeeze", "time for", "time to", "before ", "free time", "a gap", "leave by", "when should i leave", "when do i leave", "when to leave", "to-do", "todo", "task", "plan my", "my day", "obsidian", "vault"},
            {"photo", "picture", "camera", "shot", "x-t50", "fuji", " pics"}};

    static int topics(String q) {
        String l = " " + q.toLowerCase(Locale.ROOT) + " ";
        int m = 0;
        for (int i = 0; i < TOPIC_WORDS.length; i++) for (String w : TOPIC_WORDS[i]) if (l.contains(w)) { m |= 1 << i; break; }
        return m == 0 ? ALL : m;
    }

    /** photos taken (the camera folders and imported ones: any image with a date taken), today, this week and last week */
    static String photos(Context c) {
        String perm = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : "android.permission.READ_EXTERNAL_STORAGE";
        if (c.checkSelfPermission(perm) != 0) return "Photos: no access to them\n";
        long day = Days.start(Days.day(System.currentTimeMillis()));
        java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(day);
        k.add(java.util.Calendar.DAY_OF_YEAR, -((k.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7));
        long week = k.getTimeInMillis(), last = week - 7 * 86400000L;
        int td = 0, wk = 0, lw = 0; java.util.HashMap<String, Integer> cams = new java.util.HashMap<String, Integer>();
        android.database.Cursor q = null;
        try {
            q = c.getContentResolver().query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[]{"datetaken", "bucket_display_name"},
                    "datetaken >= ?", new String[]{String.valueOf(last)}, null);
            while (q != null && q.moveToNext()) {
                long t = q.getLong(0);
                if (t >= day) td++;
                if (t >= week) { wk++; String bk = q.getString(1); if (bk != null) cams.put(bk, (cams.containsKey(bk) ? cams.get(bk) : 0) + 1); } else lw++;
            }
        } finally { if (q != null) q.close(); }
        StringBuilder b = new StringBuilder("Photos taken: today ").append(td).append(", this week ").append(wk).append(", last week ").append(lw);
        if (!cams.isEmpty()) {
            b.append("; this week by folder: ");
            int n = 0; for (java.util.Map.Entry<String, Integer> e : cams.entrySet()) { if (n++ > 0) b.append(", "); b.append(e.getKey()).append(' ').append(e.getValue()); }
        }
        return b.append('\n').toString();
    }

    static String facts(Context c, int t) {
        StringBuilder b = new StringBuilder("Today is " + now() + ".\n");
        b.append(live(c, t));
        if ((t & HEALTH) != 0) {
        b.append("Daily history (date: bedtime, sleep, steps, screen time, daylight):\n");
        String[] rows = Prefs.of(c).getString("bdHist", "").split(";");
        for (int i = Math.max(0, rows.length - 21); i < rows.length; i++) {
            String[] f = rows[i].split(":");
            if (f.length < 6) continue;
            try {
                float bed = Float.parseFloat(f[1]), sl = Float.parseFloat(f[2]), st = Float.parseFloat(f[3]), sc = Float.parseFloat(f[4]), li = Float.parseFloat(f[5]);
                b.append(f[0]).append(": ")
                        .append(bed >= 0 ? Learn.hm(Math.round(bed)) : "?").append(", ")
                        .append(sl >= 0 ? Report.hm(Math.round(sl)) : "?").append(", ")
                        .append(st >= 0 ? Math.round(st) + " steps" : "? steps").append(", ")
                        .append(sc >= 0 ? Report.hm(Math.round(sc)) : "?").append(", ")
                        .append(li >= 0 ? Report.hm(Math.round(li)) : "?").append('\n');
            } catch (NumberFormatException ignored) { }
        }
        b.append("Week in review (this week, change against last week):\n");
        for (String[] r : Report.week(c)) b.append(r[0]).append(": ").append(r[1]).append(r.length > 2 && !r[2].isEmpty() ? " (" + r[2] + ")" : "").append('\n');
        try { b.append("Walked today: ").append(String.format(Locale.US, "%.1f km", Outside.walked(c))).append('\n'); } catch (Throwable ignored) { }
        }
        if ((t & (PLAN | CAL | TRAVEL)) != 0) try { b.append(DayPlan.facts(c, HudBus.data)); } catch (Throwable ignored) { }
        if ((t & PHOTO) != 0) try { b.append(photos(c)); } catch (Throwable ignored) { }
        if ((t & DEVICE) != 0) try { String fc = Report.forecast(c, HudBus.data); if (fc != null) b.append("Battery forecast: ").append(fc).append('\n'); } catch (Throwable ignored) { }
        if ((t & TRAVEL) != 0) try {
            Calendar k = Calendar.getInstance();
            int t1 = Learn.trip(c, "home", "work", k.getTimeInMillis()), t2 = Learn.trip(c, "work", "home", k.getTimeInMillis());
            if (t1 > 0) b.append("Usual trip home to work now: ").append(t1).append(" min\n");
            if (t2 > 0) b.append("Usual trip work to home now: ").append(t2).append(" min\n");
        } catch (Throwable ignored) { }
        if ((t & CAL) != 0) b.append("Calendar, the next 7 days:\n").append(calendar(c));
        if ((t & TRAVEL) != 0) try {
            if (Transit.stop != null && System.currentTimeMillis() - Transit.fetchedAt < 15 * 60000L) {
                b.append(Transit.destLabel != null ? "Connections from the nearest stop, " : "Departures from the nearest stop, ").append(Transit.stop).append(" (").append(Math.round(Transit.stopM)).append(" m away, ").append(Transit.walkMin(Transit.stopM)).append(" min on foot)").append(Transit.destLabel != null ? " to " + Transit.destLabel + ", with arrival times" : "").append(":\n");
                java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", Locale.UK);
                int n = 0;
                for (Transit.Dep d : Transit.deps) { if (n++ >= 10) break; b.append(hm.format(new java.util.Date(d.at))).append(' ').append(d.mode == null ? "" : d.mode + " ").append(d.line).append(" to ").append(d.dest).append(d.delay > 0 ? " (" + d.delay + " min late)" : "").append(d.arr > 0 ? ", arrives " + hm.format(new java.util.Date(d.arr)) + (d.changes > 0 ? " with " + d.changes + " change" + (d.changes > 1 ? "s" : "") : "") : "").append('\n'); }
            } else b.append("Departures: none known right now (only near a stop in Norway or Baden-W\u00fcrttemberg).\n");
        } catch (Throwable ignored) { }
        if ((t & (HABITS | TRAVEL)) != 0) b.append("What has been learnt:\n").append(Learn.summary(c));
        String pv = viewNote();
        if (!pv.isEmpty()) b.append('\n').append(pv);
        return b.toString();
    }

    /** what the phone shows right now (HudBus.data, filled by the sampler): weather, battery, sound, network, devices, music, alarm, sky */
    static String live(Context c, int t) {
        HudRenderer.Data d = HudBus.data;
        if (d == null) return "";
        StringBuilder b = new StringBuilder("Right now:\n");
        try {
            if ((t & WX) == 0) { }
            else if (!Float.isNaN(d.wxTemp)) {
                b.append("Weather").append(d.wxCity == null ? "" : " in " + d.wxCity).append(": ").append(Math.round(d.wxTemp)).append(" \u00b0C");
                if (d.wxCode >= 0) b.append(", ").append(MetroStart.wmo(d.wxCode));
                if (!Float.isNaN(d.wxHi) && !Float.isNaN(d.wxLo)) b.append(", today ").append(Math.round(d.wxLo)).append(" to ").append(Math.round(d.wxHi)).append(" \u00b0C");
                if (!Float.isNaN(d.wxWind)) b.append(", wind ").append(Math.round(d.wxWind)).append(" m/s");
                if (d.wxRh >= 0) b.append(", humidity ").append(d.wxRh).append(" %");
                if (d.aqi >= 0) b.append(", air quality index ").append(d.aqi);
                if (d.wxUpd > 0) b.append(" (as of ").append(Days.hm(d.wxUpd)).append(')');
                b.append('\n');
                if (d.lkRain != null && !d.lkRain.isEmpty()) b.append("Rain: ").append(d.lkRain).append('\n');
                if (d.dryAt > 0) b.append("Raining now, dry from ").append(Days.hm(d.dryAt)).append('\n');
                if (d.hrT != null && d.hrTemp != null) {
                    b.append("Next hours (time: \u00b0C, chance of rain):");
                    long now = System.currentTimeMillis(); int n = 0;
                    for (int i = 0; i < d.hrT.length && n < 12; i++) {
                        if (d.hrT[i] < now - 3600000L) continue;
                        b.append(' ').append(Days.hm(d.hrT[i])).append(": ").append(Math.round(d.hrTemp[i]));
                        if (d.hrPop != null && i < d.hrPop.length) b.append(", ").append(Math.round(d.hrPop[i])).append(" %");
                        b.append(';'); n++;
                    }
                    b.append('\n');
                }
                if (d.lkSun != null) b.append(d.lkSunLabel == null ? "Sun" : d.lkSunLabel).append(": ").append(d.lkSun).append('\n');
            } else b.append("Weather: not known yet\n");
            if ((t & DEVICE) != 0) {
            b.append("Battery: ").append(d.battery).append(" %").append(d.charging ? ", charging" + (d.plug == null ? "" : " (" + d.plug + ")") : "")
                    .append(d.fullInMs > 0 ? ", full in " + Report.hm(Math.round(d.fullInMs / 60000f)) : "")
                    .append(Float.isNaN(d.tempC) ? "" : ", " + Math.round(d.tempC) + " \u00b0C").append(d.saver ? ", power saving on" : "").append('\n');
            String am = ModeEngine.active(c);
            b.append("HUD mode: ").append(am == null || am.isEmpty() ? "none" : am);
            if (FocusTimer.running(c)) b.append(", focus timer ").append(Math.max(1, (FocusTimer.until(c) - System.currentTimeMillis() + 30000L) / 60000L)).append(" min left");
            int blk = FocusShield.blockedToday(c);
            if (blk > 0) b.append(", Focus Shield blocked ").append(blk).append(" distractions today");
            b.append('\n');
            int guard = android.provider.Settings.Global.getInt(c.getContentResolver(), "protect_battery", -1);
            if (guard >= 0) b.append("80% charge guard: ").append(guard > 0 ? "on" : "off").append('\n');
            b.append("Privacy Shield: social kill switch ").append(PrivacyShield.socialKilled(c) ? "ON" : "OFF")
                    .append(", Ad Shield ").append(PrivacyShield.adShieldOn(c) ? "ON" : "OFF").append('\n');
            int unread = 0; StringBuilder vips = new StringBuilder();
            for (int i = 0; i < Link.nPkg.length && i < Link.nTitle.length; i++) {
                if (!HomeData.comms(i)) continue;
                unread++;
                if (Vip.is(c, Link.nTitle[i])) {
                    if (vips.length() > 0) vips.append(", ");
                    vips.append(Link.nTitle[i]);
                }
            }
            b.append("Unread messages in Inbox: ").append(unread).append(vips.length() > 0 ? " (VIP: " + vips + ")" : "").append('\n');
            b.append("Storage free: ").append(d.free >> 30).append(" of ").append(d.total >> 30).append(" GB\n");
            if (d.net != null) b.append("Network: ").append(d.net).append(d.carrier == null ? "" : ", " + d.carrier).append(d.vpn ? ", VPN on" : "").append('\n');
            if (d.ringer != null) b.append("Sound: ").append(d.ringer).append(d.dnd ? ", do not disturb on" : "").append('\n');
            if (d.btN > 0) {
                b.append("Bluetooth devices:");
                for (int i = 0; i < d.btN && i < d.btName.length; i++) b.append(' ').append(d.btName[i]).append(d.btLvl[i] >= 0 ? " " + d.btLvl[i] + " %" : "").append(';');
                b.append('\n');
            }
            }
            if ((t & (MUSIC | DEVICE)) != 0 && d.mActive && d.mTitle != null) b.append(d.mPlaying ? "Playing: " : "Paused: ").append(d.mTitle).append(d.mArtist == null ? "" : " by " + d.mArtist).append('\n');
            if ((t & (DEVICE | CAL | HEALTH)) != 0 && d.alarmAt > 0) b.append("Next alarm: ").append(new java.text.SimpleDateFormat("EEE HH:mm", Locale.UK).format(new java.util.Date(d.alarmAt))).append('\n');
            if ((t & HEALTH) != 0 && d.steps >= 0) b.append("Steps today: ").append(d.steps).append(", unlocks today: ").append(d.unlocks).append('\n');
            if ((t & SKY) != 0 && !Double.isNaN(d.kp)) b.append("Geomagnetic Kp: ").append(String.format(Locale.US, "%.1f", d.kp)).append(d.aurWhy == null ? "" : ", aurora: " + d.aurWhy).append('\n');
            if ((t & SKY) != 0) for (Sat.Pass p : d.pass) if (p != null && p.rise > System.currentTimeMillis())
                b.append("Next ").append(p.label).append(" pass: ").append(new java.text.SimpleDateFormat("EEE HH:mm", Locale.UK).format(new java.util.Date(p.rise)))
                        .append(String.format(Locale.US, ", highest %.0f\u00b0", p.maxEl)).append('\n');
            if ((t & WX) != 0) { String w = Wear.line(d); if (w != null) b.append("What to wear today: ").append(w).append('\n'); }
            if ((t & (CAL | TRAVEL)) != 0) { String tr = Trips.facts(c); if (tr != null) b.append(tr).append('\n'); }
            if ((t & CAL) != 0) for (String s : new String[]{Bins.facts(c), Shopping.facts(c), Bills.facts(c), Spend.facts(c), Returns.facts(c)}) if (s != null) b.append(s).append('\n');
            if ((t & (PLAN | CAL)) != 0) {
                java.util.ArrayList<String> vt = Vault.todos(c);
                if (vt != null && !vt.isEmpty()) {
                    b.append("Obsidian open tasks (").append(vt.size()).append("): ");
                    for (int i = 0; i < vt.size() && i < 6; i++) { if (i > 0) b.append("; "); b.append(vt.get(i)); }
                    b.append('\n');
                }
            }
        } catch (Throwable ignored) { }
        return b.toString();
    }

    /** what Ask can do here, for plain answers ("what can you do") */
    static final String SELF = "You are Ask, the assistant in TN-HUD, the launcher on the user's phone, running on the phone itself; nothing leaves it."
            + " Besides answering questions you can: answer from the phone's own figures (weather, battery, sleep, steps, screen time, calendar, the next departures, music, alarms, the sky),"
            + " add to-dos, calendar entries, alarms, timers and reminders for a person, switch phone settings, control music, start a focus session or wind-down,"
            + " find free times to meet someone, check their university GPU server and suggest Termux commands. Be brief.";

    /** the calendar's next seven days, one line an event */
    static String calendar(Context c) {
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) return "(no calendar permission)\n";
        StringBuilder b = new StringBuilder();
        android.database.Cursor k = null;
        try {
            long now = System.currentTimeMillis();
            android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(u, now - 3600000L); android.content.ContentUris.appendId(u, now + 7 * 86400000L);
            k = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN,
                    android.provider.CalendarContract.Instances.END, android.provider.CalendarContract.Instances.ALL_DAY, android.provider.CalendarContract.Instances.EVENT_LOCATION},
                    null, null, android.provider.CalendarContract.Instances.BEGIN);
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE d MMM HH:mm", Locale.UK), d = new java.text.SimpleDateFormat("EEE d MMM", Locale.UK);
            int n = 0;
            while (k != null && k.moveToNext() && n++ < 40) {
                boolean all = k.getInt(3) != 0;
                b.append(all ? d.format(new java.util.Date(k.getLong(1))) + " (all day)" : f.format(new java.util.Date(k.getLong(1))) + "\u2013" + Days.hm(k.getLong(2)))
                        .append(": ").append(k.getString(0)).append(k.getString(4) == null || k.getString(4).isEmpty() ? "" : " at " + k.getString(4)).append('\n');
            }
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
        return b.length() == 0 ? "(nothing)\n" : b.toString();
    }

    static String factsPrompt(Context c, String q) {
        return "Answer the user's question about themselves using only these figures from their phone. Quote the numbers you use; "
                + "if the figures don't answer it, say what is missing. Be brief.\n\n" + facts(c, topics(q));
    }

    static String explainPrompt(Context c) {
        return "The user is learning " + lang(c) + " and reads in English. For the message they give: translate it into English, "
                + "then list up to five useful words or phrases from it (with the article for nouns and the English meaning), "
                + "then one short note on grammar if something stands out. If the message is already English, just explain it plainly. Be brief.";
    }

    static String lang(Context c) {
        String[] L = {"German", "Norwegian", "French", "Spanish"};
        return L[Math.max(0, Math.min(L.length - 1, Prefs.of(c).getInt("askLang", 0)))];
    }

    /** up to six words in the language being learnt, from the words seen in notifications: [{word, meaning, example}] */
    static org.json.JSONArray vocab(Context c) throws Exception {
        java.util.ArrayList<String> w = Habits.wordList(c, 120);
        String sys = "From this list of words seen in the user's phone notifications, pick up to six " + lang(c) + " words worth learning "
                + "(skip names, brands, English words and very common words). For each: the word as a learner should learn it "
                + "(nouns with their article), its English meaning, and a short simple example sentence in " + lang(c) + ". Output JSON only.";
        org.json.JSONObject item = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                .put("word", new org.json.JSONObject().put("type", "string")).put("meaning", new org.json.JSONObject().put("type", "string"))
                .put("example", new org.json.JSONObject().put("type", "string"))).put("required", new org.json.JSONArray().put("word").put("meaning"));
        org.json.JSONObject sch = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                .put("cards", new org.json.JSONObject().put("type", "array").put("items", item))).put("required", new org.json.JSONArray().put("cards"));
        org.json.JSONArray m = new org.json.JSONArray()
                .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                .put(new org.json.JSONObject().put("role", "user").put("content", android.text.TextUtils.join(", ", w)));
        org.json.JSONObject o = new org.json.JSONObject(Ask.complete(c, m, sch, 600));
        return o.optJSONArray("cards") == null ? new org.json.JSONArray() : o.getJSONArray("cards");
    }

    // ---------------------------------------------------------------- the lock screen's digest in words

    static volatile String digestKey, digestLine;
    static volatile boolean digesting;
    static volatile long digestTried;

    /** one sentence for the quiet notifications listed (indexes into Link); null until worked out */
    static String digest(final Context c, final java.util.List<Integer> quiet) {
        if (c == null || quiet == null || quiet.size() < 2 || !Ask.on(c) || !Prefs.of(c).getBoolean("askDigest", false)) return null;
        StringBuilder k = new StringBuilder();
        for (int i : quiet) if (i < Link.nKey.length) k.append(Link.nKey[i]).append('\u0001').append(i < Link.nWhen.length ? Link.nWhen[i] : 0).append('\n');
        final String key = k.toString();
        if (key.equals(digestKey)) return digestLine;
        if (digesting || System.currentTimeMillis() - digestTried < 5 * 60000L) return null;   // a failed try waits five minutes
        digestTried = System.currentTimeMillis();
        digesting = true;
        final StringBuilder list = new StringBuilder();
        for (int i : quiet) {
            if (i >= Link.nKey.length || Link.hiddenOnLock(c, i)) continue;    // secret or hidden on the lock screen: left out
            String app = i < Link.nApp.length ? Link.nApp[i] : "", t = Moments.str(Link.nTitle, i), x = Moments.str(Link.nText, i);
            boolean priv = i < Link.nVis.length && Link.nVis[i] == 0;
            list.append("- ").append(app).append(": ").append(t).append(priv ? "" : " — " + x).append('\n');
        }
        Bg.thread(new Runnable() { public void run() {
            String out = null;
            try {
                if (list.length() > 0 && Ask.blocker(c) == null) {
                    Ask.ensure(c, false);                                // the switch says the model may start for this (background: 5 minutes)
                    for (int t = 0; t < 90 && Ask.health() != 200; t++) Thread.sleep(1000);
                    org.json.JSONArray m = new org.json.JSONArray()
                            .put(new org.json.JSONObject().put("role", "system").put("content", "Summarise these phone notifications in one short sentence of at most 18 words, grouping similar ones and keeping times and numbers. No preamble."))
                            .put(new org.json.JSONObject().put("role", "user").put("content", list.toString()));
                    out = Ask.complete(c, m, null, 60).trim().replace('\n', ' ');
                }
            } catch (Throwable ignored) { }
            if (out != null && !out.isEmpty()) { digestLine = out; digestKey = key; }
            digesting = false;
            MetroLock.kickNow();
        } }).start();
        return null;
    }
}
