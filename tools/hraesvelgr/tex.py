"""フレースヴェルグのテクスチャ（素材の見本 64×64 を並べた 512×512）と、光る部分（_glowmask）"""
import math, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from geo import tiles, tile_pos, TILE, TEX

rng = np.random.default_rng(23)
img = np.zeros((TEX, TEX, 4), np.float32)
glow = np.zeros((TEX, TEX, 4), np.float32)
TOX = np.array([170, 255, 90], np.float32)
yy, xx = np.mgrid[0:TILE, 0:TILE].astype(np.float32)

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

def put(name, rgb, alpha=None, g=None, gcol=TOX):
    tx, ty = tile_pos[name]
    img[ty:ty + TILE, tx:tx + TILE, :3] = np.clip(rgb, 0, 255)
    img[ty:ty + TILE, tx:tx + TILE, 3] = 255 if alpha is None else alpha
    if g is not None:
        glow[ty:ty + TILE, tx:tx + TILE, :3] = gcol
        glow[ty:ty + TILE, tx:tx + TILE, 3] = np.clip(g, 0, 1) * 255

def scales(base, edge, rows=8, cols=6, n_amt=18, sheen=None):
    """重なった羽（うろこ状）。各羽の先が少し明るく、下に影"""
    h = TILE / rows
    w = TILE / cols
    out = np.zeros((TILE, TILE, 3), np.float32) + base
    r = (yy % h) / h
    off = ((yy // h) % 2) * w / 2
    cx = ((xx + off) % w) / w - 0.5
    tip = np.clip(1 - (np.abs(cx) * 2) ** 2 - (1 - r) * 0.9, 0, 1)    # 下の方が先端
    out = out + (edge - base) * (r ** 2.5)[..., None] * 0.9
    out *= (1 - 0.35 * ((r > 0.88) & (np.abs(cx) < 0.45)))[..., None]   # 先端の影
    out += noise(8)[..., None] * n_amt
    if sheen is not None:
        s = np.clip(noise(16) * 2.5 - 0.3, 0, 1)[..., None] * 0.45
        out = out * (1 - 0.35 * s) + sheen * 0.35 * s
    return out

# 背の羽: 暗い焦げ茶、先が少し明るい。毒を溜めた鳥らしく、ところどころ緑のつや
put('plume', scales(col([52, 40, 34]), col([96, 76, 56]), sheen=col([70, 110, 60])))
put('covert', scales(col([66, 50, 38]), col([128, 100, 70]), rows=7, cols=5, sheen=col([80, 120, 64])))
# 胸: 赤茶に黒い縦すじ
b = col([120, 82, 52]) + noise(6)[..., None] * 30
streak = (np.sin(xx * 0.9 + noise(10) * 6) > 0.55) & (noise(4) > -0.1)
b[streak] *= 0.45
b *= (0.9 + 0.1 * np.sin(yy * 0.6))[..., None]
put('breast', b)
# うなじ: 金色の羽（イヌワシの頭）
n_ = scales(col([150, 112, 52]), col([214, 168, 86]), rows=10, cols=8, n_amt=24)
put('nape', n_)
# 風切羽（軸が x の向き / z の向き）
def feather(horizontal):
    a = yy if horizontal else xx          # 羽の幅の向き
    L = xx if horizontal else yy          # 羽の長さの向き
    c = np.abs(a - TILE / 2) / (TILE / 2)  # 軸からの距離 0..1
    base = col([40, 32, 30]) + noise(6)[..., None] * 10
    barbs = (np.sin((L + a * (1.2 if True else 1)) * 1.3) > 0.7) & (c > 0.08)
    base[barbs] *= 0.78
    base[c < 0.06] = [150, 138, 116]       # 白っぽい軸
    band = (np.sin(L / TILE * math.pi * 7) > 0.85)   # 灰色の帯（イヌワシの風切の帯）
    base[band & (c > 0.06)] = base[band & (c > 0.06)] * 0.6 + np.array([110, 104, 96]) * 0.4
    alpha = np.where(c > 0.96 - 0.08 * (np.sin(L * 0.9) > 0.6), 0, 255)   # 縁のほつれ
    return base, alpha
fx, ax = feather(True)
put('flight_x', fx, ax)
fz, az = feather(False)
put('flight_z', fz, az)
# 脚の羽毛
p = col([104, 78, 52]) + noise(4)[..., None] * 36
p *= (0.85 + 0.15 * np.sin(xx * 1.7 + yy * 0.8))[..., None]
put('pants', p)
# 脛: 黄色い鱗
t = col([196, 168, 70]) + noise(8)[..., None] * 16
sc = ((yy % 6) < 1) | (((xx + (yy // 6 % 2) * 4) % 8) < 1)
t[sc] *= 0.62
put('tarsus', t)
# 爪
tl = col([22, 20, 24]) + noise(8)[..., None] * 10
tl += (np.exp(-((xx - 20) / 6) ** 2))[..., None] * 40
put('talon', tl)
# くちばし: 付け根は灰黄、先は黒
bk = col([150, 140, 108]) + noise(8)[..., None] * 14
bk *= (1 - 0.25 * (yy / TILE))[..., None]
bk[(yy % 9) < 1] *= 0.85
put('beak', bk)
put('beak_tip', col([30, 28, 30]) + noise(8)[..., None] * 10)
# 口の中: 毒で緑に光る
m = col([70, 30, 46]) + noise(6)[..., None] * 16
g = np.clip(noise(6) * 3 + 0.4, 0, 1)
put('mouth', m * (1 - 0.6 * g[..., None]) + TOX * 0.6 * g[..., None], g=g * 0.9)
# 角: くすんだ象牙色の節、割れ目に緑の毒がにじんで光る
hn = col([196, 186, 160]) + noise(8)[..., None] * 22
ridge = (np.sin(yy * 0.9) > 0.55)
hn[ridge] *= 0.75
crack = np.zeros((TILE * 4, TILE * 4), np.uint8)
cim = Image.fromarray(crack); d = ImageDraw.Draw(cim)
for _ in range(3):
    x, y = rng.random() * 256, rng.random() * 256
    pts = [(x, y)]
    for _ in range(6):
        x += rng.normal(0, 24); y += rng.normal(0, 24); pts.append((x, y))
    d.line(pts, fill=255, width=6)
cm = np.array(cim.resize((TILE, TILE), Image.LANCZOS), np.float32) / 255
hn = hn * (1 - cm[..., None] * 0.7) + TOX * 0.5 * cm[..., None]
put('horn', hn, g=cm * 0.8)
hr = hn * 0.7
hr[(yy % 8) < 2] *= 0.6
put('horn_ring', hr, g=cm * 0.8)
put('horn_dark', col([36, 32, 30]) + noise(8)[..., None] * 12)
# 目（マイクラ風の粗いドット）: 面は 12×11 ドット（1ドット＝2テクセル）。重い眉、黄緑に光る目、黒い瞳
e = n_.copy()
eg = np.zeros((TILE, TILE), np.float32)
def px(x0, y0, x1, y1, c, g=None):
    e[y0 * 2:y1 * 2, x0 * 2:x1 * 2] = c
    if g is not None: eg[y0 * 2:y1 * 2, x0 * 2:x1 * 2] = g
px(3, 2, 9, 3, [70, 52, 30])                  # 眉
px(4, 3, 8, 6, [26, 20, 16])                  # 目のふち
px(4, 4, 8, 5, [170, 230, 80], 1.0)           # 光る目
px(5, 3, 7, 4, [140, 200, 60], 0.6)
px(6, 4, 7, 5, [10, 10, 10], 0.0)             # 瞳
put('eye', e, g=eg)

# GeckoLib は、光る所（_glowmask の不透明でない所）を元のテクスチャから抜いて光る層だけで描く。
_ga = glow[..., 3:4] / 255.0
_on = _ga > 0.02
glow[..., :3] = np.where(_on, img[..., :3] * (1 - _ga) + glow[..., :3] * _ga, 0)
glow[..., 3:4] = np.where(_on, 255, 0)
Image.fromarray(np.clip(img, 0, 255).astype(np.uint8), 'RGBA').save(sys.argv[1])
Image.fromarray(np.clip(glow, 0, 255).astype(np.uint8), 'RGBA').save(sys.argv[2])
print('ok')
