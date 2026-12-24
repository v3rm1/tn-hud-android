package com.tokyonight.hud.live;

/**
 * Both volume keys held together: voice from anywhere. A tiny state machine over the key events the accessibility service sees; it
 * says "now" once, when both have been down for the hold time, and again only after both have been let go. Pure (ChordTest).
 */
final class Chord {
    boolean up, down, fired;
    long both;                                                    // when the second key went down; 0 while fewer than two are down

    /** feed one key event: isUp (volume up, else down), pressed (else released), time in ms */
    void key(boolean isUp, boolean pressed, long t) {
        if (isUp) up = pressed; else down = pressed;
        if (up && down) { if (both == 0) both = t; }
        else { both = 0; if (!up && !down) fired = false; }
    }

    /** true once when both keys have been held for holdMs */
    boolean ready(long now, long holdMs) {
        if (fired || both == 0 || now - both < holdMs) return false;
        fired = true;
        return true;
    }
}
