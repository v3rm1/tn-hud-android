package com.tokyonight.hud.live;

/** The phone's data (HudSampler), shared by the lock's wallpaper and the home: both run in the app's one process. */
final class HudBus {
    private HudBus() { }

    /** read, never written, by who draws */
    static volatile HudRenderer.Data data;
    /** the panel's readouts are open: sampled every second instead of every five */
    static volatile boolean fastSample;
}
