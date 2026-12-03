"""奥義の技名の画像を作る（縦書き・1文字ずつ）
   python3 make_title.py <フォントファイル> <出力先フォルダ>

   右の列に小さく「理外」、左の列に大きく「刻断ち」。白い文字・黒い縁取り・赤いにじみ。
   ゲームで1文字ずつ出すため、文字ごとに切り抜いて保存する。さらに斬り口（ほぼ縦の斜めの線）で
   右側(a)と左側(b)に分ける: ult_title_<番号>_a.png / _b.png（番号 0=理 1=外 2=刻 3=断 4=ち）。
   最後に、UltTitle.java の GLYPHS に貼る位置の表を出力する。
   斬り口の位置を変えたら、UltTitle.java の CUT_* も同じ値にすること。"""
import sys, os
from PIL import Image, ImageDraw, ImageFont, ImageFilter, ImageChops
font_path, out_dir = sys.argv[1], sys.argv[2]
W, H = 640, 1280
BIG, SMALL = 330, 150
big = ImageFont.truetype(font_path, BIG)
small = ImageFont.truetype(font_path, SMALL)
PAD = 40  # にじみの分の余白

def glyph_pos(draw, ch, font, size, cx, y):
    bb = draw.textbbox((0, 0), ch, font=font)
    return (cx - (bb[2] - bb[0]) / 2 - bb[0], y - bb[1] + (size - (bb[3] - bb[1])) / 2)

# 文字と位置（番号順に画面に出る）
chars = []
d0 = ImageDraw.Draw(Image.new('L', (W, H)))
y = 60
for ch in "理外":
    chars.append((ch, small, glyph_pos(d0, ch, small, SMALL, 535, y), 6)); y += SMALL + 10
y = 150
for ch in "刻断ち":
    chars.append((ch, big, glyph_pos(d0, ch, big, BIG, 250, y), 12)); y += BIG + 20

X0, Y0, X1, Y1 = 200, 1240, 330, 40
k = (X1 - X0) / (Y1 - Y0)
side = Image.new('L', (W, H), 0)
ImageDraw.Draw(side).polygon([(X0 + (0 - Y0) * k, 0), (W, 0), (W, H), (X0 + (H - Y0) * k, H)], fill=255)
other = side.point(lambda v: 255 - v)

grad = Image.new('RGBA', (W, H)); px = grad.load()
for yy in range(H):
    t = min(1, max(0, (yy - 300) / 900))
    c = (255, int(255 - 75 * t), int(255 - 85 * t), 255)
    for xx in range(W): px[xx, yy] = c

rows = []
for i, (ch, font, pos, sw) in enumerate(chars):
    mask = Image.new('L', (W, H), 0); ImageDraw.Draw(mask).text(pos, ch, font=font, fill=255)
    stroke = Image.new('L', (W, H), 0); ImageDraw.Draw(stroke).text(pos, ch, font=font, fill=255, stroke_width=sw, stroke_fill=255)
    glow = stroke.filter(ImageFilter.GaussianBlur(26 if font is big else 16))
    img = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    red = Image.new('RGBA', (W, H), (205, 8, 20, 255)); red.putalpha(glow.point(lambda v: min(255, int(v * 1.7))))
    img = Image.alpha_composite(img, red)
    black = Image.new('RGBA', (W, H), (8, 2, 4, 255)); black.putalpha(stroke)
    img = Image.alpha_composite(img, black)
    f = grad.copy(); f.putalpha(mask); img = Image.alpha_composite(img, f)
    l, t, r, b = stroke.getbbox()
    box = (max(0, l - PAD), max(0, t - PAD), min(W, r + PAD), min(H, b + PAD))
    a = img.copy(); a.putalpha(ImageChops.multiply(img.getchannel('A'), side))
    bpart = img.copy(); bpart.putalpha(ImageChops.multiply(img.getchannel('A'), other))
    a.crop(box).save(os.path.join(out_dir, f'ult_title_{i}_a.png'))
    bpart.crop(box).save(os.path.join(out_dir, f'ult_title_{i}_b.png'))
    rows.append(box)

print('    private static final int[][] GLYPHS = {')
for (l, t, r, b), (ch, *_ ) in zip(rows, chars):
    print(f'            {{{l}, {t}, {r - l}, {b - t}}}, // {ch}')
print('    };')
