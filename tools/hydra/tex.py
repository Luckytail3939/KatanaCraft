"""ヒュドラのテクスチャ（素材の見本 64×64 を並べた 512×512）と光る部分（_glowmask）。青みの強い鱗、クリーム色の腹板、紫に光る目・口"""
import math, sys
import numpy as np
from PIL import Image
from geo import tiles, tile_pos, TILE, TEX

rng = np.random.default_rng(41)
img = np.zeros((TEX, TEX, 4), np.float32)
glow = np.zeros((TEX, TEX, 4), np.float32)
PURPLE = np.array([196, 110, 255], np.float32)
yy, xx = np.mgrid[0:TILE, 0:TILE].astype(np.float32)

def noise(scale, oct=3):
    out = np.zeros((TILE, TILE), np.float32); amp = 1.0
    for _ in range(oct):
        n = rng.random((TILE // scale + 2, TILE // scale + 2)).astype(np.float32)
        im = Image.fromarray((n * 255).astype(np.uint8)).resize((TILE + 2 * scale, TILE + 2 * scale), Image.BICUBIC)
        out += amp * (np.array(im, np.float32)[scale:scale + TILE, scale:scale + TILE] / 255 - 0.5)
        amp *= 0.5; scale = max(1, scale // 2)
    return out

def col(c): return np.array(c, np.float32)[None, None, :]

def put(name, rgb, alpha=None, g=None, gcol=PURPLE):
    tx, ty = tile_pos[name]
    img[ty:ty + TILE, tx:tx + TILE, :3] = np.clip(rgb, 0, 255)
    img[ty:ty + TILE, tx:tx + TILE, 3] = 255 if alpha is None else alpha
    if g is not None:
        glow[ty:ty + TILE, tx:tx + TILE, :3] = gcol
        glow[ty:ty + TILE, tx:tx + TILE, 3] = np.clip(g, 0, 1) * 255

def scales(base, rim, size=8, n_amt=14, spark=0.0):
    """六角に近い鱗。縁が明るい（水色）、中が濃い紺"""
    h = size; w = size
    r = (yy % h) / h
    off = ((yy // h) % 2) * w / 2
    cx = ((xx + off) % w) / w - 0.5
    cy = r - 0.5
    d = np.sqrt(cx ** 2 * 1.2 + cy ** 2)
    edge = np.clip((d - 0.33) / 0.17, 0, 1)
    out = base + (rim - base) * edge[..., None] * 0.38 + (noise(16)[..., None] * 30)
    out = out * (1 - 0.25 * np.clip(cy, 0, 1)[..., None] * 2)   # 下側に影
    out += noise(8)[..., None] * n_amt
    if spark > 0:
        sp = (rng.random((TILE, TILE)) < spark) & (edge > 0.5)
        out[sp] = rim[0, 0] * 1.3
    return out

put('scale', scales(col([28, 44, 98]), col([70, 170, 210]), spark=0.02))
put('scale2', scales(col([20, 30, 70]), col([50, 110, 170]), size=6))
put('head', scales(col([30, 48, 104]), col([86, 190, 225]), size=5, spark=0.03))
# 腹板: クリーム色の横縞の板
b = col([214, 208, 190]) + noise(6)[..., None] * 16
b[(yy % 10) < 1.5] *= 0.62
b *= (1 - 0.12 * np.abs(xx - 32) / 32)[..., None]
put('belly', b)
# ひれ: 青い膜に骨のすじ。縁が水色、先がぎざぎざ
f = col([34, 70, 140]) + noise(10)[..., None] * 18
rays = (np.abs(np.sin(xx * 0.38 + yy * 0.05)) > 0.93)
f[rays] = f[rays] * 0.55 + np.array([170, 200, 230]) * 0.45
f = f * (0.85 + 0.3 * (yy / TILE))[..., None]
edge = yy > TILE - 6
f[edge] = f[edge] * 0.5 + np.array([80, 210, 230]) * 0.5
alpha = np.where((yy > TILE - 3) & (np.sin(xx * 0.8) > 0.2), 0, 255)
put('fin', f, alpha)
# 背びれ（縦の骨のすじ）
s = col([32, 60, 130]) + noise(10)[..., None] * 16
s[(np.abs(np.sin(xx * 0.45)) > 0.92)] = [160, 196, 230]
s[yy < 4] = s[yy < 4] * 0.4 + np.array([80, 220, 235]) * 0.6
put('sail', s, np.where((yy < 2) & (np.sin(xx * 0.9) > 0.3), 0, 255))
# 棘・角・牙
sp = col([170, 182, 205]) + noise(6)[..., None] * 18
sp[(yy % 7) < 1] *= 0.7
put('spike', sp)
hn = col([46, 50, 74]) + noise(6)[..., None] * 14
hn[(yy % 6) < 1] = hn[(yy % 6) < 1] * 0.6 + np.array([120, 200, 230]) * 0.3
put('horn', hn)
put('tooth', col([232, 226, 208]) + noise(8)[..., None] * 10)
# 口の中: 紫に光る毒
m = col([64, 20, 70]) + noise(6)[..., None] * 16
g = np.clip(noise(6) * 3 + 0.5, 0, 1)
put('mouth', m * (1 - 0.6 * g[..., None]) + PURPLE * 0.6 * g[..., None], g=g * 0.95)
# 脇腹の斑・切り口
put('glowspot', col([160, 90, 230]), g=np.ones((TILE, TILE)) * 0.9)
st = col([120, 40, 110]) + noise(4)[..., None] * 40
put('stump', st, g=np.clip(noise(4) * 2 + 0.3, 0, 1) * 0.6)
# 目（マイクラ風の粗いドット）: 面は 24×20 ドット。重い眉の下に、紫に光る切れ長の目と縦の瞳
e = scales(col([30, 48, 104]), col([86, 190, 225]), size=5)
eg = np.zeros((TILE, TILE), np.float32)
def px(x0, y0, x1, y1, c, g=None):
    e[y0:y1, x0:x1] = c
    if g is not None: eg[y0:y1, x0:x1] = g
px(4, 3, 20, 5, [16, 22, 46])                 # 眉の影
px(5, 5, 19, 11, [10, 10, 20])                # 目のくぼみ
px(6, 6, 18, 10, [190, 110, 255], 1.0)        # 光る目
px(7, 5, 17, 6, [120, 60, 200], 0.5)
px(11, 6, 13, 10, [40, 0, 50], 0.0)           # 縦の瞳
px(18, 8, 20, 9, [170, 90, 240], 0.7)         # 目じり
px(4, 8, 6, 9, [170, 90, 240], 0.7)
put('eye', e, g=eg)

_ga = glow[..., 3:4] / 255.0
_on = _ga > 0.02
glow[..., :3] = np.where(_on, img[..., :3] * (1 - _ga) + glow[..., :3] * _ga, 0)
glow[..., 3:4] = np.where(_on, 255, 0)
Image.fromarray(np.clip(img, 0, 255).astype(np.uint8), 'RGBA').save(sys.argv[1])
Image.fromarray(np.clip(glow, 0, 255).astype(np.uint8), 'RGBA').save(sys.argv[2])
print('ok')
