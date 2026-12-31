"""奥義「鎖蛇・水蛟ノ匣」の残りのゲージ（ドット絵）。python3 mizuchi_gauge.py で textures/gui/mizuchi_gauge.png に書き出す。
128×64。1 ドット = 画面の 1 ドット（GUI の倍率に合わせて大きくなる）。球は 26×26
  (0,0) 空の球（輪と、中の暗い所）  (26,0) 満ちた水（ふだん）  (0,26) 満ちた水（残りわずか）  (26,26) 光の照り返しだけ  (0,52) 泡  (52,0) 光る輪（ガード中）
"""
import os
from PIL import Image
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/assets/katanacraft/textures/gui/mizuchi_gauge.png')
N = 26; c = (N - 1) / 2
im = Image.new('RGBA', (128, 64), (0, 0, 0, 0))
def rad(x, y): return ((x - c) ** 2 + (y - c) ** 2) ** .5
def h(s, a=255): return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4)) + (a,)
for y in range(N):
    for x in range(N):
        r = rad(x, y)
        if r > 13: continue
        if r > 11.9: im.putpixel((x, y), h('10141f'))                                                # 外の線
        elif r > 10.45: im.putpixel((x, y), h('8fa3bd' if x + y < N - 5 else '5a6b87' if x + y < N + 7 else '3a465f'))   # 輪（左上から光）
        if 10.45 < r <= 11.9: im.putpixel((52 + x, y), h('e6fbff' if x + y < N - 5 else '9fe2ff' if x + y < N + 7 else '5fb4f0'))
        if r <= 10.45:
            im.putpixel((x, y), h('161c2c', 205) if r > 9.6 else h('202a40', 190))
            for ox, oy, pal in ((26, 0, ('2350b8', '3578dd', '4f9df0')), (0, 26, ('8a2450', 'c23a63', 'ea6480'))):
                k = 0 if (y > 18 or r > 9.6) else 2 if (y < 9) else 1
                im.putpixel((ox + x, oy + y), h(pal[k], 235))
# 照り返し
for x, y in ((8, 5), (9, 5), (7, 6), (6, 7), (6, 8), (5, 9)): im.putpixel((26 + x, 26 + y), (255, 255, 255, 205))
for x, y in ((18, 19), (17, 20)): im.putpixel((26 + x, 26 + y), (255, 255, 255, 70))
# 泡
for x, y in ((1, 0), (0, 1), (2, 1), (1, 2)): im.putpixel((x, 52 + y), (205, 238, 255, 220))
im.putpixel((4, 52), (205, 238, 255, 200))
im.save(OUT)
