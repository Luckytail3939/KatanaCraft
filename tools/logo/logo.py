# Tail of the Blade のロゴ（128x128 のドット絵を 4 倍にして 512x512）
# 星空・金の時計の輪・紫の魔法陣・斜めの刀・立体の題字（上: 薄紫 / 下: 炎の橙）
import sys, math, random
import numpy as np
from PIL import Image, ImageFilter

N = 128
random.seed(7)
rng = np.random.default_rng(7)
img = np.zeros((N, N, 3), np.float32)

# ---------------------------------------------------------------- 背景: 紫の星雲
yy, xx = np.mgrid[0:N, 0:N]
cx = cy = 63.5
dist = np.hypot(xx - cx, yy - cy) / 64
def noise(scale, seed):
    r = np.random.default_rng(seed)
    g = r.random((N // scale + 2, N // scale + 2))
    im = Image.fromarray((g * 255).astype(np.uint8)).resize((N + scale * 2, N + scale * 2), Image.BICUBIC)
    return np.array(im)[scale:scale + N, scale:scale + N] / 255.0
neb = 0.55 * noise(16, 1) + 0.3 * noise(8, 2) + 0.15 * noise(4, 3)
dark = [(6, 6, 18), (12, 6, 24), (18, 6, 30), (24, 6, 36), (30, 12, 42), (36, 12, 48), (48, 18, 60)]
v = np.clip(neb * 1.25 - dist * 0.55 + 0.1, 0, 0.999)
idx = (v * len(dark)).astype(int)
for i, c in enumerate(dark):
    img[idx == i] = c
# 星
for _ in range(70):
    x, y = random.randrange(N), random.randrange(N)
    img[y, x] = random.choice([(255, 255, 255), (205, 210, 230), (120, 120, 150), (30, 30, 70)])

def put(x, y, c):
    x, y = int(round(x)), int(round(y))
    if 0 <= x < N and 0 <= y < N:
        img[y, x] = c

def line(x0, y0, x1, y1, c, w=1):
    n = int(max(abs(x1 - x0), abs(y1 - y0)) * 1.5) + 1
    for i in range(n + 1):
        t = i / n
        x, y = x0 + (x1 - x0) * t, y0 + (y1 - y0) * t
        for dx in range(w):
            for dy in range(w):
                put(x + dx - (w - 1) / 2, y + dy - (w - 1) / 2, c)

def circle(r, c, step=0.25):
    a = 0
    while a < math.tau:
        put(cx + math.cos(a) * r, cy + math.sin(a) * r, c)
        a += step / r

# ---------------------------------------------------------------- 紫の魔法陣
PUR, PUR2 = (124, 85, 155), (86, 57, 111)
circle(40, PUR)
circle(37, PUR2)
for k in range(6):   # 六芒星
    a0, a1 = k * math.tau / 6 - math.pi / 2, (k + 2) * math.tau / 6 - math.pi / 2
    line(cx + math.cos(a0) * 37, cy + math.sin(a0) * 37, cx + math.cos(a1) * 37, cy + math.sin(a1) * 37, PUR2)
circle(18, PUR2)

# ---------------------------------------------------------------- 金の時計の輪
GOLD, GOLD2, GOLD3 = (188, 152, 77), (141, 112, 64), (92, 70, 51)
circle(58, GOLD)
circle(57, GOLD2)
circle(50, GOLD3)
circle(49, GOLD2)
for k in range(12):   # 目盛りと、小さな文字盤の印
    a = k * math.tau / 12 - math.pi / 2
    line(cx + math.cos(a) * 50, cy + math.sin(a) * 50, cx + math.cos(a) * 54, cy + math.sin(a) * 54, GOLD)
    mx, my = cx + math.cos(a + 0.26) * 54, cy + math.sin(a + 0.26) * 54
    for dx, dy in random.sample([(0, 0), (1, 0), (0, 1), (-1, 0), (0, -1), (1, 1)], 3):
        put(mx + dx, my + dy, GOLD2)

# ---------------------------------------------------------------- 刀（左下の柄 → 右上の切っ先）
hx, hy = 9, 119          # 柄頭
gx, gy = 34, 94          # 鍔
tx, ty = 121, 7          # 切っ先
dx, dy = tx - gx, ty - gy
L = math.hypot(dx, dy)
ux, uy = dx / L, dy / L          # 刀の向き
px, py = -uy, ux                 # 刀の幅の向き（右下が刃）
def band(x0, y0, length, widths, colors, taper=None):
    """刀の向きに沿った帯。widths の段ごとに色を変える（幅の向きの位置）"""
    n = int(length * 2)
    for i in range(n + 1):
        t = i / n
        x, y = x0 + ux * length * t, y0 + uy * length * t
        k = 1.0 if taper is None else taper(t)
        for w, c in zip(widths, colors):
            put(x + px * w * k, y + py * w * k, c)
# 柄: 紺の柄糸に白い菱目
hl = math.hypot(gx - hx, gy - hy)
n = int(hl * 2)
for i in range(n + 1):
    t = i / n
    x, y = hx + (gx - hx) * t, hy + (gy - hy) * t
    ph = (t * hl) % 4.0
    for w in (-1.5, -0.75, 0, 0.75, 1.5):
        dia = abs(w) * 1.0 < 2.0 - abs(ph - 2.0)
        c = (205, 210, 230) if dia and abs(w) < 1.2 else (30, 30, 70)
        if abs(w) > 1.4:
            c = (15, 15, 35)
        put(x + px * w, y + py * w, c)
put(hx, hy, (250, 205, 80)); put(hx + 1, hy, (211, 173, 83))   # 柄頭の金具
# 鍔（金）: 刀と直角の板
for w in range(-5, 6):
    for d in (0, 0.7, 1.4):
        c = (250, 205, 80) if d < 1 else (141, 112, 64)
        put(gx + px * w * 0.8 + ux * d, gy + py * w * 0.8 + uy * d, c)
# はばき（金）
band(gx + ux * 2, gy + uy * 2, 2.5, [-1, 0, 1], [(211, 173, 83), (250, 205, 80), (211, 173, 83)])
# 刀身: 峰（暗い）・鎬（灰）・地（明るい）・刃（白）。切っ先へ細くなる
bl = L - 3
band(gx + ux * 4.5, gy + uy * 4.5, bl, [-1.6, -0.8, 0, 0.8, 1.6],
     [(120, 120, 150), (190, 195, 215), (230, 230, 245), (255, 255, 255), (205, 210, 230)],
     taper=lambda t: 1.0 - 0.75 * max(0, (t - 0.85) / 0.15))
# 切っ先のきらめき
for d in range(1, 5):
    c = (255, 255, 255) if d < 3 else (205, 210, 230)
    for sx, sy in ((d, 0), (-d, 0), (0, d), (0, -d)):
        put(tx + sx, ty + sy, c)

# ---------------------------------------------------------------- 題字
# 5x7 の太字（1 ドット = 3 px）
G = {
    'T': ["#####", "#####", "..#..", "..#..", "..#..", "..#..", "..#.."],
    'A': [".###.", "##.##", "##.##", "#####", "##.##", "##.##", "##.##"],
    'I': ["#####", ".###.", ".###.", ".###.", ".###.", ".###.", "#####"],
    'L': ["##...", "##...", "##...", "##...", "##...", "#####", "#####"],
    'B': ["####.", "##.##", "##.##", "####.", "##.##", "##.##", "####."],
    'D': ["####.", "##.##", "##.##", "##.##", "##.##", "##.##", "####."],
    'E': ["#####", "##...", "##...", "####.", "##...", "##...", "#####"],
}
# 3x5 の小さい字
S = {
    'o': ["...", "###", "#.#", "#.#", "###"],
    'f': [".##", "#..", "###", "#..", "#.."],
    't': ["#..", "###", "#..", "#..", ".##"],
    'h': ["#..", "#..", "###", "#.#", "#.#"],
    'e': ["###", "#.#", "###", "#..", "###"],
    ' ': ["...", "...", "...", "...", "..."],
}

def text_mask(word, font, sc, gap):
    gw = len(font[word[0]][0])
    gh = len(font[word[0]])
    W = len(word) * gw * sc + (len(word) - 1) * gap
    m = np.zeros((gh * sc, W), bool)
    for i, ch in enumerate(word):
        g = font[ch]
        ox = i * (gw * sc + gap)
        for y, row in enumerate(g):
            for x, c in enumerate(row):
                if c == '#':
                    m[y * sc:(y + 1) * sc, ox + x * sc:ox + (x + 1) * sc] = True
    return m

def shift(m, dx, dy):
    o = np.zeros_like(m)
    H, W = m.shape
    o[max(0, dy):H + min(0, dy), max(0, dx):W + min(0, dx)] = m[max(0, -dy):H - max(0, dy), max(0, -dx):W - max(0, dx)]
    return o

def grow(m, r=1):
    o = m.copy()
    for dx in range(-r, r + 1):
        for dy in range(-r, r + 1):
            o |= shift(m, dx, dy)
    return o

def stamp(word, top, grad, side, edge, glow=None, depth=3, font=G, sc=3, gap=3):
    m = text_mask(word, font, sc, gap)
    H, W = m.shape
    pad = depth + 4
    M = np.zeros((H + pad * 2, W + pad * 2), bool)
    M[pad:pad + H, pad:pad + W] = m
    ox = int(round(64 - (W + pad * 2) / 2))
    oy = top - pad
    ext = np.zeros_like(M)
    for d in range(1, depth + 1):
        ext |= shift(M, 0, d)
    body = M | ext
    out = grow(body, 1)
    if glow is not None:
        gm = Image.fromarray((grow(body, 3) * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2.2))
        ga = np.array(gm) / 255.0 * glow[1]
    for y in range(M.shape[0]):
        for x in range(M.shape[1]):
            X, Y = ox + x, oy + y
            if not (0 <= X < N and 0 <= Y < N):
                continue
            if glow is not None and not out[y, x] and ga[y, x] > 0.02:
                img[Y, X] = img[Y, X] * (1 - ga[y, x]) + np.array(glow[0]) * ga[y, x]
            if out[y, x] and not body[y, x]:
                img[Y, X] = edge
            elif ext[y, x] and not M[y, x]:
                img[Y, X] = side
            elif M[y, x]:
                t = (y - pad) / max(1, H - 1)
                k = min(len(grad) - 1, int(t * len(grad)))
                img[Y, X] = grad[k]

lav = [(255, 255, 255), (248, 247, 252), (242, 240, 250), (236, 232, 248), (230, 225, 246), (224, 218, 243), (218, 210, 241), (214, 206, 240)]
fire = [(255, 255, 240), (255, 235, 186), (255, 220, 162), (255, 205, 138), (255, 190, 114), (255, 175, 90), (255, 160, 66), (255, 150, 52)]
stamp("TAIL", 20, lav, (118, 96, 170), (28, 18, 48))
# 「of the」: 金の小さい字、ふち取り
stamp("of the", 50, [(255, 220, 110), (250, 205, 80), (211, 173, 83)], (141, 112, 64), (28, 18, 48), depth=1, font=S, sc=2, gap=2)
stamp("BLADE", 68, fire, (150, 40, 20), (40, 12, 10), glow=((255, 120, 40), 0.55))

out = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).resize((512, 512), Image.NEAREST)
out.save(sys.argv[1])
