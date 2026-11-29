# Gboard theme

Gboard has no theme files outside root, but it takes your own image. These match TN-HUD: black, scanlines, a faint grid, corner brackets and the faction accent along the top edge.

1. `tn-hud-gboard-tokyonight.png` is Tokyo Night proper (night-blue base, blue-to-magenta edge); the others are black with one faction accent. Copy one to the phone (`adb push tn-hud-gboard-netwatch.png /sdcard/Pictures/TN-HUD/`).
2. Gboard › Settings › Theme › *My image* (+) › pick it, keep it unscaled; brightness at full for the Tokyo Night one (darker steps turn it black), darkest for the black ones.
3. Turn **Key borders** on.

`make.py` draws them again (`uv run --with pillow python make.py`).

Gboard only takes a background image: its keys keep Gboard's own translucent colours. For exact Tokyo Night keys and text (#1a1b26, #24283b, #c0caf5, #7aa2f7), HeliBoard (F-Droid) has a fully custom colour theme.
