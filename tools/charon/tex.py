"""カロンのテクスチャ（素材の見本 64×64 を並べた 512×512）と、光る部分（_glowmask）
  python3 tex.py <charon.png> <charon_glowmask.png>
"""
import math, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from geo import tiles, tile_pos, TILE, TEX

rng = np.random.default_rng(23)
img = np.zeros((TEX, TEX, 4), np.float32)
glow = np.zeros((TEX, TEX, 4), np.float32)
yy, xx = np.mgrid[0:TILE, 0:TILE].astype(np.float32)
BLUE = np.array([150, 190, 255], np.float32)


def noise(scale, oct=3):
    out = np.zeros((TILE, TILE), np.float32)
    amp = 1.0
    for o in range(oct):
        n = rng.random((TILE // scale + 2, TILE // scale + 2)).astype(np.float32)
        im = Image.fromarray((n * 255).astype(np.uint8)).resize((TILE + 2 * scale, TILE + 2 * scale), Image.BICUBIC)
        out += amp * (np.array(im, np.float32)[scale:scale + TILE, scale:scale + TILE] / 255 - 0.5)
        amp *= 0.5
        scale = max(1, scale // 2)
    return out


def col(c):
    return np.array(c, np.float32)[None, None, :]


def put(name, rgb, alpha=None, g=None, gcol=BLUE):
    tx, ty = tile_pos[name]
    img[ty:ty + TILE, tx:tx + TILE, :3] = np.clip(rgb, 0, 255)
    img[ty:ty + TILE, tx:tx + TILE, 3] = 255 if alpha is None else np.clip(alpha, 0, 255)
    if g is not None:
        glow[ty:ty + TILE, tx:tx + TILE, :3] = gcol
        glow[ty:ty + TILE, tx:tx + TILE, 3] = np.clip(g, 0, 1) * 255


def streaks(vertical=True, n=14, seed=0):
    r = np.random.default_rng(seed)
    m = np.zeros((TILE, TILE), np.float32)
    for _ in range(n):
        x = r.integers(0, TILE)
        w = r.integers(1, 3)
        s = r.uniform(-0.18, 0.18)
        if vertical:
            m[:, x:x + w] += s
        else:
            m[x:x + w, :] += s
    return m


# 長衣: 灰色の粗い布。縦の織り目と、すり切れた濃い筋
n = noise(16)
base = np.array([112, 110, 120], np.float32)
k = 1 + 0.22 * n + streaks(True, 18, 1) + 0.08 * np.sin(xx * 1.7)
put('robe', base[None, None, :] * k[..., None])
put('robe_dark', np.array([72, 70, 82], np.float32)[None, None, :] * (1 + 0.25 * noise(12) + streaks(True, 14, 2))[..., None])
put('robe_light', np.array([150, 148, 156], np.float32)[None, None, :] * (1 + 0.15 * noise(12) + streaks(True, 10, 3))[..., None])
# ぼろ: 下が裂けて透ける
nn = noise(8)
tear = (yy / TILE) + 0.55 * nn + 0.35 * np.sin(xx * 0.9 + nn * 3) * (yy / TILE)
alpha = np.where(tear > 0.92, 0, 255).astype(np.float32)
alpha = np.where(rng.random((TILE, TILE)) < 0.04 * (yy / TILE), 0, alpha)
put('rag', np.array([84, 82, 94], np.float32)[None, None, :] * (1 + 0.25 * noise(10) + streaks(True, 12, 4))[..., None], alpha)

# 頭巾の中（顔）: 10×12 のドット絵。灰色の縁・奥は真っ暗・青白く光る吊り目
HOOD = ["GGGGGGGGGG",
        "GgggggggGG",
        "GgDDDDDDgG",
        "GDDDDDDDDG",
        "GDDDDDDDDG",
        "GDEeDDeEDG",
        "GDDDDDDDDG",
        "GDDDDDDDDG",
        "GgDDDDDDgG",
        "GgDDDDDDgG",
        "GGgDDDDgGG",
        "GGGgDDgGGG"]
PAL = {'G': (104, 102, 114), 'g': (70, 68, 80), 'D': (8, 7, 12), 'E': (215, 235, 255), 'e': (120, 160, 230)}
tx, ty = tile_pos['hood_face']
for y, row in enumerate(HOOD):
    for x, ch in enumerate(row):
        img[ty + y, tx + x, :3] = PAL[ch]
        img[ty + y, tx + x, 3] = 255
        if ch in 'Ee':
            glow[ty + y, tx + x, :3] = PAL[ch]
            glow[ty + y, tx + x, 3] = 255 if ch == 'E' else 150

put('void', col([5, 4, 8]) + 0 * yy[..., None])
# 肌: 骨ばった灰色
put('skin', np.array([150, 150, 162], np.float32)[None, None, :] * (1 + 0.18 * noise(6))[..., None])
# 骨
crack = np.zeros((TILE, TILE), np.float32)
im = Image.new('L', (TILE, TILE), 0)
d = ImageDraw.Draw(im)
for _ in range(10):
    x, y = rng.random() * TILE, rng.random() * TILE
    pts = [(x, y)]
    a = rng.random() * math.tau
    for _ in range(5):
        a += rng.normal(0, 0.7)
        x += math.cos(a) * 5
        y += math.sin(a) * 5
        pts.append((x, y))
    d.line(pts, fill=255, width=1)
crack = np.array(im, np.float32) / 255
bn = 1 + 0.12 * noise(10) - 0.35 * crack
put('bone', np.array([222, 214, 194], np.float32)[None, None, :] * bn[..., None])
put('bone_dark', np.array([158, 148, 130], np.float32)[None, None, :] * bn[..., None])
# 背骨（節の継ぎ目の影）
vb = 1 + 0.1 * noise(8) - 0.35 * (np.abs(((yy / 8) % 1) - 0.5) < 0.08) - 0.3 * crack
put('vertebra', np.array([205, 196, 176], np.float32)[None, None, :] * vb[..., None])
# 木: 黒ずんだ板
plank = ((yy // 8) % 2) * 0.1 + streaks(False, 22, 5) * 0.8 + 0.15 * noise(8) - 0.3 * ((yy % 8) < 1)
put('wood', np.array([74, 56, 46], np.float32)[None, None, :] * (1 + plank)[..., None])
put('wood_dark', np.array([42, 33, 29], np.float32)[None, None, :] * (1 + plank * 0.8)[..., None])
put('oar_blade', np.array([64, 50, 42], np.float32)[None, None, :] * (1 + streaks(True, 14, 6) + 0.12 * noise(8))[..., None])
# 鉄の鎖
lk = ((yy % 6) < 1) | ((xx % 6) < 1)
put('iron', np.array([62, 62, 72], np.float32)[None, None, :] * (1 + 0.2 * noise(6) - 0.4 * lk)[..., None])
# 角灯: 青白い炎
fl = np.exp(-(((xx - 32) / 18) ** 2 + ((yy - 34) / 22) ** 2))
lan = col([110, 150, 210]) + col([140, 100, 40]) * fl[..., None]
put('lantern', lan, g=0.5 + 0.5 * fl, gcol=np.array([170, 215, 255], np.float32))
# 怨霊（死者の手・髑髏の尾）: 青紫に渦巻く
sw = np.sin(xx * 0.25 + 4 * noise(12)) * 0.5 + 0.5
sp = col([88, 72, 210]) * (0.75 + 0.5 * sw[..., None]) + col([60, 80, 40]) * (noise(6)[..., None])
put('spirit', sp, g=0.55 + 0.45 * sw, gcol=np.array([150, 130, 255], np.float32))
put('spirit_dark', col([50, 40, 130]) * (0.8 + 0.4 * sw[..., None]), g=0.25 + 0.5 * sw, gcol=np.array([110, 90, 230], np.float32))
put('glow', col([200, 225, 255]) * (1 + 0.08 * noise(6)[..., None]), g=np.ones((TILE, TILE)), gcol=np.array([205, 230, 255], np.float32))
put('eye_glow', col([160, 200, 255]) + 60 * np.exp(-(((xx - 32) / 14) ** 2 + ((yy - 32) / 12) ** 2))[..., None],
    g=np.ones((TILE, TILE)), gcol=np.array([170, 210, 255], np.float32))

# 髑髏の正面（ドット絵）: 小さい髑髏 8×7、大髑髏 20×17
SMALL = ["BBBBBBBB",
         "BhhBBhhB",
         "BhOBBOhB",
         "BBBnnBBB",
         "BBBBBBBB",
         "BtBtBtBB",
         "bBbBbBbb"]
BIG = ["BBBBBBBBBBBBBBBBBBBB",
       "BBBBBBBBBBBBBBBBBBBB",
       "BBBhhhhhBBBBhhhhhBBB",
       "BBhhhhhhhBBhhhhhhhBB",
       "BBhhhOOhhBBhhOOhhhBB",
       "BBhhhOOhhBBhhOOhhhBB",
       "BBBhhhhhBBBBhhhhhBBB",
       "BBBBhhhBBBBBBhhhBBBB",
       "BBBBBBBBBnnBBBBBBBBB",
       "BBBBBBBBnnnnBBBBBBBB",
       "BBBBBBBBnnnnBBBBBBBB",
       "BbBBBBBBBBBBBBBBBBbB",
       "BBbBBBBBBBBBBBBBBbBB",
       "BBBtBtBtBtBtBtBtBBBB",
       "BBBtBtBtBtBtBtBtBBBB",
       "BBBBBBBBBBBBBBBBBBBB",
       "bbBBBBBBBBBBBBBBBBbb"]
SPAL = {'B': (222, 214, 194), 'b': (172, 162, 142), 'h': (24, 18, 30), 'O': (190, 220, 255), 'n': (40, 32, 36), 't': (70, 60, 56)}
for name, art in (('skull_face', SMALL), ('skull_face_big', BIG)):
    tx, ty = tile_pos[name]
    for y, row in enumerate(art):
        for x, ch in enumerate(row):
            img[ty + y, tx + x, :3] = SPAL[ch]
            img[ty + y, tx + x, 3] = 255
            if ch == 'O':
                glow[ty + y, tx + x, :3] = SPAL[ch]
                glow[ty + y, tx + x, 3] = 255

# GeckoLib は、光る所（_glowmask の不透明な所）を元のテクスチャから抜いて光る層だけで描く。
# 半端な不透明度だと透けてしまうので、光る所は完全に不透明にし、強さは色の混ぜ具合で表す。
_ga = glow[..., 3:4] / 255.0
_on = _ga >= 0.35
glow[..., :3] = np.where(_on, img[..., :3] * (1 - _ga) + glow[..., :3] * _ga, 0)
glow[..., 3:4] = np.where(_on, 255, 0)
Image.fromarray(np.clip(img, 0, 255).astype(np.uint8), 'RGBA').save(sys.argv[1])
Image.fromarray(np.clip(glow, 0, 255).astype(np.uint8), 'RGBA').save(sys.argv[2])
print('ok')
