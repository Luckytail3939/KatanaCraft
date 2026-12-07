import random, math
from PIL import Image, ImageDraw
import parts
P = parts.P; uv = parts.pack(); W, H = parts.TEX_W, parts.TEX_H
random.seed(7)
base = Image.new('RGBA', (W, H), (0, 0, 0, 0))
glow = Image.new('RGBA', (W, H), (0, 0, 0, 0))
bp = base.load(); gp = glow.load()

def faces(u, v, dx, dy, dz):
    return {'top': (u+dz, v, dx, dz), 'bottom': (u+dz+dx, v, dx, dz),
            'side_a': (u, v+dz, dz, dy), 'north': (u+dz, v+dz, dx, dy),
            'side_b': (u+dz+dx, v+dz, dz, dy), 'south': (u+2*dz+dx, v+dz, dx, dy)}

def jitter(c, a=10):
    return tuple(max(0, min(255, int(ch + random.uniform(-a, a)))) for ch in c[:3]) + (255,)

def mix(a, b, t):
    return tuple(int(a[i] + (b[i]-a[i]) * t) for i in range(3)) + (255,)

def fill(rect, col, a=10):
    x, y, w, h = rect
    for i in range(x, x+w):
        for j in range(y, y+h):
            bp[i, j] = jitter(col, a)

def gset(x, y, c):
    if 0 <= x < W and 0 <= y < H: gp[x, y] = c

FUR = (44, 30, 66); FUR_L = (70, 48, 104); FUR_D = (26, 17, 40)
ARM = (40, 42, 50); ARM_L = (92, 96, 112); ARM_S = (70, 90, 130)
VIO = (190, 120, 255, 255); VIO_W = (235, 215, 255, 255)

def lightning_vein(rect, n=1):
    x, y, w, h = rect
    if w < 3 or h < 3: return
    for _ in range(n):
        px = random.randint(x, x+w-1); py = y
        while py < y + h:
            gset(px, py, VIO if random.random() < 0.8 else VIO_W)
            bp[px, py] = (120, 80, 170, 255)
            py += 1; px += random.choice((-1, 0, 0, 1)); px = max(x, min(x+w-1, px))

for p in P:
    for i, c in enumerate(p['cubes']):
        dx, dy, dz = [int(round(v)) for v in c[3:6]]
        u, v = uv[(p['name'], i)]
        f = faces(u, v, dx, dy, dz)
        k = p['kind']
        if k in ('fur', 'head'):
            for name, r in f.items():
                col = FUR_L if name == 'top' else (FUR_D if name == 'bottom' else FUR)
                fill(r, col, 9)
                # 毛並みの筋
                x, y, w, h = r
                for _ in range(w * h // 18):
                    xx = random.randint(x, x+w-1); yy = random.randint(y, y+h-1)
                    bp[xx, yy] = jitter(FUR_L if random.random() < .5 else FUR_D, 6)
                if name != 'bottom' and w * h > 40:
                    lightning_vein(r, 1 + w * h // 160)
            if k == 'head' and i == 0:
                x, y, w, h = f['north']
                for ex in (x + 1, x + w - 3):  # 目
                    for a in range(2):
                        for b in range(2):
                            bp[ex+a, y+2+b] = (230, 210, 255, 255); gset(ex+a, y+2+b, VIO_W)
                    gset(ex-1, y+2, VIO); gset(ex+2, y+3, VIO)
            if k == 'head' and i == 1:
                x, y, w, h = f['north']
                for a in (1, w-2): bp[x+a, y+1] = (10, 6, 14, 255)  # 鼻
        elif k == 'armor':
            for name, r in f.items():
                fill(r, ARM, 6)
                x, y, w, h = r
                for xx in range(x, x+w):  # 縁
                    bp[xx, y] = jitter(ARM_L, 6); bp[xx, y+h-1] = jitter((28, 29, 34), 4)
                for yy in range(y, y+h):
                    bp[x, yy] = jitter(ARM_L, 6); bp[x+w-1, yy] = jitter((28, 29, 34), 4)
                for _ in range(w * h // 25):  # 磁鉄鉱の青い照り
                    xx = random.randint(x, x+w-1); yy = random.randint(y, y+h-1)
                    bp[xx, yy] = jitter(ARM_S, 12)
                if w >= 6 and h >= 3:  # 鋲
                    for xx in range(x + 2, x + w - 1, 5):
                        bp[xx, y + 1] = (150, 155, 170, 255)
        elif k == 'mane':
            for name, r in f.items():
                fill(r, (36, 36, 44), 5)
                x, y, w, h = r
                if name in ('top', 'bottom'):
                    for xx in range(x, x+w):  # 端の発光帯（蓄電）
                        bp[xx, y+h-1] = (200, 140, 255, 255); gset(xx, y+h-1, VIO)
                    for xx in range(x+1, x+w-1, 3):
                        bp[xx, y+1] = (120, 120, 135, 255)
                else:
                    for xx in range(x, x+w): gset(xx, y, VIO)
        elif k == 'horn':
            for name, r in f.items():
                x, y, w, h = r
                for yy in range(y, y+h):
                    t = (yy - y) / max(1, h - 1)
                    for xx in range(x, x+w):
                        bp[xx, yy] = jitter(mix((240, 228, 255), (170, 140, 230), t), 6)
                if h > 3:
                    cx = x + w // 2
                    for yy in range(y, y+h, 1):
                        if random.random() < .7: gset(cx, yy, (200, 160, 255, 200))
        elif k == 'fin':
            for name, r in f.items():
                fill(r, FUR_D, 5)
                x, y, w, h = r
                for yy in range(y, y+h): gset(x+w-1, yy, VIO); bp[x+w-1, yy] = (170, 110, 240, 255)
        elif k == 'leg':
            for name, r in f.items():
                fill(r, FUR_D if i == 0 else (30, 30, 36), 6)
                if i == 1:
                    x, y, w, h = r
                    for xx in range(x, x+w): bp[xx, y] = (90, 92, 104, 255)
        elif k == 'tail':
            for name, r in f.items():
                fill(r, FUR, 8)
                x, y, w, h = r
                for yy in range(y, y+h):  # 節
                    if (yy - y) % 3 == 0 and name not in ('top', 'bottom'):
                        for xx in range(x, x+w): bp[xx, yy] = jitter(FUR_D, 4)
                if name == 'top': lightning_vein(r, 1)
        elif k.startswith('sting'):
            hot = (255, 120, 220) if k.endswith('l') else (120, 150, 255)
            for name, r in f.items():
                x, y, w, h = r
                fill(r, (40, 32, 52) if i == 0 else hot, 6)
                for yy in range(y, y+h):
                    for xx in range(x, x+w):
                        if i == 1 or (yy - y) >= h - 2: gset(xx, yy, hot + (255,))
        elif k == 'core':
            for name, r in f.items():
                x, y, w, h = r
                for yy in range(y, y+h):
                    for xx in range(x, x+w):
                        bp[xx, yy] = (240, 220, 255, 255); gset(xx, yy, VIO_W)

base.save('raiju.png'); glow.save('raiju_glow.png')

# 体を覆う紫の雷（クリーパーの帯電と同じ「流れる」模様）
el = Image.new('RGBA', (64, 64), (0, 0, 0, 0)); d = ImageDraw.Draw(el)
for k in range(9):
    x = random.randint(0, 63); y = random.randint(0, 63)
    pts = [(x, y)]
    for s in range(10):
        x += random.randint(-6, 6); y += random.randint(2, 7)
        pts.append((x, y))
    for dx in (-64, 0, 64):
        for dy in (-64, 0, 64):
            d.line([(a + dx, b + dy) for a, b in pts], fill=(170, 100, 255, 255), width=1)
            d.line([(a + dx + 1, b + dy) for a, b in pts], fill=(90, 40, 170, 160), width=1)
el.save('raiju_electric.png')

# Java のモデル定義
def f(v):
    s = ('%.3f' % v).rstrip('0').rstrip('.')
    if s in ('-0', ''): s = '0'
    return s + 'F'
lines = []
for p in P:
    parent = 'root' if p['parent'] == 'root' else p['parent']
    cb = 'CubeListBuilder.create()'
    for i, c in enumerate(p['cubes']):
        u, v = uv[(p['name'], i)]
        cb += '.texOffs(%d, %d).addBox(%s, %s, %s, %s, %s, %s, def)' % ((u, v) + tuple(f(x) for x in c))
    px, py, pz = p['pivot']; rx, ry, rz = p['rot']
    lines.append('        PartDefinition %s = %s.addOrReplaceChild("%s", %s,\n                PartPose.offsetAndRotation(%s, %s, %s, %s, %s, %s));'
                 % (p['name'], parent, p['name'], cb, f(px), f(py), f(pz), f(rx), f(ry), f(rz)))
open('model_parts.txt', 'w').write('\n'.join(lines))
print('ok', len(lines))
