"""Render the TN-HUD Gboard background (Gboard > Theme > My image): black, scanlines, a faint
Night City grid, chamfered corner brackets and an accent edge along the top. One PNG per faction
accent, sized for a 1440-wide phone keyboard. Run: uv run --with pillow python make.py"""
from PIL import Image, ImageDraw, ImageFilter

W, H = 1440, 1160
ACCENTS = {"netwatch": (125, 207, 255), "voodoo": (187, 154, 247), "militech": (224, 175, 104), "arasaka": (247, 118, 142)}

for name, acc in ACCENTS.items():
    im = Image.new("RGB", (W, H), (0, 0, 0))
    d = ImageDraw.Draw(im)
    for x in range(0, W, 120):                       # the grid, barely there
        d.line([(x, 0), (x, H)], fill=(10, 12, 18), width=1)
    for y in range(0, H, 120):
        d.line([(0, y), (W, y)], fill=(10, 12, 18), width=1)
    glow = Image.new("RGB", (W, H), (0, 0, 0))       # accent edge along the top, with a soft glow
    g = ImageDraw.Draw(glow)
    g.rectangle([0, 0, W, 6], fill=acc)
    glow = glow.filter(ImageFilter.GaussianBlur(14))
    im = Image.blend(im, glow, 0.55)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, W, 3], fill=acc)
    d.polygon([(W - 90, 0), (W, 0), (W, 90)], fill=(0, 0, 0))   # cut top-right corner
    d.line([(W - 90, 3), (W - 3, 90)], fill=acc, width=3)
    s, t = 46, 3                                     # corner brackets
    for (x, y, dx, dy) in [(28, 40, 1, 1), (W - 28, H - 28, -1, -1), (28, H - 28, 1, -1)]:
        d.line([(x, y), (x + dx * s, y)], fill=acc, width=t)
        d.line([(x, y), (x, y + dy * s)], fill=acc, width=t)
    for i in range(24):                              # range ticks along the bottom
        x = 120 + i * 50
        d.line([(x, H - 20), (x, H - 20 - (14 if i % 6 == 0 else 7))], fill=tuple(c // 3 for c in acc), width=2)
    lines = Image.new("L", (W, H), 0)                # scanlines, one dark row in four
    ld = ImageDraw.Draw(lines)
    for y in range(0, H, 4):
        ld.line([(0, y), (W, y)], fill=60)
    im = Image.composite(Image.new("RGB", (W, H), (0, 0, 0)), im, lines)
    im.save(f"tn-hud-gboard-{name}.png", optimize=True)
    print(f"tn-hud-gboard-{name}.png")

# Tokyo Night proper: the night-blue base (#16161e -> #1a1b26) Gboard's translucent keys sit on, a faint #24283b grid,
# a blue-to-magenta edge along the top and blue / cyan corner brackets. Use it at full brightness.
BG0, BG1, GRID = (22, 22, 30), (26, 27, 38), (36, 40, 59)
BLUE, MAG, CYAN = (122, 162, 247), (187, 154, 247), (125, 207, 255)
im = Image.new("RGB", (W, H))
d = ImageDraw.Draw(im)
for y in range(H):
    t = y / H
    d.line([(0, y), (W, y)], fill=tuple(round(a + (b - a) * t) for a, b in zip(BG0, BG1)))
for x in range(0, W, 96):
    d.line([(x, 0), (x, H)], fill=GRID, width=1)
for y in range(0, H, 96):
    d.line([(0, y), (W, y)], fill=GRID, width=1)
edge = Image.new("RGB", (W, 8))
ed = ImageDraw.Draw(edge)
for x in range(W):
    t = x / W
    ed.line([(x, 0), (x, 8)], fill=tuple(round(a + (b - a) * t) for a, b in zip(BLUE, MAG)))
glow = Image.new("RGB", (W, H), (0, 0, 0)); glow.paste(edge, (0, 0)); glow = glow.filter(ImageFilter.GaussianBlur(18))
im = Image.blend(im, Image.composite(glow, im, Image.new("L", (W, H), 255)), 0.35)
im.paste(edge.crop((0, 0, W, 4)), (0, 0))
d = ImageDraw.Draw(im)
d.polygon([(W - 96, 0), (W, 0), (W, 96)], fill=BG0)
d.line([(W - 96, 3), (W - 3, 96)], fill=MAG, width=3)
for (x, y, dx, dy, c) in [(28, 40, 1, 1, BLUE), (W - 28, H - 28, -1, -1, MAG), (28, H - 28, 1, -1, CYAN)]:
    d.line([(x, y), (x + dx * 46, y)], fill=c, width=3)
    d.line([(x, y), (x, y + dy * 46)], fill=c, width=3)
im.save("tn-hud-gboard-tokyonight.png", optimize=True)
print("tn-hud-gboard-tokyonight.png")
