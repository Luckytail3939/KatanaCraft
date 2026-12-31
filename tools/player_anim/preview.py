"""json を読み、ゲームと同じ計算で姿勢を描く確認用の絵（箱の人形）。python3 preview.py 出力.png 向き 名前:時刻,時刻,... """
import sys, math
import numpy as np
from PIL import Image, ImageDraw
import rig
C = {'torso': (90, 95, 165), 'head': (222, 184, 150), 'rightArm': (205, 85, 80), 'leftArm': (85, 165, 95), 'rightLeg': (70, 70, 125), 'leftLeg': (75, 105, 135)}
def quads(fk):
    out = []
    def box(f, a, b, col):
        c = [f((x, y, z)) for x in (a[0], b[0]) for y in (a[1], b[1]) for z in (a[2], b[2])]
        for q, s in (((0, 1, 3, 2), .8), ((4, 5, 7, 6), .8), ((0, 1, 5, 4), 1), ((2, 3, 7, 6), .6), ((0, 2, 6, 4), .92), ((1, 3, 7, 5), .7)):
            out.append(([c[i] for i in q], tuple(int(v * s) for v in col)))
    for p, x0, x1, y0, y1, mid in (('rightArm', -3, 1, -2, 10, 4), ('leftArm', -1, 3, -2, 10, 4), ('rightLeg', -2, 2, 0, 12, 6), ('leftLeg', -2, 2, 0, 12, 6)):
        box(lambda e: fk.limb(p, e, False), (x0, y0, -2), (x1, mid, 2), C[p]); box(lambda e: fk.limb(p, e, True), (x0, mid, -2), (x1, y1, 2), tuple(int(v * .85) for v in C[p]))
    T = fk.rot('torso')
    box(lambda e: fk.upper(T @ np.array(e, float)), (-4, 0, -2), (4, 6, 2), C['torso']); box(lambda e: fk.world(T @ np.array(e, float)), (-4, 6, -2), (4, 12, 2), tuple(int(v * .85) for v in C['torso']))
    H = fk.rot('head'); box(lambda e: fk.upper(H @ np.array(e, float)), (-4, -8, -4), (4, 0, 4), C['head'])
    box(lambda e: fk.upper(H @ np.array(e, float)), (-3, -5, -4.3), (3, -3.6, -4), (40, 40, 60))
    n = 14
    for i in range(-3, n):
        a, b = 2.1 + (21.6 - 2.1) * max(i, 0) / n, 2.1 + (21.6 - 2.1) * (i + 1) / n
        if i < 0: a, b = -3.7 + 1.9 * (i + 3), -1.8 + 1.9 * (i + 3)
        zc = lambda y: .45 - .9 * math.sin(math.pi * min(1, max(0, (y - 2) / 20)))
        w = .75
        out.append(([fk.item((.25, a, zc(a) - w)), fk.item((.25, b, zc(b) - w)), fk.item((.25, b, zc(b))), fk.item((.25, a, zc(a)))], (255, 120, 90) if i >= 0 else (90, 40, 120)))   # 刃の側（赤）
        out.append(([fk.item((.25, a, zc(a))), fk.item((.25, b, zc(b))), fk.item((.25, b, zc(b) + w)), fk.item((.25, a, zc(a) + w))], (235, 238, 250) if i >= 0 else (60, 25, 90)))
    return out
def draw(ch, view, W=300, H=300, label='', trail=None):
    yaw, pitch = view; a, b = math.radians(yaw), math.radians(pitch); d = 5.2
    ctr = np.array([0, 1.0, -.15]); pos = ctr + d * np.array([math.sin(a) * math.cos(b), math.sin(b), -math.cos(a) * math.cos(b)])
    f = rig.unit(ctr - pos); r = rig.unit(np.cross(f, [0, 1, 0])); u = np.cross(r, f); s = H * 1.55
    pj = lambda p: (W / 2 + (p - pos) @ r / ((p - pos) @ f) * s, H / 2 - (p - pos) @ u / ((p - pos) @ f) * s)
    im = Image.new('RGB', (W * 2, H * 2), (188, 200, 214)); dr = ImageDraw.Draw(im); two = lambda q: [(x * 2, y * 2) for x, y in q]
    for gx in range(-3, 3):
        for gz in range(-3, 3): dr.polygon(two([pj(np.array([gx * .5 + x, 0, gz * .5 + z])) for x, z in ((0, 0), (.5, 0), (.5, .5), (0, .5))]), fill=(128, 156, 118) if (gx + gz) % 2 else (118, 146, 108))
    if trail:
        for (p0, q0), (p1, q1) in zip(trail, trail[1:]): dr.polygon(two([pj(p0), pj(p1), pj(q1), pj(q0)]), fill=(205, 190, 245))
    for q, c in sorted(quads(rig.FK(ch)), key=lambda q: -np.mean([(p - pos) @ f for p in q[0]])): dr.polygon(two([pj(p) for p in q]), fill=c)
    im = im.resize((W, H), Image.LANCZOS); ImageDraw.Draw(im).text((5, 4), label, fill=(20, 20, 20)); return im
def trail(at, t, n=2.5):
    o = []
    for x in np.arange(max(0, t - n), t + .01, .25):
        fk = rig.FK(at(x)); o.append((fk.item((.25, 9, 0)), fk.item((.25, 21.6, .9))))
    return o
if __name__ == '__main__':
    view = tuple(float(v) for v in sys.argv[2].split(',')); rows = []
    for a in sys.argv[3:]:
        n, ts = a.split(':'); at = rig.load(n)
        rows.append([draw(at(float(t)), view, label=f'{n} {t}', trail=trail(at, float(t))) for t in ts.split(',')])
    w = max(map(len, rows)); O = Image.new('RGB', (300 * w, 300 * len(rows)), (255, 255, 255))
    for j, r in enumerate(rows):
        for i, m in enumerate(r): O.paste(m, (i * 300, j * 300))
    O.save(sys.argv[1])
