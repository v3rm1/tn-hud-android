package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import java.util.ArrayList;
import java.util.Locale;

/**
 * What Ask does once a request is understood, a method for each kind: to-dos, events, alarms, messages, the phone's switches,
 * music, notes, the vault and what the bridges to the system answer. act() picks the one; it says true when the turn is dealt
 * with. The conversation itself, its screen and its voice are AskAct's (talk).
 */
final class AskDo {
    private final AskAct talk;
    AskDo(AskAct talk) { this.talk = talk; }

    /** the ingredients of a dish onto the shopping list: from a saved recipe of that name, else the model's list; the
     *  staples (salt, pepper, oil, water) and what the pantry holds are left off */
    String shopFor(String dish) {
        ArrayList<String> want = new ArrayList<String>();
        String from = null, dk = dish.toLowerCase(Locale.ROOT);
        try {
            for (Recipe rc : Recipe.all(talk)) if (rc.name != null && (rc.name.toLowerCase(Locale.ROOT).contains(dk) || dk.contains(rc.name.toLowerCase(Locale.ROOT)))) {
                for (String ing : rc.ingredients) want.add(Recipe.item(ing));
                from = rc.name; break;
            }
        } catch (Throwable ignored) { }
        if (want.isEmpty()) {
            try {
                talk.state = "LISTING WHAT " + dish.toUpperCase(Locale.getDefault()) + " NEEDS\u2026"; talk.redraw();
                org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                        .put("items", new org.json.JSONObject().put("type", "array").put("items", new org.json.JSONObject().put("type", "string"))))
                        .put("required", new org.json.JSONArray().put("items"));
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", "List the ingredients to buy for a home-cooked dish for two to four people: "
                                + "one plain item per entry (\"onions\", \"minced beef\", \"lasagne sheets\"), no amounts, no steps, at most 15. British English. Output JSON only: items."))
                        .put(new org.json.JSONObject().put("role", "user").put("content", dish));
                org.json.JSONArray a = new org.json.JSONObject(Ask.complete(talk, m, schema, 200)).optJSONArray("items");
                for (int i = 0; a != null && i < a.length() && i < 20; i++) want.add(a.optString(i));
            } catch (Throwable e) { return "Couldn't list what " + dish + " needs: " + e.getMessage(); }
            finally { talk.state = null; }
        }
        ArrayList<String> have = new ArrayList<String>();
        for (String[] p : Pantry.items(talk)) have.add(Pantry.norm(p[0]));
        StringBuilder added = new StringBuilder(), skipped = new StringBuilder();
        for (String w : want) {
            String it = w == null ? "" : w.trim();
            if (it.isEmpty()) continue;
            if (Pantry.staple(it) || Pantry.have(it, have)) { skipped.append(skipped.length() > 0 ? ", " : "").append(it); continue; }
            if (Shopping.add(talk, it, "")) added.append(added.length() > 0 ? ", " : "").append(it);
        }
        if (added.length() == 0) return "Nothing to add for " + dish + (skipped.length() > 0 ? ": you have " + skipped : "");
        return "Shopping list for " + (from != null ? from + " (your recipe)" : dish) + ": " + added + (skipped.length() > 0 ? ". Left off, you have them: " + skipped : "");
    }

    /** an action from the router: described, and run only on DO IT; false when it isn't one */
    boolean act(final AskAct.Turn t, org.json.JSONObject r, String in) {
        if (r == null) return false;
        final Context c = talk;
        final String text = r.optString("text", "").trim(), place = r.optString("place", "").trim();
        switch (in) {
            case "todo": return actTodo(t, r, text, place);
            case "event": return actEvent(t, r, text);
            case "alarm": return actAlarm(t, r);
            case "timer": return actTimer(t, r);
            case "remind": return actRemind(t, r, text);
            case "shell": return actShell(t, r);
            case "scene": return actScene(t, r);
            case "focus": return actFocus(t, r);
            case "winddown":
                t.a = "Wind down: a minute of slow breathing, then night mode"; t.label = "WIND DOWN";
                t.act = new Runnable() { public void run() { talk.startActivity(new Intent(c, WindDownAct.class)); } };
                return true;
            case "escape": return actEscape(t, r);
            case "plan": return actPlan(t, r);
            case "toggle": return actToggle(t, r);
            case "media": return actMedia(t, r);
            case "help": return actHelp(t);
            case "keylib": return actKeylib(t, r);
            case "macro": return actMacro(t, r);
            case "typing": t.a = Typing.report(c); return true;
            case "selftest": t.a = SelfTest.run(c); return true;
            case "notes": t.a = NoteAsk.ask(c, r.optString("q")); return true;
            case "notelog": return actNotelog(t, r);
            case "display": return actDisplay(t, r);
            case "netcut": return actNetcut(t, r);
            case "heq": return actHeq(t, r);
            case "trigger": return actTrigger(t, r);
            case "show": return actShow(t, r);
            case "open": return actOpen(t, r, text);
            case "call": return actCall(t, r, text);
            case "text": return actText(t, r, text);
            case "navigate": return actNavigate(t, r, text);
            case "music": return actMusic(t, text);
            case "task": return actTask(t, text);
            case "shop": return actShop(t, r, text);
            case "unshop": return actUnshop(t, r, text);
            case "note": return actNote(t, text);
            case "read": return actRead(t, r);
            case "reply": return actReply(t, r, text);
            case "level": return actLevel(t, r);
            case "claude": return actClaude(t, text);
            case "mode": return actMode(t, r);
            case "sysop": return actSysop(t, r);
            case "paper": return actPaper(t, r);
            case "snapshot": return actSnapshot(t, r);
            case "jot": return actJot(t, text);
            case "rail": return actRail(t, r);
            case "photo": return actPhoto(t, r);
            case "cook": return actCook(t, r);
            case "brief": return actBrief(t);
            case "privacy": return actPrivacy(t, r);
            case "adshield": return actAdshield(t, r);
            case "exif": return actExif(t, r);
            case "deep": return actDeep(t, r);
            case "smart": return actSmart(t, r, text);
            case "memory": return actMemory(t, r);
            case "research_log": return actResearchLog(t, r);
            case "playbook_list": return actPlaybookList(t);
            default: return false;
        }
    }

    private boolean actTodo(final AskAct.Turn t, org.json.JSONObject r, final String text, final String place) {
        final Context c = talk;
        if (text.isEmpty()) return false;
        if ((place.isEmpty() || place.equalsIgnoreCase("none")) && Assist.installed(c, Assist.TASKS)) return act(t, r, "task");   // your default: Google Tasks
        final String todo = text + (place.isEmpty() || place.equalsIgnoreCase("none") ? "" : " @" + place.toLowerCase(Locale.ROOT));
        t.a = "To-do: " + todo; t.label = "ADD TO-DO";
        t.act = new Runnable() { public void run() {
            Tasks.add(c, todo);
            Metro.toast(c, "Added to your tasks");
        } };
        return true;
    }

    private boolean actEvent(final AskAct.Turn t, org.json.JSONObject r, final String text) {
        final long start = talk.iso(r.optString("start", ""));
        if (start <= 0 || text.isEmpty()) return false;
        final int len = r.optInt("minutes", 60) > 0 ? r.optInt("minutes", 60) : 60;
        final String loc = r.optString("location", "").trim();
        t.a = "Event: " + text + ", " + new java.text.SimpleDateFormat("EEE d MMM HH:mm", Locale.UK).format(new java.util.Date(start)) + ", " + len + " min" + (loc.isEmpty() ? "" : ", " + loc);
        t.label = "ADD TO CALENDAR";
        t.act = new Runnable() { public void run() { talk.addEvent(text, start, len, loc); } };
        return true;
    }

    private boolean actAlarm(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        final int h = r.optInt("hour", -1), mi = Math.max(0, r.optInt("minute", 0));
        if (h < 0 || h > 23 || mi > 59) return false;
        t.a = String.format(Locale.ROOT, "Alarm %02d:%02d", h, mi); t.label = "SET ALARM";
        t.act = new Runnable() { public void run() {
            try { talk.startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_ALARM).putExtra(android.provider.AlarmClock.EXTRA_HOUR, h)
                    .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, mi).putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)); Metro.toast(c, "Alarm set"); }
            catch (Throwable e) { Metro.toast(c, "No clock app"); }
        } };
        return true;
    }

    private boolean actTimer(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        final int m = r.optInt("minutes", 0);
        if (m <= 0 || m > 24 * 60) return false;
        t.a = "Timer " + m + " min"; t.label = "START TIMER";
        t.act = new Runnable() { public void run() {
            try { talk.startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_TIMER).putExtra(android.provider.AlarmClock.EXTRA_LENGTH, m * 60)
                    .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)); Metro.toast(c, "Timer started"); }
            catch (Throwable e) { Metro.toast(c, "No clock app"); }
        } };
        return true;
    }

    private boolean actRemind(final AskAct.Turn t, org.json.JSONObject r, final String text) {
        final Context c = talk;
        final String[] who = People.person(c, r.optString("person", "").trim());
        if (who == null || text.isEmpty()) return false;
        t.a = "Remember with " + who[1] + ": " + text; t.label = "KEEP IT";
        t.act = new Runnable() { public void run() { Bonds.remind(c, who[0], who[1], text); Metro.toast(c, "Kept for " + who[1]); } };
        return true;
    }

    private boolean actShell(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        final String cmd = r.optString("command", "").trim();
        if (cmd.isEmpty()) return false;
        t.a = "$ " + cmd + "\n\n" + r.optString("explanation", "").trim(); t.label = "RUN IN TERMUX";
        t.act = new Runnable() { public void run() {
            try {
                Termux.run(c, cmd, new Termux.Result() { public void on(String out, String err, int exit, String e2) {
                    String o = (out + (err.isEmpty() ? "" : "\n" + err)).trim();
                    if (o.length() > 3000) o = o.substring(0, 3000) + "\n…";
                    t.a = "$ " + cmd + "\n\n" + (e2 != null ? e2 : o.isEmpty() ? "(no output, exit " + exit + ")" : o);
                    talk.redraw();
                } });
            } catch (Throwable e) { Metro.toast(c, "Termux refused: " + Termux.SETUP); }
        } };
        return true;
    }

    private boolean actScene(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        final String n = r.optString("name", "");
        if (Scenes.title(n) == null) return false;
        t.a = "Scene: " + Scenes.title(n); t.label = "RUN SCENE";
        t.act = new Runnable() { public void run() { String did = Scenes.run(c, n); if (did != null) Metro.toast(c, did); } };
        return true;
    }

    private boolean actFocus(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        final int m = r.optInt("minutes", 25) > 0 ? Math.min(240, r.optInt("minutes", 25)) : 25;
        t.a = "Focus for " + m + " min"; t.label = "START FOCUS";
        t.act = new Runnable() {
            public void run() {
                Metro.toast(c, FocusTimer.start(c, m) ? "Focus until " + Days.hm(System.currentTimeMillis() + m * 60000L) : "Focus needs do-not-disturb access");
            }
        };
        return true;
    }

    private boolean actEscape(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        final int m = Math.max(0, r.optInt("minutes", 5));
        final String who = r.optString("person", "").trim().isEmpty() ? Prefs.of(c).getString("escName", "Home") : r.optString("person", "").trim();
        t.a = "A made-up call from " + who + " in " + m + " min"; t.label = "SCHEDULE IT";
        t.act = new Runnable() {
            public void run() {
                EscapeAct.schedule(c, Math.max(10, m * 60), who);
                Metro.toast(c, "Escape call at " + Days.hm(System.currentTimeMillis() + Math.max(10, m * 60) * 1000L));
            }
        };
        return true;
    }

    private boolean actPlan(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        final String[] who = People.person(c, r.optString("person", "").trim());
        int[] rg = Plan.range(r.optString("when", ""), java.util.Calendar.getInstance());
        if (who == null) return false;
        if (rg == null) rg = new int[]{0, 7};
        final ArrayList<Long> s = Plan.find(c, rg);
        if (s.isEmpty()) { t.a = "No free two hours with " + who[1] + " then: the calendar is full."; return true; }
        final long now = System.currentTimeMillis();
        t.a = "Offer " + who[1] + ": " + Plan.message(s, now); t.label = "OPEN THE MESSAGE";
        t.act = new Runnable() { public void run() {
            Intent i = Plan.compose(c, who[1], Plan.number(c, who[0]), Plan.message(s, now));
            try { talk.startActivity(i); } catch (Throwable e) { if (i.getPackage() != null) try { talk.startActivity(i.setPackage(null)); } catch (Throwable ignored) { } }
        } };
        return true;
    }

    private boolean actToggle(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        final String what = r.optString("setting", "");
        final boolean on = r.optBoolean("on", true);
        if (what.isEmpty()) return false;
        t.a = (what.equals("torch") ? "Torch" : what.replace('_', ' ') + (on ? " on" : " off")); t.label = "SWITCH";
        t.act = new Runnable() { public void run() { t.a = toggle(c, what, on); talk.redraw(); } };
        return true;
    }

    private boolean actMedia(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        final String k = r.optString("media", "toggle");
        final String cmd = k.equals("next") ? "next" : k.equals("prev") ? "prev" : "toggle";
        Link.send(c, "media", cmd, 0);                           // music keys act at once: nothing to undo
        t.a = cmd.equals("toggle") ? "Play / pause" : cmd.equals("next") ? "Next track" : "Previous track";
        return true;
    }

    private boolean actHelp(final AskAct.Turn t) {
        t.a = Actions.summary();
        return true;
    }

    /** key and tempo of the music library, and what mixes (KeyLib) */
    private boolean actKeylib(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        String how = r.optString("how");
        if (how.equals("start")) t.a = KeyLib.start(c);
        else if (how.equals("stop")) { KeyLib.stop = true; t.a = KeyLib.running ? "Stopping after this track." : "Nothing is running."; }
        else if (how.equals("mix")) t.a = KeyLib.mixWith(c);
        else if (how.equals("walk")) t.a = KeyLib.walkMix(c);
        else if (how.equals("dinner")) t.a = KeyLib.dinnerMix(c);
        else if (how.equals("setlist")) t.a = KeyLib.setlist(c, r.optInt("n", 12));
        else t.a = KeyLib.report(c);
        return true;
    }

    /** recorded taps and swipes (Macro) */
    private boolean actMacro(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        String how = r.optString("how");
        if (how.equals("record")) t.a = Macro.start(c, r.optString("name"));
        else if (how.equals("stop")) t.a = Macro.stop(c, true);
        else if (how.equals("run")) t.a = Macro.run(c, r.optString("name"));
        else if (how.equals("cancel")) { Macro.cancel = true; t.a = Macro.running ? "Stopping the macro." : "No macro is running."; }
        else if (how.equals("delete")) t.a = Macro.delete(c, r.optString("name"));
        else t.a = Macro.list(c);
        return true;
    }

    /** a week of notifications (NoteLog) */
    private boolean actNotelog(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        t.a = "forget".equals(r.optString("how")) ? NoteLog.forget(c) : NoteLog.say(c, r.optString("q"));
        return true;
    }

    /** text size and animations (Display) */
    private boolean actDisplay(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        if ("status".equals(r.optString("how"))) t.a = Display.status(c);
        else t.a = Display.apply(c, r.optString("profile"));
        return true;
    }

    /** one app's network off or on (NetCut) */
    private boolean actNetcut(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        String how = r.optString("how");
        if (how.equals("list")) t.a = NetCut.list(c);
        else if (how.equals("all")) t.a = NetCut.unblockAll(c);
        else {
            String[] ap = NetCut.app(c, r.optString("app"));
            t.a = ap == null ? "No app called \u201c" + r.optString("app") + "\u201d." : NetCut.set(c, ap[0], ap[1], how.equals("block"));
        }
        return true;
    }

    /** the headphones' correction curve (HeadEq) */
    private boolean actHeq(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        String how = r.optString("how");
        if (how.equals("on")) {
            Prefs.of(c).edit().putBoolean("heqOn", true).apply();
            t.a = "Headphone EQ on. It looks up AutoEq's curve for your headphones when Bluetooth audio connects (their name is matched against AutoEq's public list on GitHub; nothing else is sent).";
        } else if (how.equals("off")) { HeadEq.off(c); t.a = "Headphone EQ off."; }
        else t.a = HeadEq.status(c);
        return true;
    }

    /** when / then rules (Trigger) */
    private boolean actTrigger(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        String how = r.optString("how");
        if (how.equals("list")) t.a = Trigger.list(c);
        else if (how.equals("clear")) { Trigger.clear(c); t.a = "All triggers removed."; }
        else if (how.equals("test")) t.a = Rehearse.of(c, r.optInt("n"));
        else if (how.equals("remove")) t.a = Trigger.remove(c, r.optInt("n")) ? "Removed trigger " + r.optInt("n") + "." : "There is no trigger " + r.optInt("n") + ".";
        else {
            final String ev = r.optString("event"), ac = r.optString("act"), said = Trigger.when(ev) + ", ";
            Rehearse.Past p = null;
            try { Trigger.action(c, ac); p = Rehearse.past(c, Trigger.happening(c, ev)); } catch (Trigger.No no) { t.a = no.getMessage(); return true; }
            String before = Foresee.is(ev) ? Foresee.today(c, ev) : Rehearse.say(p, java.util.Locale.UK);
            if (!Foresee.is(ev) && Rehearse.odd(p)) {                                    // more than you may want: you say whether it stays
                t.a = "A rule: " + said + Trigger.titleOf(c, ac) + ".\n" + before; t.label = "KEEP IT";
                t.act = new Runnable() { public void run() { String why = Trigger.add(c, ev, ac); Metro.toast(c, why.isEmpty() ? "Rule kept" : why); } };
                return true;
            }
            String why = Trigger.add(c, ev, ac);
            t.a = why.isEmpty() ? "Done: " + said + Trigger.titleOf(c, ac) + ".\n" + before : why;
        }
        return true;
    }

    /** the home's dial scrubbed to a day (Show) */
    private boolean actShow(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        int day = r.optInt("day", 0); long at = 12 * 3600000L; String extra = null;
        if ("most".equals(r.optString("how"))) {
            Object[] mo = Show.most(c);
            if (mo == null) { t.a = "No walk, run or ride kept in the last week."; return true; }
            day = (Integer) mo[0]; at = (Long) mo[1]; extra = String.format(Locale.UK, "%.1f km, a %s from %s", (Float) mo[2], mo[3], Day.hm(Spend.dayStart(System.currentTimeMillis()) + at));
        } else if (day == 0) at = Math.max(0, System.currentTimeMillis() - Spend.dayStart(System.currentTimeMillis()));
        if (!Show.run(day, at)) { t.a = "The home isn't up."; return true; }
        t.a = Show.answer(day, extra);
        return true;
    }

    private boolean actOpen(final AskAct.Turn t, org.json.JSONObject r, final String text) {
        final Context c = talk;
        Actions.A reg = Actions.match(r.optString("app", text));     // TN-HUD's own pages and actions first (Actions)
        if (reg != null && Actions.intent(c, reg) == null) {
            final String id = reg.id;
            String did = Actions.run(c, id);
            t.a = did == null ? "It wouldn't run: " + reg.title : did;
            return true;
        }
        final Object[] a = Assist.app(c, r.optString("app", text));
        if (a == null) { t.a = "No app called \u201c" + r.optString("app", text) + "\u201d"; return true; }
        t.a = "Opening " + a[0];
        talk.runOnUiThread(new Runnable() {
            public void run() {
                try {
                    talk.startActivity(((Intent) a[1]).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable e) {
                    Metro.toast(c, "It wouldn't open");
                }
            }
        });
        return true;
    }

    private boolean actCall(final AskAct.Turn t, org.json.JSONObject r, final String text) {
        final Context c = talk;
        final String[] who = People.person(c, r.optString("person", text).trim());
        if (who == null) { t.a = "No contact called \u201c" + r.optString("person", text) + "\u201d"; return true; }
        final String num = Plan.number(c, who[0]);
        if (num == null) { t.a = who[1] + " has no number"; return true; }
        t.a = "Call " + who[1] + " (" + num + ")"; t.label = "CALL";
        t.act = new Runnable() { public void run() {
            Intent i = new Intent(talk.checkSelfPermission("android.permission.CALL_PHONE") == 0 ? Intent.ACTION_CALL : Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + android.net.Uri.encode(num)));
            try { talk.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable e) { Metro.toast(c, "Couldn't place the call"); }
        } };
        return true;
    }

    private boolean actText(final AskAct.Turn t, org.json.JSONObject r, final String text) {
        final Context c = talk;
        final String[] who = People.person(c, r.optString("person", "").trim());
        if (who == null || text.isEmpty()) return false;
        t.a = "To " + who[1] + ": " + text; t.label = "OPEN THE MESSAGE";
        t.act = new Runnable() { public void run() {
            Intent i = Plan.compose(c, who[1], Plan.number(c, who[0]), text);
            try {
                talk.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable e) {
                if (i.getPackage() != null) try { talk.startActivity(i.setPackage(null)); } catch (Throwable ignored) { }
            }
        } };
        return true;
    }

    private boolean actNavigate(final AskAct.Turn t, org.json.JSONObject r, final String text) {
        final Context c = talk;
        final String to = r.optString("location", text).trim();
        if (to.isEmpty()) return false;
        t.a = "Directions to " + to;
        talk.runOnUiThread(new Runnable() { public void run() {
            try { talk.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=" + android.net.Uri.encode(to))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Throwable e) {
                try {
                    talk.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(to))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable e2) {
                    Metro.toast(c, "No maps app");
                }
            }
        } });
        return true;
    }

    private boolean actMusic(final AskAct.Turn t, final String text) {
        final Context c = talk;
        if (text.isEmpty()) return false;
        t.a = Assist.music(c, text);                              // on the worker: the model may pick from your library
        return true;
    }

    private boolean actTask(final AskAct.Turn t, final String text) {
        final Context c = talk;
        if (text.isEmpty()) return false;
        t.a = "Google Tasks: " + text; t.label = "ADD TO TASKS";
        t.act = new Runnable() { public void run() { try { talk.startActivity(Assist.task(c, text)); } catch (Throwable e) { Metro.toast(c, "Google Tasks wouldn't open"); } } };
        return true;
    }

    private boolean actShop(final AskAct.Turn t, org.json.JSONObject r, final String text) {
        final Context c = talk;
        String dish = r.optString("dish", "").trim();
        if (!dish.isEmpty()) { t.a = shopFor(dish); return true; }   // a meal: its ingredients, less what you have
        if (text.isEmpty()) return false;
        StringBuilder got = new StringBuilder();
        for (String it : text.split(",| and ")) if (Shopping.add(c, it.trim(), "")) { if (got.length() > 0) got.append(", "); got.append(it.trim()); }
        t.a = got.length() == 0 ? "Already on the shopping list" : "Shopping list: " + got;
        return true;
    }

    /** off the list; bought things go to the pantry, as a tap on the list does */
    private boolean actUnshop(final AskAct.Turn t, org.json.JSONObject r, final String text) {
        final Context c = talk;
        if (text.isEmpty()) return false;
        java.util.ArrayList<String[]> L = Shopping.list(c);
        if (text.matches("(?i)\\s*(?:all|everything|the (?:whole )?(?:shopping )?list|it)\\s*")) {
            Shopping.save(c, new java.util.ArrayList<String[]>());
            t.a = L.isEmpty() ? "The shopping list is already empty" : "Shopping list cleared: " + L.size() + (L.size() == 1 ? " thing" : " things") + " off";
            return true;
        }
        boolean bought = r.optBoolean("bought", false);
        StringBuilder gone = new StringBuilder(), miss = new StringBuilder();
        for (String it : text.split(",| and | und | og ")) {
            it = it.trim();
            if (it.isEmpty()) continue;
            java.util.ArrayList<String> hit = Shopping.find(c, it);
            if (hit.isEmpty()) { if (miss.length() > 0) miss.append(", "); miss.append(it); continue; }
            for (String h : hit) {
                if (bought) Pantry.ticked(c, h, ""); else Shopping.remove(c, h);
                if (gone.length() > 0) gone.append(", "); gone.append(h);
            }
        }
        t.a = (gone.length() == 0 ? "" : "Off the shopping list: " + gone + (bought ? " (into the pantry)" : ""))
                + (miss.length() == 0 ? "" : (gone.length() == 0 ? "" : ". ") + "Not on the list: " + miss
                + (L.isEmpty() ? "" : ". On it: " + Shopping.joined(Shopping.list(c), 12)));
        return true;
    }

    private boolean actNote(final AskAct.Turn t, final String text) {
        final Context c = talk;
        if (text.isEmpty()) return false;
        t.a = "Note: " + text; t.label = Vault.on(c) ? "SAVE TO PHONE NOTES" : "KEEP IT";
        t.act = new Runnable() { public void run() {
            if (Vault.on(c)) { Vault.note(c, text, null); Metro.toast(c, "Saved to phone/Notes.md"); return; }
            try { talk.startActivity(Assist.note(c, text)); } catch (Throwable e) { Metro.toast(c, "No notes app"); } } };
        return true;
    }

    private boolean actRead(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        ArrayList<Object[]> L = Assist.messages(c, r.optString("person", ""));
        if (L.isEmpty()) { t.a = "No new messages"; return true; }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < L.size() && i < 5; i++) {
            String tx = (String) L.get(i)[3];
            if (tx.length() > 160) tx = tx.substring(0, 157) + "\u2026";
            b.append(L.get(i)[1]).append(((String) L.get(i)[2]).isEmpty() ? "" : " on " + L.get(i)[2]).append(": ").append(tx).append('\n');
        }
        if (talk.locked()) { final String all = b.toString().trim(); t.a = L.size() + (L.size() == 1 ? " message" : " messages") + ": unlock to hear them"; t.label = "UNLOCK";
            t.act = new Runnable() { public void run() { t.a = all; talk.redraw(); if (t.spoken) Voice.speak(c, all); } }; return true; }
        t.a = b.toString().trim();
        return true;
    }

    private boolean actReply(final AskAct.Turn t, org.json.JSONObject r, final String text) {
        final Context c = talk;
        ArrayList<Object[]> L = Assist.messages(c, r.optString("person", ""));
        if (L.isEmpty() || text.isEmpty()) { t.a = "No message to answer" + (r.optString("person", "").isEmpty() ? "" : " from " + r.optString("person", "")); return true; }
        final int i = (Integer) L.get(0)[0];
        final String key = Link.nKey[i], who = (String) L.get(0)[1];
        if (i >= Link.nReply.length || !Link.nReply[i]) { t.a = who + "'s message has no reply button"; return true; }
        t.a = "Reply to " + who + ": " + text; t.label = "SEND";
        t.act = new Runnable() { public void run() { Link.reply(c, key, text); Metro.toast(c, "Sent to " + who); } };
        return true;
    }

    private boolean actLevel(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        final String ctl = r.optString("control", "volume");
        final int lv = r.optInt("level", -1);
        if (lv < 0) return false;
        talk.runOnUiThread(new Runnable() { public void run() { t.a = Assist.level(c, ctl, lv); talk.redraw(); } });
        t.a = ctl + " " + lv + " %";
        return true;
    }

    private boolean actClaude(final AskAct.Turn t, final String text) {
        final Context c = talk;
        final Intent i = Assist.claude(c, text.isEmpty() ? t.q : text);
        if (i == null) { t.a = "The Claude app isn't installed"; return true; }
        t.a = "Handing it to Claude";
        talk.runOnUiThread(new Runnable() { public void run() { try { talk.startActivity(i); } catch (Throwable e) { Metro.toast(c, "Claude wouldn't open"); } } });
        return true;
    }

    private boolean actMode(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        String md = r.optString("mode", "STATUS");
        if ("STATUS".equals(md)) {
            String cur = ModeEngine.active(c);
            int blk = FocusShield.blockedToday(c);
            t.a = (cur == null || cur.isEmpty() ? "No active HUD mode." : "Active mode: " + cur + ".")
                    + (FocusTimer.running(c) ? " Focus timer running." : "")
                    + (blk > 0 ? " Focus Shield blocked " + blk + " distractions today." : "")
                    + "\nModes: DEEP WORK, COMMUTE, HOME EVENING, PHOTO WALK, TRAVEL, NIGHTSTAND.";
        } else if ("OFF".equals(md)) {
            t.a = ModeEngine.clear(c);
        } else {
            t.a = ModeEngine.apply(c, md);
        }
        return true;
    }

    private boolean actSysop(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        String op = r.optString("op", "doctor");
        if ("doctor".equals(op)) { t.sys = "SYSTEM HEALTH"; t.a = Doctor.report(c); return true; }
        if ("power".equals(op)) {
            t.a = "Opening Power & System sheet";
            talk.runOnUiThread(new Runnable() { public void run() { PowerSheet.show(talk); } });
            return true;
        }
        if ("rebind".equals(op)) {
            Link.send(c, "refresh", null, 0);
            t.a = "Requested TN-HUD Link refresh.";
            return true;
        }
        if (!Priv.ready()) { t.a = "That needs Shizuku running."; return true; }
        if ("trim".equals(op)) {
            Priv.run("pm trim-caches 512M");
            t.a = "Trimmed app caches (512 MB target).";
        } else if ("hz60".equals(op) || "hz120".equals(op)) {
            boolean s60 = "hz60".equals(op);
            Priv.run("settings put system peak_refresh_rate " + (s60 ? "60.0" : "120.0") + " && settings put system min_refresh_rate " + (s60 ? "60.0" : "24.0"));
            t.a = "Display refresh rate set to " + (s60 ? "60 Hz" : "120 Hz") + ".";
        } else if ("guard_on".equals(op) || "guard_off".equals(op)) {
            boolean on = "guard_on".equals(op);
            Priv.run("settings put global protect_battery " + (on ? "1" : "0"));
            t.a = "80% Charge Guard " + (on ? "enabled" : "disabled") + ".";
        } else return false;
        return true;
    }

    private boolean actPaper(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        String q0 = r.optString("q", "").trim();
        if (q0.isEmpty()) return false;
        t.sys = "PAPER CAPTURE \u00b7 OBSIDIAN";
        talk.state = "FETCHING METADATA\u2026"; talk.redraw();
        t.a = PaperCapture.capture(c, q0);
        talk.state = null;
        return true;
    }

    private boolean actSnapshot(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        String how = r.optString("how", "export");
        if ("restore".equals(how)) {
            t.a = "Restore TN-HUD config from Obsidian Backups/tnhud-snapshot.json?";
            t.label = "RESTORE";
            t.act = new Runnable() { public void run() { t.a = SnapshotSync.restoreSnapshot(c); talk.redraw(); } };
        } else {
            t.a = SnapshotSync.exportSnapshot(c);
        }
        return true;
    }

    private boolean actJot(final AskAct.Turn t, final String text) {
        final Context c = talk;
        if (text.isEmpty()) {
            t.a = "Opening Scratchpad";
            talk.runOnUiThread(new Runnable() { public void run() { ScratchSheet.show(talk); } });
        } else if (Vault.on(c)) {
            Vault.note(c, text, null);
            t.a = "Saved to Obsidian phone/Notes.md: " + text;
        } else {
            Prefs.of(c).edit().putString("scratchDraft", text).apply();
            t.a = "Saved to Scratchpad draft: " + text;
        }
        return true;
    }

    private boolean actRail(final AskAct.Turn t, org.json.JSONObject r) {
        String st = r.optString("q", "").trim();
        t.sys = "DB LIVE RAIL";
        talk.state = "FETCHING DEPARTURES\u2026"; talk.redraw();
        t.a = DbRail.departures(st);
        talk.state = null;
        return true;
    }

    private boolean actPhoto(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        String how = r.optString("how", "recipes");
        if ("sync".equals(how)) {
            t.a = FilmRecipeVault.syncObsidian(c);
        } else if ("light".equals(how)) {
            String lt = Fuji.lightNow(c);
            ArrayList<String[]> recs = Fuji.recipes(lt);
            String pick = recs.isEmpty() ? "" : " · recommended: " + recs.get(0)[0];
            HudRenderer.Data d = HudBus.data;
            String sun = d != null && d.lkSun != null ? " · " + (d.lkSunLabel == null ? "Sun" : d.lkSunLabel) + " " + d.lkSun : "";
            t.a = "Light now: " + lt + pick + sun;
            t.label = "OPEN PHOTO ASSIST";
            t.act = new Runnable() { public void run() { talk.startActivity(new Intent(c, FujiAct.class)); } };
        } else {
            ArrayList<FilmRecipeVault.Recipe> list = FilmRecipeVault.load(c);
            StringBuilder sb = new StringBuilder("X-T50 film recipes (" + list.size() + "):\n");
            for (FilmRecipeVault.Recipe fr : list) sb.append("\u2022 ").append(fr.name).append(" — ").append(fr.sim).append(" · ").append(fr.wb).append('\n');
            t.a = sb.toString().trim();
            t.label = "OPEN PHOTO ASSIST";
            t.act = new Runnable() { public void run() { talk.startActivity(new Intent(c, FujiAct.class)); } };
        }
        return true;
    }

    private boolean actCook(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        String q0 = r.optString("q", "").trim().toLowerCase(Locale.ROOT);
        ArrayList<Recipe> all = Recipe.all(c);
        StringBuilder sb = new StringBuilder();
        int hits = 0;
        for (Recipe rc : all) {
            if (rc.name == null) continue;
            if (rc.name.toLowerCase(Locale.ROOT).indexOf(q0) >= 0) {
                hits++;
                sb.append("\u2022 ").append(rc.name).append(" (").append(rc.ingredients.size()).append(" ingredients, ").append(rc.steps.size()).append(" steps)\n");
            }
        }
        t.a = hits == 0 ? "No saved recipe matching \"" + r.optString("q", "") + "\" (have " + all.size() + " in Kitchen)." : sb.toString().trim();
        t.label = "OPEN KITCHEN";
        t.act = new Runnable() { public void run() { talk.startActivity(new Intent(c, KitchenAct.class)); } };
        return true;
    }

    private boolean actBrief(final AskAct.Turn t) {
        final Context c = talk;
        t.a = "Opening Daily Brief";
        talk.runOnUiThread(new Runnable() { public void run() { talk.startActivity(new Intent(c, BriefAct.class)); } });
        return true;
    }

    private boolean actPrivacy(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        String how = r.optString("how", "audit");
        t.sys = "PRIVACY SHIELD \u00b7 SHIZUKU";
        if ("kill".equals(how)) {
            t.a = "Lock down all installed social media apps (strip location, clipboard, cam/mic, scans, background & restrict standby)?";
            t.label = "KILL TRACKING";
            t.act = new Runnable() { public void run() {
                Bg.thread(new Runnable() { public void run() { t.a = PrivacyShield.killSocial(c); talk.redraw(); } }, "priv-kill").start();
            } };
        } else if ("restore".equals(how)) {
            t.a = PrivacyShield.restoreSocial(c);
        } else if ("sensors_on".equals(how) || "sensors_off".equals(how)) {
            t.a = PrivacyShield.applySensorRule(c, "sensors_on".equals(how));
        } else if ("lock".equals(how) || "unlock".equals(how)) {
            t.a = PrivacyShield.lockApp(c, r.optString("app", ""), "lock".equals(how));
        } else if ("grant".equals(how)) {
            t.a = PrivacyShield.tempGrant(c, r.optString("app", ""), r.optString("op", ""), r.optInt("minutes", 10));
        } else {
            t.a = PrivacyShield.audit(c);
        }
        return true;
    }

    private boolean actAdshield(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        t.sys = "AD SHIELD \u00b7 SHIZUKU";
        boolean on = r.optBoolean("on", true);
        String dns = r.optString("dns", "");
        t.a = PrivacyShield.adShield(c, on, dns);
        return true;
    }

    private boolean actExif(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        t.sys = "PHOTO EXIF INTELLIGENCE";
        talk.state = "SCANNING EXIF\u2026"; talk.redraw();
        t.a = AskBridges.exifStats(c, r.optString("q", ""));
        talk.state = null;
        return true;
    }

    private boolean actDeep(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        String res = AskBridges.deepOpen(c, r.optString("q", ""));
        t.a = res != null ? res : "Couldn't resolve deep link: " + r.optString("q", "");
        return true;
    }

    private boolean actSmart(final AskAct.Turn t, org.json.JSONObject r, final String text) {
        final Context c = talk;
        t.sys = "ASK \u00b7 ACROSS THE PHONE";
        t.a = "\u2026";
        final Cmd.C sum = Cmd.parse(r.optString("q", ""));
        if (sum != null && sum.name.startsWith("sum ") && Ask.on(c)) {              // the model reads it; without it the lines themselves are the answer
            String facts = Cmd.facts(c, sum.name);
            if (Cmd.bare(facts)) { t.a = facts; return true; }
            try { talk.stream(t, Cmd.task(sum.name) + facts, sum.name, false); }
            catch (Exception e) { Incidents.fail(c, "a summary", e); t.a = "The model didn't answer, so here are the lines:\n" + facts; }
            return true;
        }
        Extra.run(c, r.optString("q", ""), new Extra.Out() {
            public void text(String s) { t.a = s; talk.redraw(); }
            public void plate(String label, Runnable act) { t.label = label; t.act = act; talk.redraw(); }
        });
        return true;
    }

    private boolean actMemory(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        t.sys = "GHOST MEMORY \u00b7 PHONE/GEMMA";
        String how = r.optString("how", "status");
        if ("rag".equals(how)) { t.sys = "ASK'S MEMORY \u00b7 ON THIS PHONE"; t.a = Rag.status(c); }
        else if ("ragforget".equals(how)) t.a = Rag.forget(c);
        else if ("ragmute".equals(how)) { String[] w = r.optString("text", "on all").split(" ", 2); t.a = Rag.mute(c, w.length > 1 ? w[1] : "all", w[0].equals("off")); }
        else if ("save".equals(how)) {
            t.a = VaultRag.remember(c, r.optString("text", ""));
        } else {
            t.a = VaultRag.status(c);
        }
        return true;
    }

    private boolean actResearchLog(final AskAct.Turn t, org.json.JSONObject r) {
        final Context c = talk;
        t.sys = "RESEARCH LOG \u00b7 OBSIDIAN";
        t.a = GhostSkills.appendGemmaFile(c, "Research.md", "GHOST Research Log", "- " + r.optString("text", ""));
        return true;
    }

    private boolean actPlaybookList(final AskAct.Turn t) {
        final Context c = talk;
        t.sys = "PLAYBOOKS \u00b7 PHONE/GEMMA";
        t.a = GhostSkills.loadPlaybook(c, "");
        return true;
    }

    /** Gemma-powered system bridges: Screen-Context, UI Pilot, Inbox Triage, dumpsys Diagnostics, Clipboard Co-Pilot, Vault RAG, Routine Compiler */
    boolean bridge(final AskAct.Turn t, org.json.JSONObject r, String in) throws Exception {
        if (r == null) return false;
        final Context c = talk;
        switch (in) {
            case "screen": {
                t.sys = "SCREEN CONTEXT \u00b7 ACCESSIBILITY";
                String sc = AskBridges.screenDigest();
                if (sc == null) { t.a = "No screen text captured. Open the target app, then trigger Ask (requires TN-HUD Accessibility service)."; return true; }
                String prompt = "Answer the user's request using only this captured text from their phone screen. Be concise.\n\n" + sc;
                talk.stream(t, prompt, r.optString("q", t.q), true);
                return true;
            }
            case "pilot": {
                t.sys = "UI PILOT \u00b7 CONFIRM EACH STEP";
                String sc = AskBridges.screenDigest();
                if (sc == null) { t.a = "No screen tree available. Open the target app first, then trigger Ask."; return true; }
                talk.state = "PLANNING UI STEP\u2026"; talk.redraw();
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", AskBridges.uiPilotSystemPrompt(sc)))
                        .put(new org.json.JSONObject().put("role", "user").put("content", r.optString("q", t.q)));
                org.json.JSONObject step = new org.json.JSONObject(Ask.complete(c, m, AskBridges.uiPilotSchema(), 180));
                talk.state = null;
                final String act = step.optString("action", "done");
                final String target = step.optString("target", "");
                final String txt = step.optString("text", "");
                String why = step.optString("why", "");
                if ("done".equals(act)) { t.a = "UI Pilot: " + why; return true; }
                t.a = "Next UI step: " + act.toUpperCase(Locale.ROOT) + (target.isEmpty() ? "" : " \"" + target + "\"")
                        + (txt.isEmpty() ? "" : " -> \"" + txt + "\"") + "\n" + why;
                t.label = "RUN UI STEP";
                t.act = new Runnable() { public void run() {
                    talk.moveTaskToBack(true);
                    talk.v.postDelayed(new Runnable() { public void run() {
                        String res = ShadeService.performUiAction(act, target, txt);
                        Metro.toast(c, res);
                    } }, 450);
                } };
                return true;
            }
            case "triage": {
                t.sys = "INBOX TRIAGE";
                String digest = AskBridges.inboxDigest(c);
                talk.stream(t, "Summarise the user's unread messages below by urgency (VIP first), naming who needs a reply and suggesting one-line replies where useful. Be concise.\n\n" + digest, "Triage my unread messages", true);
                return true;
            }
            case "diagnose": {
                String kind = r.optString("kind", "battery");
                t.sys = "SHIZUKU DUMPSYS \u00b7 " + kind.toUpperCase(Locale.ROOT);
                talk.state = "READING DUMPSYS\u2026"; talk.redraw();
                String raw = AskBridges.dumpsysDigest(kind);
                talk.state = null;
                if (raw.startsWith("System dumpsys") || raw.startsWith("dumpsys returned")) { t.a = raw; return true; }
                talk.stream(t, "Diagnose the phone's " + kind + " behaviour from this Android dumpsys output. Name the top culprit packages/causes and any concrete action the user can take (e.g. lock down an app or switch to 60 Hz). Be concise.\n\n" + raw, t.q, true);
                return true;
            }
            case "clip": {
                t.sys = "CLIPBOARD CO-PILOT";
                String clips = AskBridges.clipDigest(c, 8);
                talk.stream(t, "Use the user's recent clipboard entries below to fulfil their request concisely.\n\n" + clips, r.optString("q", t.q), true);
                return true;
            }
            case "vault": {
                t.sys = "OBSIDIAN RAG \u00b7 PHONE/GEMMA + FULL VAULT";
                talk.state = "RETRIEVING FROM VAULT\u2026"; talk.redraw();
                String hits = VaultRag.retrieve(c, r.optString("q", t.q), 6);
                talk.state = null;
                if (hits.startsWith("No Obsidian") || hits.startsWith("Obsidian vault is not")) { t.a = hits; return true; }
                talk.stream(t, "Answer the runner's question using only these retrieved snippets from their Obsidian vault (phone/gemma/ + full vault). Cite the file path for every fact. Be concise.\n\n" + hits, r.optString("q", t.q), true);
                return true;
            }
            case "routine": {
                t.sys = "ROUTINE COMPILER";
                talk.state = "COMPILING ROUTINE\u2026"; talk.redraw();
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", AskBridges.routineCompilerPrompt()))
                        .put(new org.json.JSONObject().put("role", "user").put("content", r.optString("q", t.q)));
                org.json.JSONObject rule = new org.json.JSONObject(Ask.complete(c, m, AskBridges.routineSchema(), 180));
                talk.state = null;
                final String ev = rule.optString("event", "").trim(), ac = rule.optString("action", "").trim();
                String sum = rule.optString("summary", "when " + ev + " -> " + ac);
                if (ev.isEmpty() || ac.isEmpty()) { t.a = "Couldn't compile that into a trigger rule."; return true; }
                t.a = "Routine: " + sum + "\n(" + ev + " \u2192 " + ac + ")";
                t.label = "ADD ROUTINE";
                t.act = new Runnable() { public void run() {
                    String why = Trigger.add(c, ev, ac);
                    Metro.toast(c, why.isEmpty() ? "Routine added" : why);
                } };
                return true;
            }
            case "meeting_brief": {
                t.sys = "TACTICAL BRIEF \u00b7 CALENDAR + VAULT + COMMS";
                talk.state = "ASSEMBLING DOSSIER\u2026"; talk.redraw();
                String ctx = GhostSkills.meetingBriefContext(c, r.optString("q", ""));
                talk.state = null;
                talk.stream(t, "Prepare a 4-bullet tactical pre-meeting/pre-call brief using only this phone & Obsidian vault context (last contact, open commitments, relevant notes, key talking points). Be concise.\n\n" + ctx, t.q, true);
                return true;
            }
            case "distill": {
                t.sys = "NIGHTLY DISTILLER \u00b7 CHRONICLE \u203a OBSIDIAN";
                talk.state = "READING CHRONICLE\u2026"; talk.redraw();
                String ctx = GhostSkills.distillDayContext(c);
                talk.state = null;
                talk.stream(t, "Distil today's phone activity into a crisp 4-5 bullet nightly journal reflection in Markdown, plus one optional 'Remember:' line if a durable personal fact stands out. Be concise.\n\n" + ctx, "Distil today", false);
                final String body = t.a;
                t.label = "SAVE TO JOURNAL";
                t.act = new Runnable() { public void run() {
                    Metro.toast(c, GhostSkills.appendGemmaFile(c, "Journal.md", "GHOST Daily Journal", body));
                } };
                return true;
            }
            case "ghost_reply": {
                String who = r.optString("person", "").trim();
                ArrayList<Object[]> L = Assist.messages(c, who);
                if (L.isEmpty()) { t.a = "No unread message found from " + who + "."; return true; }
                int idx = (Integer) L.get(0)[0];
                String sender = (String) L.get(0)[1];
                String body = (String) L.get(0)[3];
                String key = idx < Link.nKey.length ? Link.nKey[idx] : null;
                boolean canReply = idx < Link.nReply.length && Link.nReply[idx];
                runGhostReply(t, sender, body, key, canReply);
                return true;
            }
            case "research": {
                t.sys = "RESEARCH COMPANION \u00b7 VAULT RAG";
                talk.state = "SCANNING PAPERS & NOTES\u2026"; talk.redraw();
                String ctx = GhostSkills.researchContext(c, r.optString("q", t.q));
                talk.state = null;
                talk.stream(t, "Answer the runner's research question using only these retrieved Obsidian papers and project notes. Cite file paths accurately and highlight gaps rather than guessing. Be concise.\n\n" + ctx, r.optString("q", t.q), true);
                return true;
            }
            case "travel_plan": {
                t.sys = "TRAVEL CO-PILOT \u00b7 WEATHER + TRANSIT + VAULT";
                talk.state = "GATHERING TRAVEL CONTEXT\u2026"; talk.redraw();
                String ctx = GhostSkills.travelContext(c, r.optString("q", ""));
                talk.state = null;
                talk.stream(t, "Synthesise a concise, actionable travel brief (timing, weather/packing, transit, vault itinerary notes) from this live phone and Obsidian context.\n\n" + ctx, t.q, true);
                return true;
            }
            case "habit_check": {
                t.sys = "HABIT & SLEEP ANALYST";
                talk.state = "CORRELATING 21-DAY DATA\u2026"; talk.redraw();
                String ctx = GhostSkills.habitAnalysisContext(c, r.optString("q", ""));
                talk.state = null;
                talk.stream(t, "Analyse the runner's 21-day sleep, steps, screen time, Focus Shield blocks, and Obsidian notes. Point out concrete correlations and 2 actionable tweaks. Quote exact figures.\n\n" + ctx, t.q, true);
                return true;
            }
            case "ledger": {
                t.sys = "SCREEN TO LEDGER \u00b7 BILLS / RETURNS / OBSIDIAN";
                String sc = AskBridges.screenDigest();
                if (sc == null) { t.a = "No screen text captured. Open the invoice, receipt, or delivery confirmation first, then trigger Ask."; return true; }
                talk.state = "EXTRACTING LEDGER\u2026"; talk.redraw();
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", GhostSkills.ledgerPrompt()))
                        .put(new org.json.JSONObject().put("role", "user").put("content", sc));
                final org.json.JSONObject rec = new org.json.JSONObject(Ask.complete(c, m, GhostSkills.ledgerSchema(), 200));
                talk.state = null;
                t.a = rec.optString("kind", "receipt").toUpperCase(Locale.ROOT) + " \u00b7 " + rec.optString("vendor", "?")
                        + (rec.optString("amount", "").isEmpty() ? "" : " \u00b7 " + rec.optString("amount"))
                        + (rec.optString("due_iso", "").isEmpty() ? "" : " \u00b7 due " + rec.optString("due_iso"))
                        + "\n" + rec.optString("summary", "");
                t.label = "LOG TO HUD + OBSIDIAN";
                t.act = new Runnable() { public void run() { Metro.toast(c, GhostSkills.recordLedger(c, rec)); } };
                return true;
            }
            case "playbook": {
                t.sys = "EXECUTABLE PLAYBOOK \u00b7 PHONE/GEMMA";
                talk.state = "LOADING PLAYBOOK\u2026"; talk.redraw();
                String pb = GhostSkills.loadPlaybook(c, r.optString("q", ""));
                talk.state = null;
                if (pb.startsWith("No playbook")) { t.a = pb; return true; }
                talk.stream(t, "Walk the runner through this personal playbook cleanly as a numbered checklist, noting any TN-HUD Ask commands (modes, timers, Privacy Shield, Ad Shield, DB rail, X-T50) they can fire at each step.\n\n" + pb, "Run this playbook", true);
                return true;
            }
            case "notif_digest": {
                t.sys = "NOTIFICATION DIGEST \u00b7 ACTION / FYI / NOISE";
                String digest = AskBridges.allNotifDigest(c);
                if (digest.startsWith("No active")) { t.a = digest; return true; }
                talk.stream(t, "Group these active phone notifications into three crisp sections: ACTION REQUIRED (VIP/urgent), FYI (worth reading), and NOISE (safe to dismiss). One short line per item.\n\n" + digest, "Digest my notifications", true);
                t.label = "DISMISS NOISE";
                t.act = new Runnable() { public void run() {
                    int n = AskBridges.dismissNoise(c);
                    Metro.toast(c, n == 0 ? "No noise notifications to clear" : "Dismissed " + n + " noise notifications");
                } };
                return true;
            }
            case "call_note": {
                t.sys = "CALL LOG \u00b7 OBSIDIAN PHONE/GEMMA/CALLS.MD";
                String body = r.optString("text", "").trim();
                if (body.isEmpty()) return false;
                t.a = GhostSkills.appendGemmaFile(c, "Calls.md", "GHOST Call Notes", body);
                return true;
            }
            case "kitchen_chef": {
                t.sys = "GHOST CHEF \u00b7 RECIPES + PANTRY";
                talk.state = "CHECKING RECIPES & PANTRY\u2026"; talk.redraw();
                String q0 = r.optString("q", "pantry");
                String ctx = GhostSkills.kitchenCopilotContext(c, q0);
                talk.state = null;
                talk.stream(t, "Act as a concise kitchen co-pilot. Prefer matching saved/Obsidian recipes first; suggest a dish, scaled metric amounts, and a quick step plan with explicit cook time in minutes (e.g. '15 min').\n\n" + ctx, "Cook with: " + q0, true);
                java.util.regex.Matcher tm = java.util.regex.Pattern.compile("(\\d{1,3})\\s*(?:min|mins|minutes?)").matcher(t.a.toLowerCase(Locale.ROOT));
                if (tm.find()) {
                    final int cookMin = Math.max(1, Math.min(240, Integer.parseInt(tm.group(1))));
                    final String lbl = q0.length() > 24 ? q0.substring(0, 23) : q0;
                    t.label = "START " + cookMin + "M COOK TIMER";
                    t.act = new Runnable() { public void run() {
                        Kitchen.add(c, System.currentTimeMillis() + cookMin * 60_000L, "timer", "GHOST: " + lbl, "");
                        Metro.toast(c, "Kitchen timer started: " + cookMin + " min");
                    } };
                }
                return true;
            }
            case "shoot_brief": {
                t.sys = "FUJI X-T50 SHOOT BRIEF";
                talk.state = "READING LIGHT & EXIF\u2026"; talk.redraw();
                String ctx = GhostSkills.fujiShootBriefContext(c);
                talk.state = null;
                talk.stream(t, "Give a crisp 4-bullet Fujifilm X-T50 shoot brief for right now: (1) recommended film simulation/recipe, (2) starting exposure baseline (aperture, shutter, ISO), (3) light/golden-hour timing window, (4) one compositional prompt. Ground in this live context.\n\n" + ctx, "Give me a shoot brief", true);
                t.label = "OPEN FUJI HUB";
                t.act = new Runnable() { public void run() { talk.startActivity(new Intent(c, FujiAct.class)); } };
                return true;
            }
            case "smart_alarm": {
                t.sys = "SMART ALARM \u00b7 CALENDAR + OVERNIGHT CHARGE";
                int before = Math.max(5, Math.min(180, r.optInt("before_min", 30)));
                long nextStart = -1; String evTitle = "first meeting";
                if (c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == 0) {
                    android.database.Cursor q0 = null;
                    try {
                        long now0 = System.currentTimeMillis();
                        android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
                        android.content.ContentUris.appendId(u, now0 + 60_000L);
                        android.content.ContentUris.appendId(u, now0 + 36 * 3600_000L);
                        q0 = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.ALL_DAY},
                                null, null, android.provider.CalendarContract.Instances.BEGIN);
                        while (q0 != null && q0.moveToNext()) {
                            if (q0.getInt(2) != 0) continue;
                            nextStart = q0.getLong(0);
                            evTitle = q0.getString(1) == null ? "meeting" : q0.getString(1);
                            break;
                        }
                    } catch (Throwable ignored) { } finally { if (q0 != null) q0.close(); }
                }
                if (nextStart <= 0) { t.a = "No upcoming timed calendar event found in the next 36 hours."; return true; }
                long wakeAt = nextStart - before * 60_000L;
                java.util.Calendar cal = java.util.Calendar.getInstance();
                cal.setTimeInMillis(wakeAt);
                final int wh = cal.get(java.util.Calendar.HOUR_OF_DAY), wm = cal.get(java.util.Calendar.MINUTE);
                t.a = String.format(Locale.ROOT, "Alarm %02d:%02d (%d min before %s) + Smart Overnight Charge ON.", wh, wm, before, evTitle);
                t.label = "SET SMART ALARM";
                t.act = new Runnable() { public void run() {
                    Prefs.of(c).edit().putBoolean("batOvernight", true).apply();
                    try {
                        talk.startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                                .putExtra(android.provider.AlarmClock.EXTRA_HOUR, wh)
                                .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, wm)
                                .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true));
                        Metro.toast(c, String.format(Locale.ROOT, "Alarm %02d:%02d set · Overnight charge synced", wh, wm));
                    } catch (Throwable e) { Metro.toast(c, "No clock app"); }
                } };
                return true;
            }
            case "focus_block": {
                t.sys = "FOCUS BLOCK \u00b7 CALENDAR + SCHEDULE";
                final int mins = Math.max(10, Math.min(360, r.optInt("minutes", 60)));
                final int fh = r.optInt("hour", 14), fm = r.optInt("minute", 0);
                java.util.Calendar cal = java.util.Calendar.getInstance();
                cal.set(java.util.Calendar.HOUR_OF_DAY, fh); cal.set(java.util.Calendar.MINUTE, fm); cal.set(java.util.Calendar.SECOND, 0);
                if (cal.getTimeInMillis() < System.currentTimeMillis() - 5 * 60_000L) cal.add(java.util.Calendar.DAY_OF_YEAR, 1);
                final long startAt = cal.getTimeInMillis();
                t.a = String.format(Locale.ROOT, "Block %d min Deep Focus at %02d:%02d in Calendar.", mins, fh, fm);
                t.label = "BOOK FOCUS BLOCK";
                t.act = new Runnable() { public void run() {
                    talk.addEvent("Deep Focus", startAt, mins, "");
                    if (Math.abs(startAt - System.currentTimeMillis()) <= 5 * 60_000L) FocusTimer.start(c, mins);
                } };
                return true;
            }
            case "web": {
                String q0 = r.optString("q", t.q).trim();
                t.sys = "WEB SEARCH \u00b7 LIVE";
                talk.state = "SEARCHING WEB\u2026"; talk.redraw();
                final String[] res = AskWeb.webSearch(q0);
                talk.state = null;
                if (res[0].startsWith("Web search returned no") || res[0].startsWith("Empty")) { t.a = res[0]; return true; }
                talk.stream(t, "Answer the runner's question concisely using only these live web search snippets. Cite the domain(s) in brackets. Never invent facts not in the snippets.\n\n" + res[0], q0, true);
                if (res[1] != null && res[1].startsWith("http")) {
                    t.label = "OPEN TOP LINK";
                    t.act = new Runnable() { public void run() {
                        try { talk.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(res[1])).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                        catch (Throwable e) { Metro.toast(c, "No browser"); }
                    } };
                }
                return true;
            }
            case "nearby": {
                String kind = r.optString("kind", "shop");
                t.sys = "NEARBY LIVE \u00b7 OPENSTREETMAP";
                talk.state = "SCANNING NEARBY " + kind.toUpperCase(Locale.ROOT) + "\u2026"; talk.redraw();
                final String[] res = AskWeb.nearbyPlaces(c, kind);
                talk.state = null;
                t.a = res[0];
                if (res[1] != null && res[2] != null && res[3] != null) {
                    t.label = "MAPS \u203a " + (res[3].length() > 16 ? res[3].substring(0, 15) + "\u2026" : res[3]).toUpperCase(Locale.ROOT);
                    t.act = new Runnable() { public void run() {
                        try {
                            talk.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:" + res[1] + "," + res[2] + "?q=" + res[1] + "," + res[2] + "(" + android.net.Uri.encode(res[3]) + ")")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (Throwable e) { Metro.toast(c, "No maps app"); }
                    } };
                }
                return true;
            }
            case "calc": {
                t.sys = "INSTANT CALC \u00b7 ZERO-LLM";
                String ans = AskWeb.calc(r.optString("q", t.q));
                if (ans == null) return false;
                t.a = ans;
                return true;
            }
            case "app_op": {
                t.sys = "SHIZUKU APP CONTROL";
                if (!Priv.ready()) { t.a = "App control needs Shizuku running."; return true; }
                final String op = r.optString("op", "stop");
                String appQ = r.optString("app", "").trim();
                final String[] app = NetCut.app(c, appQ);
                if (app == null || !PrivacyShield.SAFE_PKG.matcher(app[0]).matches()) { t.a = "No installed app found matching \"" + appQ + "\"."; return true; }
                if (!NetCut.safe(app[0])) { t.a = "TN-HUD won't touch critical system package " + app[1] + "."; return true; }
                final String cmd = "stop".equals(op) ? "am force-stop " + app[0]
                        : "cache".equals(op) ? "pm clear --cache-only " + app[0] + " 2>/dev/null || rm -rf /data/user/0/" + app[0] + "/cache/*"
                        : "freeze".equals(op) ? "pm disable-user --user 0 " + app[0]
                        : "pm enable " + app[0];
                final String verb = "stop".equals(op) ? "Force-stop" : "cache".equals(op) ? "Clear cache for" : "freeze".equals(op) ? "Freeze (disable)" : "Unfreeze (enable)";
                t.a = verb + " " + app[1] + " (" + app[0] + ") via Shizuku?";
                t.label = verb.toUpperCase(Locale.ROOT);
                t.act = new Runnable() { public void run() {
                    Priv.runAsync(cmd, null);
                    Metro.toast(c, verb + ": " + app[1]);
                } };
                return true;
            }
            case "timers": {
                t.sys = "KITCHEN TIMERS";
                String how = r.optString("how", "list");
                ArrayList<String[]> ts = Kitchen.timers(c);
                if ("cancel".equals(how)) {
                    if (ts.isEmpty()) { t.a = "No active Kitchen timers."; return true; }
                    for (String[] x : ts) Kitchen.cancel(c, Integer.parseInt(x[0]));
                    t.a = "Cancelled " + ts.size() + " Kitchen " + (ts.size() == 1 ? "timer." : "timers.");
                } else {
                    if (ts.isEmpty()) { t.a = "No active Kitchen timers."; return true; }
                    long now0 = System.currentTimeMillis();
                    StringBuilder sb = new StringBuilder("Active Kitchen timers (" + ts.size() + "):\n");
                    for (String[] x : ts) sb.append("\u2022 ").append(x[3]).append(" — ").append(Kitchen.left(Long.parseLong(x[1]) - now0)).append(" left\n");
                    t.a = sb.toString().trim();
                    t.label = "CANCEL ALL";
                    t.act = new Runnable() { public void run() {
                        for (String[] x : Kitchen.timers(c)) Kitchen.cancel(c, Integer.parseInt(x[0]));
                        Metro.toast(c, "Cancelled all Kitchen timers");
                    } };
                }
                return true;
            }
            case "dossier": {
                t.sys = "CONTACT DOSSIER";
                String q0 = r.optString("q", "").trim();
                final String[] p = People.person(c, q0);
                if (p == null) { t.a = "No contact found matching \"" + q0 + "\"."; return true; }
                final android.net.Uri u = android.provider.ContactsContract.Contacts.getLookupUri(0, p[0]);
                StringBuilder sb = new StringBuilder(p[1]);
                String num = Plan.number(c, p[0]);
                if (num != null && !num.isEmpty()) sb.append(" \u00b7 ").append(num);
                String note = Bonds.note(c, p[0]);
                if (note != null && !note.isEmpty()) sb.append("\nNote: ").append(note);
                t.a = sb.toString();
                t.label = "OPEN DOSSIER";
                t.act = new Runnable() { public void run() {
                    talk.startActivity(new Intent(c, DossierAct.class).putExtra("uri", u.toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } };
                return true;
            }
            case "bt": {
                t.sys = "BLUETOOTH AUDIO";
                t.a = "Opening Bluetooth quick-switch sheet";
                talk.runOnUiThread(new Runnable() { public void run() { BtSheet.show(talk); } });
                return true;
            }
            case "ringer": {
                t.sys = "RINGER MODE";
                String mode = r.optString("mode", "vibrate");
                android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                int target = "silent".equals(mode) ? android.media.AudioManager.RINGER_MODE_SILENT
                        : "vibrate".equals(mode) ? android.media.AudioManager.RINGER_MODE_VIBRATE
                        : android.media.AudioManager.RINGER_MODE_NORMAL;
                boolean ok = false;
                try {
                    if (am != null) { am.setRingerMode(target); ok = true; }
                } catch (Throwable e) {
                    if (Priv.ready()) {
                        Priv.run("cmd audio set-ringer-mode " + ("silent".equals(mode) ? "SILENT" : "vibrate".equals(mode) ? "VIBRATE" : "NORMAL"));
                        ok = true;
                    }
                }
                t.a = ok ? ("Ringer set to " + mode.toUpperCase(Locale.ROOT) + ".") : "Silent mode needs Do Not Disturb access or Shizuku.";
                return true;
            }
            case "ocr": {
                t.sys = "OFFLINE OCR";
                t.a = "Opening image picker for on-device OCR\u2026";
                talk.runOnUiThread(new Runnable() { public void run() { talk.pickOcrImage(); } });
                return true;
            }
            default: return false;
        }
    }

    void ghostReply(final String sender, final String incoming, final String key, final boolean canReply) {
        AskAct.Turn t0 = new AskAct.Turn(); t0.q = "Draft reply to " + (sender == null ? "message" : sender);
        talk.job(t0, new AskAct.Job() { public void run(AskAct.Turn t) throws Exception { runGhostReply(t, sender, incoming, key, canReply); } });
    }

    void runGhostReply(final AskAct.Turn t, final String sender, String incoming, final String key, boolean canReply) throws Exception {
        t.sys = "GHOST DRAFT \u00b7 VAULT + SCHEDULE GROUNDED";
        talk.state = "CHECKING VAULT & SCHEDULE\u2026"; talk.redraw();
        String ctx = GhostSkills.ghostDraftContext(talk, sender == null ? "" : sender, incoming == null ? "" : incoming);
        talk.state = null;
        talk.stream(t, "Write one natural, concise reply to the incoming message below, matching its language (English or German) and using the runner's schedule and Obsidian notes where relevant. Output ONLY the reply text, no quotes or preamble.\n\n" + ctx, "Draft the reply", false);
        final String draft = t.a.trim();
        if (canReply && key != null && !draft.isEmpty()) {
            t.label = "SEND REPLY";
            t.act = new Runnable() { public void run() { Link.reply(talk, key, draft); Metro.toast(talk, "Sent to " + sender); } };
        }
    }

    /** a phone setting switched; a line for the transcript */
    static String toggle(Context c, String what, boolean on) {
        String sh = null;
        switch (what) {
            case "wifi": sh = "svc wifi " + (on ? "enable" : "disable"); break;
            case "bluetooth": sh = "svc bluetooth " + (on ? "enable" : "disable"); break;
            case "mobile_data": sh = "svc data " + (on ? "enable" : "disable"); break;
            case "airplane": sh = "cmd connectivity airplane-mode " + (on ? "enable" : "disable"); break;
            case "battery_saver": return Toggles.setSaver(c, on) ? "Battery saver " + (on ? "on" : "off") : "Battery saver needs the secure-settings grant";
            case "location": return Toggles.setLocation(c, on) ? "Location " + (on ? "on" : "off") : "Location needs the secure-settings grant";
            case "auto_rotate": return Toggles.setAutoRotate(c, on) ? "Auto-rotate " + (on ? "on" : "off") : "Auto-rotate needs the modify-settings permission";
            case "torch": Toggles.torch(c); return "Torch switched";
            case "do_not_disturb": {
                return (on ? Modes.all(c, true) : Modes.off(c)) ? "Do not disturb " + (on ? "on" : "off") : "Do not disturb needs TN-HUD's do-not-disturb access";
            }
            default: return "Not a setting TN-HUD can switch";
        }
        if (!Priv.ready()) return "That needs Shizuku running";
        Priv.runAsync(sh, null);
        return what.replace('_', ' ') + " " + (on ? "on" : "off");
    }
}
