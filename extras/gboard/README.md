# Gboard theme

Gboard has no theme files outside root, but it takes your own image. These match TN-HUD: black, scanlines, a faint grid, corner brackets and the faction accent along the top edge.

1. Copy the PNG for your accent to the phone (`adb push tn-hud-gboard-netwatch.png /sdcard/Pictures/TN-HUD/`).
2. Gboard › Settings › Theme › *My image* (+) › pick it, keep it unscaled and set the brightness to the darkest step.
3. Turn **Key borders** on.

`make.py` draws them again (`uv run --with pillow python make.py`).
