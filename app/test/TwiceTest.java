package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;

/** Twice: which events are at the same time */
public class TwiceTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }
    static HomeData.Item ev(long id, int from, int to, String t) { HomeData.Item e = new HomeData.Item(); e.kind = HomeData.EVENT; e.id = id; e.at = from * 60000L; e.end = to * 60000L; e.title = t; return e; }
    static String with(HomeData.Item e, HomeData.Item... day) { HomeData.Item o = Twice.with(e, new ArrayList<HomeData.Item>(Arrays.asList(day))); return o == null ? null : o.title; }

    public static void main(String[] a) {
        HomeData.Item gym = ev(1, 600, 660, "gym"), call = ev(2, 630, 690, "call"), lunch = ev(3, 660, 720, "lunch"), trip = ev(4, 0, 1440, "trip"), copy = ev(5, 600, 660, "gym");
        is("half an hour in common", with(gym, gym, call, lunch), "call"); is("the one with more of it", with(call, gym, call, ev(6, 640, 690, "review")), "review");
        is("one after the other", with(gym, gym, lunch), null); is("the same event from two calendars", with(gym, gym, copy), null);
        trip.allDay = true; is("all day is not a time", with(gym, gym, trip) + "" + with(trip, gym, trip), "nullnull");
        ArrayList<Tomorrow.Ev> L = new ArrayList<Tomorrow.Ev>(Arrays.asList(new Tomorrow.Ev(gym.at, gym.end, false, "gym"), new Tomorrow.Ev(call.at, call.end, false, "call"))); is("the calendar without it", Twice.others(L, gym).size() + Twice.others(L, gym).get(0).t, "1call");
        System.out.println("TwiceTest ok");
    }
}
