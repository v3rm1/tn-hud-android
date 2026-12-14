package com.tokyonight.hud.live;

import android.os.Build;
import android.view.View;
import android.view.WindowInsets;

/**
 * Shared edge-to-edge WindowInsets helper for non-PageView sub-apps: keeps headers clear of
 * the status bar / camera cutout and bottom controls clear of the gesture pill and IME.
 */
final class SubAppChrome {
    private SubAppChrome() { }

    static void pad(final View v, final int leftDp, final int topDp, final int rightDp, final int bottomDp) {
        if (v == null) return;
        final float dp = v.getResources().getDisplayMetrics().density;
        final int l0 = Math.round(leftDp * dp), t0 = Math.round(topDp * dp), r0 = Math.round(rightDp * dp), b0 = Math.round(bottomDp * dp);
        v.setPadding(l0, t0 + Math.round(28 * dp), r0, b0 + Math.round(16 * dp));
        v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                int top = 0, bot = 0, left = 0, right = 0;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                    top = sys.top; bot = sys.bottom; left = sys.left; right = sys.right;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bot = insets.getSystemWindowInsetBottom();
                    left = insets.getSystemWindowInsetLeft();
                    right = insets.getSystemWindowInsetRight();
                }
                view.setPadding(l0 + left, t0 + top, r0 + right, b0 + bot);
                return insets;
            }
        });
        v.requestApplyInsets();
    }
}
