"""アラクネのテクスチャ（素材の見本 64×64 を並べた 512×512）と、光る部分（_glowmask）"""
import math, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from geo import tiles, tile_pos, TILE, TEX

rng = np.random.default_rng(11)
img = np.zeros((TEX, TEX, 4), np.float32)
glow = np.zeros((TEX, TEX, 4), np.float32)
MAG = np.array([240, 60, 210], np.float32)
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

def lines_mask(draw_fn, blur=0):
    m = Image.new('L', (TILE * 4, TILE * 4), 0)
    d = ImageDraw.Draw(m)
    draw_fn(d, TILE * 4)
    m = m.resize((TILE, TILE), Image.LANCZOS)
    if blur: m = m.filter(ImageFilter.GaussianBlur(blur))
    return np.array(m, np.float32) / 255

def put(name, rgb, alpha=None, g=None):
    tx, ty = tile_pos[name]
    img[ty:ty + TILE, tx:tx + TILE, :3] = np.clip(rgb, 0, 255)
    img[ty:ty + TILE, tx:tx + TILE, 3] = 255 if alpha is None else alpha
    if g is not None:
        glow[ty:ty + TILE, tx:tx + TILE, :3] = MAG
        glow[ty:ty + TILE, tx:tx + TILE, 3] = np.clip(g, 0, 1) * 255

def col(c):
    return np.array(c, np.float32)[None, None, :]

def veins(n, width, seed_curve=6):
    def f(d, S):
        for _ in range(n):
            x, y = rng.random() * S, rng.random() * S
            a = rng.random() * math.tau
            pts = [(x, y)]
            for _ in range(seed_curve):
                a += rng.normal(0, 0.6)
                x += math.cos(a) * S * 0.08
                y += math.sin(a) * S * 0.08
                pts.append((x, y))
            d.line(pts, fill=255, width=width)
    return f

# 甲殻: 黒紫の板と、細い紫の筋
n = noise(16)
plates = lines_mask(lambda d, S: [d.line([(0, S * k / 4 + S * 0.05 * math.sin(k)), (S, S * k / 4)], fill=255, width=6) for k in range(1, 4)])
v = lines_mask(veins(3, 5))
base = col([22, 12, 32]) * (1 + 0.5 * n[..., None]) * (1 - 0.45 * plates[..., None])
base = base * (1 - v[..., None]) + MAG * v[..., None] * 0.9
put('carapace', base, g=v * 0.9)
# 腹: 黒地に紫の鱗の網目
lat = lines_mask(lambda d, S: [d.arc([S * (i / 3) - S * 0.2, S * (j / 3) - S * 0.15, S * (i / 3) + S * 0.2, S * (j / 3) + S * 0.25], 200, 340, fill=255, width=7)
                               for i in range(4) for j in range(4)])
n = noise(12)
base = col([14, 8, 20]) * (1 + 0.6 * n[..., None])
base = base * (1 - lat[..., None]) + MAG * lat[..., None]
put('abdomen', base, g=lat * 0.85)
# 背の紋（大きな菱形とV字）
def rune(d, S):
    c = S / 2
    d.polygon([(c, S * 0.08), (S * 0.86, c), (c, S * 0.92), (S * 0.14, c)], outline=255, width=14)
    d.polygon([(c, S * 0.28), (S * 0.66, c), (c, S * 0.72), (S * 0.34, c)], fill=255)
    d.line([(S * 0.1, S * 0.12), (c, S * 0.48), (S * 0.9, S * 0.12)], fill=255, width=12)
    d.line([(c, S * 0.0), (c, S * 0.28)], fill=255, width=10)
    d.line([(c, S * 0.72), (c, S)], fill=255, width=10)
r = lines_mask(rune, 0)
n = noise(10)
base = col([14, 8, 20]) * (1 + 0.6 * n[..., None])
base = base * (1 - r[..., None]) + MAG * r[..., None]
put('rune', base, g=r)
# 骨（白い脚）: 白〜薄紫、細い陰の筋
n = noise(20)
gr = (yy / TILE)[..., None]
base = col([232, 226, 244]) * (1 + 0.08 * n[..., None]) * (1 - 0.18 * gr)
put('bone', base)
# 骨の腹側: 紫へ
base2 = base * (1 - gr) + (MAG * 0.75 + col([20, 10, 30]) * 0.25) * gr
put('bone_edge', base2, g=np.clip(gr[..., 0] - 0.55, 0, 1) * 1.6)
# 黒い骨（先・棘）
put('blackbone', col([24, 14, 32]) * (1 + 0.4 * noise(16)[..., None]))
# 肌
put('skin', col([240, 228, 238]) * (1 + 0.04 * noise(24)[..., None]))
# 髪: 白から薄紫へ、縦の筋
strands = (np.sin(xx * 0.9 + noise(8) * 6) * 0.5 + 0.5)[..., None]
grad = (yy / TILE)[..., None]
hair = col([246, 242, 255]) * (1 - grad) + col([200, 180, 230]) * grad
put('hair', hair * (0.88 + 0.12 * strands))
# 黒い装甲（つや）
n = noise(16)
sheen = np.clip(1 - np.abs(yy - TILE * 0.3) / (TILE * 0.18), 0, 1)[..., None]
put('black', col([20, 13, 28]) * (1 + 0.3 * n[..., None]) + col([70, 40, 100]) * sheen * 0.6)
# 白い装甲
n = noise(16)
pl = lines_mask(lambda d, S: [d.line([(S * k / 3, 0), (S * k / 3 + S * 0.1, S)], fill=255, width=4) for k in range(1, 3)])
put('white', col([238, 234, 246]) * (1 + 0.05 * n[..., None]) * (1 - 0.25 * pl[..., None]))
# 裂けた薄紫の布
n = noise(12)
grad = (yy / TILE)[..., None]
cr = lines_mask(veins(5, 4))
sh = col([206, 180, 236]) * (1 - grad) + col([120, 70, 170]) * grad
put('shard', sh * (1 + 0.12 * n[..., None]) * (1 - 0.5 * cr[..., None]))
# 羽の刃: 黒から紫へ（縁が光る）
grad = (yy / TILE)[..., None]
mem = col([18, 10, 26]) * (1 - grad) + MAG * grad * 0.95
put('membrane', mem * (1 + 0.15 * noise(12)[..., None]), g=np.clip(grad[..., 0] * 1.5 - 0.6, 0, 1))
# 光そのもの
put('glow', np.broadcast_to(MAG, (TILE, TILE, 3)).copy(), g=np.ones((TILE, TILE)))
# 柄: 黒に紫の輪
rings = ((yy.astype(int) % 16) < 2)[..., None].astype(np.float32)
put('shaft', col([26, 16, 34]) * (1 - rings) + MAG * rings, g=rings[..., 0])
# 大鎌の刃: 黒、刃先（下側）が紫に光る
edge = np.clip((yy - TILE * 0.62) / (TILE * 0.38), 0, 1)[..., None]
put('scythe_blade', col([16, 10, 24]) * (1 - edge) + MAG * edge, g=edge[..., 0])
put('blade', col([235, 230, 245]) * (1 - edge) + MAG * edge, g=edge[..., 0] * 0.8)
# フード: 黒い布のしわと、紫の縁
n = noise(14)
folds = (np.sin(xx * 0.35 + noise(10) * 4) * 0.5 + 0.5)[..., None]
trim = np.clip(1 - np.abs(yy - TILE * 0.93) / 2.5, 0, 1)
hood = col([16, 11, 22]) * (0.8 + 0.35 * folds) * (1 + 0.2 * n[..., None])
hood = hood * (1 - trim[..., None]) + MAG * trim[..., None]
put('hood', hood, g=trim * 0.9)
put('hood_in', col([8, 5, 12]) * (1 + 0.2 * noise(12)[..., None]))
# 人の顔（24×24 を 5.6 ピクセルの面に）
tx, ty = tile_pos['face']
f = np.zeros((TILE, TILE, 3), np.float32) + col([240, 228, 238])[0]
fi = Image.fromarray(f.astype(np.uint8))
d = ImageDraw.Draw(fi)
# 前髪の影
d.rectangle([0, 0, 23, 4], fill=(236, 230, 250))
d.polygon([(0, 4), (5, 4), (2, 9)], fill=(236, 230, 250))
d.polygon([(23, 4), (18, 4), (21, 9)], fill=(236, 230, 250))
d.polygon([(9, 4), (14, 4), (11, 7)], fill=(236, 230, 250))
for ex in (5, 14):
    d.rectangle([ex, 10, ex + 4, 13], fill=(70, 20, 70))
    d.rectangle([ex + 1, 11, ex + 3, 13], fill=(255, 70, 200))
    d.point([(ex + 1, 11)], fill=(255, 255, 255))
d.line([(10, 18), (13, 18)], fill=(170, 80, 120))
fa = np.array(fi, np.float32)
img[ty:ty + TILE, tx:tx + TILE, :3] = fa
img[ty:ty + TILE, tx:tx + TILE, 3] = 255
for ex in (5, 14):
    glow[ty + 11:ty + 14, tx + ex + 1:tx + ex + 4] = [255, 70, 200, 255]

# ---- 顔のパーツ ----
SKIN = (240, 228, 238)
def tile_img(name, size, bg):
    im = Image.new('RGB', size, bg)
    return im, ImageDraw.Draw(im)
def paste(name, im, glow_mask=None):
    tx, ty = tile_pos[name]
    a = np.array(im, np.float32)
    h, w = a.shape[:2]
    img[ty:ty + TILE, tx:tx + TILE, :3] = np.array(im.resize((1, 1)), np.float32)[0, 0]   # 余白は平均色
    img[ty:ty + TILE, tx:tx + TILE, 3] = 255
    img[ty:ty + h, tx:tx + w, :3] = a
    if glow_mask is not None:
        gm = np.array(glow_mask, np.float32) / 255
        glow[ty:ty + h, tx:tx + w, :3] = a
        glow[ty:ty + h, tx:tx + w, 3] = gm * 255
# 顔の肌（目・口は別のパーツ。頬の赤みだけ）
im, d = tile_img('face_skin', (24, 24), SKIN)
for cx in (4, 19):
    d.ellipse([cx - 2, 15, cx + 2, 17], fill=(244, 206, 222))
paste('face_skin', im)
# 白目（少し影）
im, d = tile_img('eye_white', (32, 30), (250, 246, 252))
d.rectangle([0, 0, 31, 6], fill=(214, 204, 228))
paste('eye_white', im)
# 瞳: 赤紫の虹彩・縦長の黒い瞳孔（蜘蛛らしく）・白い光
im, d = tile_img('iris', (18, 25), (120, 20, 110))
d.ellipse([0, 0, 17, 24], fill=(150, 25, 130))
d.ellipse([2, 3, 15, 23], fill=(235, 60, 190))
d.ellipse([3, 12, 14, 23], fill=(255, 120, 220))
d.rectangle([7, 4, 10, 20], fill=(25, 0, 30))
d.ellipse([3, 4, 7, 9], fill=(255, 255, 255))
d.point([(12, 18), (13, 18)], fill=(255, 240, 255))
gm = Image.new('L', (18, 25), 0)
ImageDraw.Draw(gm).ellipse([2, 3, 15, 23], fill=200)
ImageDraw.Draw(gm).rectangle([7, 4, 10, 20], fill=0)
paste('iris', im, gm)
# まつ毛・眉（黒紫）
put('lash', col([22, 10, 30]) * (1 + 0.15 * noise(8)[..., None]))
# 口の中（暗い赤・上の歯と、小さな牙）
im, d = tile_img('mouth_in', (28, 18), (70, 12, 30))
d.rectangle([0, 0, 27, 3], fill=(245, 240, 248))
d.polygon([(5, 3), (8, 3), (6, 8)], fill=(245, 240, 248))
d.polygon([(20, 3), (23, 3), (22, 8)], fill=(245, 240, 248))
d.ellipse([8, 11, 20, 18], fill=(170, 60, 90))
paste('mouth_in', im)
put('lip', col([150, 60, 100]))
# 縦長の目（10×15 のドット絵）: 黒紫の縁・上は濃く、下へ明るくなる赤紫・縦長の瞳孔・白い光
im = Image.new('RGB', (10, 15), (48, 8, 52))
d = ImageDraw.Draw(im)
for y in range(1, 14):
    k = (y - 1) / 12
    c = (int(150 + 105 * k), int(25 + 95 * k), int(140 + 80 * k))
    d.line([(1, y), (8, y)], fill=c)
d.rectangle([1, 1, 8, 2], fill=(70, 12, 70))          # 上まぶたの影
d.rectangle([4, 4, 5, 11], fill=(30, 0, 36))          # 瞳孔
d.rectangle([6, 3, 7, 5], fill=(255, 255, 255))        # 光
d.point([(2, 11), (3, 11)], fill=(255, 235, 255))
d.line([(0, 0), (9, 0)], fill=(22, 6, 26))
gm = Image.new('L', (10, 15), 0)
ImageDraw.Draw(gm).rectangle([1, 3, 8, 13], fill=210)
ImageDraw.Draw(gm).rectangle([4, 4, 5, 11], fill=0)
paste('eye2', im, gm)
# 蜘蛛の顔（赤紫の目が8つ）
tx, ty = tile_pos['spidereyes']
base = col([22, 12, 32]) * (1 + 0.3 * noise(10)[..., None])
img[ty:ty + TILE, tx:tx + TILE, :3] = base[0] if base.ndim == 4 else base
img[ty:ty + TILE, tx:tx + TILE, 3] = 255
for (ex, ey, r_) in [(9, 6, 3), (22, 6, 3), (5, 11, 2), (26, 11, 2), (12, 12, 2), (19, 12, 2), (14, 4, 2), (17, 4, 2)]:
    yy2, xx2 = np.mgrid[0:TILE, 0:TILE]
    m = ((xx2 - ex) ** 2 + (yy2 - ey) ** 2) <= r_ * r_
    img[ty:ty + TILE, tx:tx + TILE][m] = [255, 60, 150, 255]
    glow[ty:ty + TILE, tx:tx + TILE][m] = [255, 60, 150, 255]

# GeckoLib は、光る所（_glowmask の不透明でない所）を元のテクスチャから抜いて光る層だけで描く。
# 半端な不透明度だとその分だけ透けてしまうので、光る所は「完全に不透明」か「光らない」のどちらかにする。
# 光の強さは、元の色との混ぜ具合（色）で表す。
_ga = glow[..., 3:4] / 255.0
_on = _ga >= 0.35
glow[..., :3] = np.where(_on, img[..., :3] * (1 - _ga) + glow[..., :3] * _ga, 0)
glow[..., 3:4] = np.where(_on, 255, 0)
Image.fromarray(np.clip(img, 0, 255).astype(np.uint8), 'RGBA').save(sys.argv[1])
Image.fromarray(np.clip(glow, 0, 255).astype(np.uint8), 'RGBA').save(sys.argv[2])
print('ok')
