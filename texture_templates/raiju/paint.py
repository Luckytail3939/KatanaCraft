import random, math
from PIL import Image, ImageDraw, ImageFilter
import parts
P = parts.P; uv = parts.pack(); S = parts.SCALE
W, H = parts.TEX_W * S, parts.TEX_H * S
random.seed(11)
base = Image.new('RGBA', (W, H), (0, 0, 0, 0)); bp = base.load()
glow = Image.new('RGBA', (W, H), (0, 0, 0, 0)); gp = glow.load()

def faces(u, v, dx, dy, dz):
    f = {'top': (u+dz, v, dx, dz), 'bottom': (u+dz+dx, v, dx, dz), 'side_a': (u, v+dz, dz, dy),
         'north': (u+dz, v+dz, dx, dy), 'side_b': (u+dz+dx, v+dz, dz, dy), 'south': (u+2*dz+dx, v+dz, dx, dy)}
    return {k: tuple(int(round(t * S)) for t in r) for k, r in f.items()}

def cl(c): return tuple(max(0, min(255, int(x))) for x in c)
def jit(c, a): return cl([ch + random.uniform(-a, a) for ch in c[:3]]) + (255,)
def mix(a, b, t): return tuple(a[i] + (b[i]-a[i]) * t for i in range(3))
def gset(x, y, c, a=255):
    if 0 <= x < W and 0 <= y < H:
        o = gp[x, y]
        if o[3] < a: gp[x, y] = tuple(int(v) for v in c[:3]) + (int(a),)

VIO = (190, 120, 255); VIO_W = (240, 225, 255)

def shade(rect, top, bot, a=8, noise_scale=1.0):
    x, y, w, h = rect
    for j in range(h):
        t = j / max(1, h - 1)
        c = mix(top, bot, t)
        for i in range(w):
            bp[x+i, y+j] = jit(c, a * noise_scale)

def fur_strokes(rect, light, dark, dens=0.06):
    x, y, w, h = rect
    for _ in range(int(w * h * dens)):
        sx = random.randint(x, x+w-1); sy = random.randint(y, y+h-1)
        L = random.randint(2, 6); c = light if random.random() < 0.5 else dark
        for k in range(L):
            yy = sy + k
            xx = sx + (k // 3) * random.choice((-1, 0, 1))
            if x <= xx < x+w and y <= yy < y+h: bp[xx, yy] = jit(c, 5)

def vein(rect, n=1, bright=True):
    x, y, w, h = rect
    if w < 6 or h < 6: return
    for _ in range(n):
        px = random.randint(x + 1, x + w - 2); py = y
        while py < y + h:
            for dx in (0, 1):
                xx = min(x + w - 1, px + dx)
                bp[xx, py] = (150, 95, 215, 255)
                gset(xx, py, VIO_W if (bright and random.random() < 0.3) else VIO, 255)
            # 枝
            if random.random() < 0.04:
                bx, by = px, py
                for k in range(random.randint(3, 8)):
                    bx += random.choice((-1, 1)); by += 1
                    if x <= bx < x+w and y <= by < y+h:
                        bp[bx, by] = (130, 85, 190, 255); gset(bx, by, VIO, 200)
            py += 1
            px += random.choice((-1, 0, 0, 0, 1)); px = max(x + 1, min(x + w - 2, px))

def border(rect, light, dark, t=1):
    x, y, w, h = rect
    for k in range(t):
        for i in range(x, x+w):
            bp[i, y+k] = jit(light, 4); bp[i, y+h-1-k] = jit(dark, 4)
        for j in range(y, y+h):
            bp[x+k, j] = jit(light, 4); bp[x+w-1-k, j] = jit(dark, 4)

FUR_T = (78, 54, 116); FUR_M = (48, 32, 72); FUR_B = (26, 17, 40)
ARM_T = (78, 82, 96); ARM_B = (32, 33, 40)

for p in P:
    for i, c in enumerate(p['cubes']):
        dx, dy, dz = c[3:6]
        u, v = uv[(p['name'], i)]
        f = faces(u, v, dx, dy, dz)
        k = p['kind']
        if k in ('fur', 'head'):
            for name, r in f.items():
                if name == 'top': shade(r, FUR_T, FUR_M, 8)
                elif name == 'bottom': shade(r, FUR_B, FUR_B, 5)
                else: shade(r, FUR_T, FUR_B, 8)
                fur_strokes(r, (96, 70, 140), (20, 12, 32))
                if name not in ('bottom',) and r[2] * r[3] > 300: vein(r, 1 + r[2] * r[3] // 2500)
            if p['name'] == 'head' and i == 0:
                x, y, w, h = f['north']
                for ex in (x + 3, x + w - 3 - 6):    # 目（鋭い横長）
                    for a in range(6):
                        for b in range(3):
                            if (a + b) >= 1 and not (a >= 5 and b == 0):
                                bp[ex+a, y+8+b] = (245, 235, 255, 255); gset(ex+a, y+8+b, VIO_W)
                    for a in range(-2, 8): gset(ex+a, y+11, VIO, 140)
            if p['name'] == 'head' and i == 3:
                x, y, w, h = f['north']
                for a in (3, w - 5):
                    for b in range(2):
                        bp[x+a, y+2+b] = (8, 4, 12, 255); bp[x+a+1, y+2+b] = (8, 4, 12, 255)
            if p['name'] == 'jaw':
                x, y, w, h = f['north']
                for a in range(1, w - 1, 3):   # 牙
                    bp[x+a, y] = (230, 225, 240, 255); bp[x+a, y+1] = (200, 195, 215, 255)
        elif k == 'armor' and len(c) > 6:
            # 磁鉄鉱の塊: 黒鉄色のゴツゴツした岩肌、青い照りの結晶面、ひび、磁気で光る紫の粒
            for name, r in f.items():
                x, y, w, h = r
                top = name == 'top'
                shade(r, (66, 68, 80) if top else (52, 54, 64), (24, 24, 30), 7)
                for _ in range(max(2, w * h // 30)):   # 凹凸（明暗の斑）
                    cx = random.randint(x, x+w-1); cy = random.randint(y, y+h-1); rr = random.randint(1, 3)
                    c2 = (82, 86, 100) if random.random() < 0.5 else (20, 20, 26)
                    for a in range(-rr, rr + 1):
                        for b in range(-rr, rr + 1):
                            if a * a + b * b <= rr * rr and x <= cx+a < x+w and y <= cy+b < y+h:
                                bp[cx+a, cy+b] = jit(c2, 6)
                for _ in range(max(1, w * h // 160)):  # 結晶面の照り
                    cx = random.randint(x, x+w-1); cy = random.randint(y, y+h-1); L = random.randint(3, 8)
                    for t in range(L):
                        xx, yy = cx + t, cy - t // 2
                        if x <= xx < x+w and y <= yy < y+h: bp[xx, yy] = jit((120, 140, 185), 10)
                for _ in range(max(1, w * h // 200)):  # ひび
                    cx = random.randint(x, x+w-1); cy = y
                    while cy < y + h and random.random() < 0.93:
                        bp[cx, cy] = (10, 10, 14, 255)
                        cy += 1; cx = max(x, min(x+w-1, cx + random.choice((-1, 0, 1))))
                for _ in range(max(1, w * h // 260)):  # 磁気で光る粒
                    cx = random.randint(x, x+w-1); cy = random.randint(y, y+h-1)
                    bp[cx, cy] = (200, 150, 255, 255); gset(cx, cy, VIO, 220)
                border(r, (90, 94, 110), (14, 14, 18), 1)
        elif k == 'armor':
            for name, r in f.items():
                shade(r, ARM_T, ARM_B, 5)
                x, y, w, h = r
                # 磁鉄鉱の結晶の面（斜めの照り）
                for _ in range(max(1, w * h // 120)):
                    cx = random.randint(x, x+w-1); cy = random.randint(y, y+h-1); L = random.randint(3, 9)
                    for t in range(L):
                        xx, yy = cx + t, cy - t
                        if x <= xx < x+w and y <= yy < y+h: bp[xx, yy] = jit((110, 130, 170), 10)
                for _ in range(w * h // 40):
                    xx = random.randint(x, x+w-1); yy = random.randint(y, y+h-1)
                    bp[xx, yy] = jit((60, 78, 120), 12)
                border(r, (120, 124, 140), (18, 18, 22), 2 if min(w, h) > 10 else 1)
                if w >= 16 and h >= 10:     # 鋲
                    for xx in range(x + 5, x + w - 4, 14):
                        for yy in (y + 4, y + h - 6):
                            for a in range(2):
                                for b in range(2): bp[xx+a, yy+b] = (170, 175, 190, 255)
                            bp[xx+2, yy+2] = (20, 20, 25, 255)
        elif k == 'mane':
            for name, r in f.items():
                x, y, w, h = r
                shade(r, (60, 60, 72), (30, 30, 38), 3)
                if i == 1 or name in ('top', 'bottom'):
                    # 電池の板: 端の発光帯と目盛
                    for xx in range(x, x+w):
                        for t in range(min(3, h)):
                            bp[xx, y+h-1-t] = (205, 150, 255, 255); gset(xx, y+h-1-t, VIO_W if t == 0 else VIO)
                    for xx in range(x + 3, x + w - 2, 6):
                        for yy in range(y + 1, min(y + h - 3, y + 5)):
                            bp[xx, yy] = (150, 150, 165, 255)
                else:
                    for xx in range(x, x+w): gset(xx, y, VIO, 200)
                border(r, (110, 110, 125), (20, 20, 26), 1)
        elif k == 'organ':
            for name, r in f.items():
                x, y, w, h = r
                shade(r, (60, 40, 90), (30, 20, 50), 5)
                # 蓄電の細胞（六角っぽい粒）
                for yy in range(y + 2, y + h - 2, 5):
                    for xx in range(x + 2 + (yy // 5 % 2) * 2, x + w - 3, 5):
                        for a in range(3):
                            for b in range(3):
                                bp[xx+a, yy+b] = (200, 150, 255, 255); gset(xx+a, yy+b, VIO_W if a == 1 and b == 1 else VIO)
        elif k == 'horn':
            for name, r in f.items():
                x, y, w, h = r
                shade(r, (245, 236, 255), (165, 135, 230), 4)
                # 螺旋の溝
                for yy in range(y, y+h):
                    xx = x + int(((yy - y) * 0.7) % max(1, w))
                    bp[xx, yy] = (130, 100, 200, 255); gset(xx, yy, VIO, 230)
                if i == 1 and p['name'] == 'horn2' or (p['name'] == 'horn' and i == 0):
                    for xx in range(x, x+w):
                        for yy in range(y, y+h): gset(xx, yy, VIO, 160)
        elif k == 'crystal':
            for name, r in f.items():
                shade(r, (240, 220, 255), (150, 110, 230), 6)
                x, y, w, h = r
                for xx in range(x, x+w):
                    for yy in range(y, y+h): gset(xx, yy, VIO, 150)
        elif k == 'fin':
            for name, r in f.items():
                shade(r, (40, 28, 60), (20, 14, 30), 4)
                x, y, w, h = r
                for yy in range(y, y+h):
                    for t in range(2):
                        bp[x+w-1-t, yy] = (180, 120, 250, 255); gset(x+w-1-t, yy, VIO)
        elif k == 'leg':
            for name, r in f.items():
                shade(r, FUR_M, FUR_B, 6); fur_strokes(r, (70, 50, 100), (16, 10, 26), 0.05)
        elif k == 'hoof':
            for name, r in f.items():
                shade(r, (70, 72, 84), (20, 20, 26), 4)
                x, y, w, h = r
                for xx in range(x, x+w): bp[xx, y] = (130, 132, 146, 255)
        elif k == 'tail':
            for name, r in f.items():
                x, y, w, h = r
                if i == 0 or p['name'].startswith('fork'):
                    shade(r, FUR_T, FUR_B, 7); fur_strokes(r, (96, 70, 140), (20, 12, 32), 0.04)
                    if name not in ('top', 'bottom'):
                        for yy in range(y, y+h, 8):  # 節
                            for t in range(2):
                                if yy + t < y + h:
                                    for xx in range(x, x+w): bp[xx, yy+t] = jit(FUR_B, 4)
                    if name == 'top': vein(r, 1)
                else:   # 背の稜（甲殻）
                    shade(r, (90, 70, 130), (40, 30, 60), 4); border(r, (130, 100, 180), (20, 14, 30))
        elif k.startswith('sting'):
            hot = (255, 120, 220) if k.endswith('l') else (120, 150, 255)
            for name, r in f.items():
                x, y, w, h = r
                if i == 0:
                    shade(r, (60, 46, 80), (30, 22, 44), 5)
                    for xx in range(x, x+w):
                        for t in range(3):
                            yy = y + h - 1 - t
                            if yy >= y: bp[xx, yy] = cl(hot) + (255,); gset(xx, yy, hot)
                else:
                    shade(r, mix(hot, (255, 255, 255), 0.5), hot, 4)
                    for xx in range(x, x+w):
                        for yy in range(y, y+h): gset(xx, yy, hot)
        elif k == 'core':
            for name, r in f.items():
                x, y, w, h = r
                for yy in range(y, y+h):
                    for xx in range(x, x+w):
                        d = math.hypot((xx - x - w / 2) / (w / 2 + .01), (yy - y - h / 2) / (h / 2 + .01))
                        c = mix((255, 255, 255), (170, 100, 255), min(1, d))
                        bp[xx, yy] = cl(c) + (255,); gset(xx, yy, c if d < 0.8 else VIO)

base.save('raiju.png'); glow.save('raiju_glowmask.png')

# 分身（雷の幻影）: 本体と同じ配置で、半透明の紫と雷の筋
ph = Image.new('RGBA', (W, H), (0, 0, 0, 0)); pp = ph.load()
for x in range(W):
    for y in range(H):
        if bp[x, y][3]:
            g = gp[x, y]
            a = 110 + random.randint(-20, 20)
            c = (150, 90, 255)
            if g[3] > 0: c, a = (235, 215, 255), 230
            pp[x, y] = c + (a,)
d = ImageDraw.Draw(ph)
for _ in range(500):
    x = random.randint(0, W - 1); y = random.randint(0, H - 1)
    if not bp[x, y][3]: continue
    pts = [(x, y)]
    for s in range(6):
        x += random.randint(-3, 3); y += random.randint(1, 4); pts.append((x, y))
    d.line(pts, fill=(230, 210, 255, 220), width=1)
for x in range(W):
    for y in range(H):
        if not bp[x, y][3]: pp[x, y] = (0, 0, 0, 0)
ph.save('raiju_phantom.png')

# 体を流れる雷（エネルギーの膜）
el = Image.new('RGBA', (128, 128), (0, 0, 0, 0)); d = ImageDraw.Draw(el)
for k in range(14):
    x = random.randint(0, 127); y = random.randint(0, 127)
    pts = [(x, y)]
    for s in range(12):
        x += random.randint(-9, 9); y += random.randint(3, 11); pts.append((x, y))
    for ox in (-128, 0, 128):
        for oy in (-128, 0, 128):
            q = [(a + ox, b + oy) for a, b in pts]
            d.line(q, fill=(120, 60, 220, 140), width=3)
            d.line(q, fill=(200, 150, 255, 255), width=1)
el.save('raiju_electric.png')
print('painted', W, H)
