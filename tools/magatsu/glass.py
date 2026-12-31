"""禍津大蜘蛛の終わり: 噛まれて割れるレンズのひびと、砕けて飛び散る破片を作る。python3 glass.py
  textures/fx/magatsu_glass_1〜3.png  一噛みごとのひび（R: ひびの明るさ、G・B: 破片の傾き、A: ひびが届く早さ。衝撃点に近いほど大きい）
  fx/magatsu_shards.json              厚みのあるガラスの破片の形（MagatsuLost が立体で描く）。座標は 画面の高さ = 1、中心が (0, 0)、上が +
    cells: ひびごとの欠片 [中心x, 中心y, 傾きx, 傾きy, 衝撃点からの距離]、shards: p 角 / t 三角の番号 / e 辺が割れる段 / g 属する欠片
割れ方: 衝撃点のまわりは粉々、そこからまっすぐな放射状のひびが走り、離れるほど大きな破片になる（ひびを走らせ、枝分かれさせて作る）
"""
import json, math, os
import numpy as np, cv2
from shapely.geometry import Polygon, box
from shapely.strtree import STRtree
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/assets/katanacraft/')
W, H = 1920, 1080; HX = W / H / 2 * 1.02; FRAME = box(-HX, -.51, HX, .51)      # 16:9 の画面（横はみ出しは引き延ばす）
IMPACT = [((-.42, .20), 15, 5), ((.46, -.16), 13, 9), ((-.03, .02), 17, 14)]      # 位置, 放射の数, 乱数
class Ray:
    """衝撃点から外へ走るひび（ほとんどまっすぐで、わずかに曲がる）"""
    def __init__(s, r, a, r0=0.): s.a, s.r0, s.f, s.p, s.k = a, r0, r.uniform(2, 5), r.uniform(0, 6.28), r.normal(0, .035)
    def at(s, c, d): x = max(0, d - s.r0); a = s.a + s.k * x + .012 * math.sin(x * s.f * 3 + s.p) * min(1, x * 4); return np.array([c[0] + d * math.cos(a), c[1] + d * math.sin(a)])
    def side(s, c, a, b): n = max(1, int(abs(b - a) / .09)); return [s.at(c, a + (b - a) * i / n) for i in range(n + 1)]
def cells(c, n, seed):
    r = np.random.default_rng(seed); out = []
    def poly(pts):
        q = Polygon(pts).buffer(0).intersection(FRAME)
        for g in (q.geoms if hasattr(q, 'geoms') else [q]):
            if g.geom_type == 'Polygon' and g.area > 1e-7: out.append(g)
    def sector(A, B, ra, rb):
        """二本の放射状のひびの間を、横のひびで区切りながら外へ。広がりすぎたら枝分かれする"""
        while min(ra, rb) < 2.6:
            m = (ra + rb) / 2; w = np.linalg.norm(A.at(c, ra) - B.at(c, rb))
            if w > (.035 if m < .16 else .10 if m < .4 else .24) and r.random() < .62:
                u = r.uniform(.3, .7); q = A.at(c, ra) * (1 - u) + B.at(c, rb) * u; v = q - np.array(c); rc = np.linalg.norm(v); C = Ray(r, math.atan2(v[1], v[0]), rc)
                sector(A, C, ra, rc); sector(C, B, rc, rb); return
            step = m * r.uniform(.30, .75) if m < .12 else m * r.uniform(.35, 1.5) if m < .45 else m * r.uniform(1.2, 4.)      # 外ほど、細長い大きな破片になる
            na, nb = ra + step * r.uniform(.65, 1.35), rb + step * r.uniform(.65, 1.35)
            poly(A.side(c, ra, na) + B.side(c, nb, rb)); ra, rb = na, nb
    ang = (np.arange(n) + r.uniform(-.36, .36, n)) / n * 2 * np.pi + r.random() * 6.28; R = [Ray(r, a) for a in ang]; s0 = r.uniform(.005, .011, n)
    poly([R[i].at(c, s0[i]) for i in range(n)])
    for i in range(n): sector(R[i], R[(i + 1) % n], s0[i], s0[(i + 1) % n])
    return out
def px(p): return np.array([[(x + W / H / 2) * H, (.5 - y) * H] for x, y in p])
def bake(ps, c, seed, name):
    r = np.random.default_rng(seed + 100); nrm = np.zeros((H, W, 2), np.float32); line = np.zeros((H, W), np.float32); SS = 8
    L = np.array([.55, .83])
    for q in ps:
        xy = np.array(q.exterior.coords); g = np.array(q.centroid.coords[0]) - c; d = np.linalg.norm(g) + 1e-6
        t = g / d * r.uniform(.05, .55) + r.normal(0, .42, 2)                 # 破片は、へこんだ衝撃点の方へ少し傾く
        cv2.fillPoly(nrm, [np.round(px(xy) * 2 ** SS).astype(np.int32)], tuple(np.clip(t, -1, 1).tolist()), cv2.LINE_8, SS)
    seen = set()
    for q in ps:
        co = [tuple(np.round(v, 5)) for v in q.exterior.coords]
        for a, b in zip(co, co[1:]):
            k = tuple(sorted((a, b)))
            if k in seen or a == b: continue
            seen.add(k); a, b = np.array(a), np.array(b)
            if max(abs(a[0]), abs(b[0])) > HX - .003 and abs(a[0] - b[0]) < 1e-4 or max(abs(a[1]), abs(b[1])) > .507 and abs(a[1] - b[1]) < 1e-4: continue
            e = b - a; ln = np.linalg.norm(e); n = np.array([-e[1], e[0]]) / (ln + 1e-9); mid = (a + b) / 2 - c; dist = np.linalg.norm(mid)
            radial = abs(mid @ e) / (dist * ln + 1e-9)
            br = (.16 + .84 * abs(n @ L) ** 2.2) * r.uniform(.45, 1.0) * (1. if radial > .7 else .62)       # 光の当たる向きのひびだけが白く光る
            # わずかに折れながら進む
            m = max(1, int(ln / .035)); pts = [a + e * i / m + (n * r.normal(0, .0011) if 0 < i < m else 0) for i in range(m + 1)]
            P = px(np.array(pts)); w = r.uniform(.8, 2.3) * (1.15 if dist < .25 else 1.)
            tmp = np.zeros((H, W), np.uint8) if False else None
            for u, v in zip(P, P[1:]):
                x0, y0 = np.floor(np.minimum(u, v) - 5).astype(int); x1, y1 = np.ceil(np.maximum(u, v) + 5).astype(int); x0, y0 = max(0, x0), max(0, y0); x1, y1 = min(W, x1), min(H, y1)
                if x1 <= x0 or y1 <= y0: continue
                Y, X = np.mgrid[y0:y1, x0:x1]; d = v - u; l2 = d @ d + 1e-9; s = np.clip(((X - u[0]) * d[0] + (Y - u[1]) * d[1]) / l2, 0, 1)
                dd = np.hypot(X - u[0] - s * d[0], Y - u[1] - s * d[1]); g = np.clip(1 - (dd - w * .28) / 1.0, 0, 1) * br + np.exp(-(dd / 2.6) ** 2) * br * .16
                line[y0:y1, x0:x1] = np.maximum(line[y0:y1, x0:x1], g)
    # 髪の毛のような細いひび（枝分かれ）と、衝撃点の粉
    hair = np.zeros((H, W), np.uint8)
    for _ in range(46):
        a = r.random() * 6.28; d = r.exponential(.16) + .03; p = np.array(c) + d * np.array([math.cos(a), math.sin(a)]); a += r.normal(0, .5); pts = [p]
        for _ in range(r.integers(3, 9)): a += r.normal(0, .22); p = p + .012 * np.array([math.cos(a), math.sin(a)]) * r.uniform(.6, 1.6); pts.append(p)
        cv2.polylines(hair, [np.round(px(np.array(pts)) * 16).astype(np.int32)], False, int(r.integers(50, 150)), 1, cv2.LINE_AA, 4)
    line = np.maximum(line, hair / 255. * .8)
    Y, X = np.mgrid[0:H, 0:W]; dist = np.hypot((X / H - W / H / 2) - c[0], (.5 - Y / H) - c[1])
    dust = cv2.GaussianBlur((r.random((H, W)) > .72).astype(np.float32), (0, 0), .8) * np.exp(-(dist / .020) ** 1.4) + .30 * np.exp(-(dist / .010) ** 2); line = np.clip(line + dust * .9, 0, 1)
    reach = np.clip(1 - dist / 2.1, 0, 1)
    im = np.dstack([reach * 255, (nrm[..., 1] * .5 + .5) * 255, (nrm[..., 0] * .5 + .5) * 255, line * 255])      # BGRA の順に: B=傾きy... を並べ直す
    out = np.dstack([im[..., 1], im[..., 2], im[..., 3], np.maximum(im[..., 0], 1)]).round().astype(np.uint8)      # B: 傾き上, G: 傾き右, R: 線, A: 早さ
    cv2.imwrite(D + 'textures/fx/' + name, out, [cv2.IMWRITE_PNG_COMPRESSION, 9]); print(name, os.path.getsize(D + 'textures/fx/' + name) // 1024, 'KB', len(ps), '片')
V = []
for i, (c, n, s) in enumerate(IMPACT): V.append(cells(c, n, s)); bake(V[-1], np.array(c), s, 'magatsu_glass_%d.png' % (i + 1))
# 立体の破片: 三つのひびを全部重ねて分ける。一枚ごとに「どのひびの、どの欠片に属するか」を持つので、
# 一噛み目は一つ目のひびの欠片ごとに、二噛み目はさらに細かく…と、同じ破片の集まりのまま割れていく（MagatsuLost が動かす）
from shapely.ops import unary_union
from shapely.geometry import LineString, Point
def parts(g): return [q for q in (g.geoms if hasattr(g, 'geoms') else [g]) if q.geom_type == 'Polygon' and q.area > 1e-9]
def split(ps, cs):
    t = STRtree(cs); return [(q, k + (int(j),)) for p, k in ps for j in t.query(p) for q in parts(p.intersection(cs[j]))]
for v in V: v += [q for q in parts(FRAME.difference(unary_union(v).buffer(1e-7))) if q.area > 1e-7]      # わずかに抜けている所も、欠片として埋める
S = split(split(split([(FRAME, ())], V[0]), V[1]), V[2])
# 小さすぎる欠片は、いちばん長く接している隣へくっつける（なるべく同じひびの欠片の中で）
S = [[q, k] for q, k in S]; MIN = 9e-4
while True:
    S.sort(key=lambda e: e[0].area); done = True
    for i, (q, k) in enumerate(S):
        if q.area >= MIN: break
        best, bl = None, 0
        for j in STRtree([e[0] for e in S]).query(q.buffer(1e-5)):
            if j == i: continue
            o, ko = S[j]; l = q.buffer(2e-6).intersection(o.exterior).length * (1 + 40 * (ko[0] == k[0]) + 8 * (ko[1] == k[1]))
            if l > bl: best, bl = j, l
        if best is None: S.pop(i); done = False; break
        u = parts(unary_union([S[best][0].buffer(1e-6, join_style=2), q.buffer(1e-6, join_style=2)]))
        S[best][0] = max(u, key=lambda g: g.area); S.pop(i); done = False; break
    if done: break
def clean(q):
    q = Polygon(q.exterior).simplify(4e-4); xy = np.array(q.exterior.coords)[:-1]
    if q.exterior.is_ccw is False: xy = xy[::-1]
    return xy
def ears(P):
    """多角形を三角に分ける（へこんだ形でもよい）"""
    cr = lambda a, b, c: (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]); I = list(range(len(P))); T = []
    while len(I) > 3:
        ok = False
        for n in range(len(I)):
            i, j, k = I[n - 1], I[n], I[(n + 1) % len(I)]
            if cr(P[i], P[j], P[k]) <= 1e-12: continue
            if any(cr(P[i], P[j], P[m]) >= 0 and cr(P[j], P[k], P[m]) >= 0 and cr(P[k], P[i], P[m]) >= 0 for m in I if m not in (i, j, k)): continue
            T += [i, j, k]; I.pop(n); ok = True; break
        if not ok: I.pop(0)
    return T + I
LV = [unary_union([c.exterior for c in v]) for v in V]; out = []
for q, k in S:
    P = clean(q); n = len(P)
    # 辺ごとに、何噛み目で割れる辺か（0〜2）
    ev = []
    for i in range(n):
        m = Point((P[i] + P[(i + 1) % n]) / 2); d = [m.distance(l) for l in LV]; ev.append(next((j for j in range(3) if d[j] < 6e-4), 2))
        if FRAME.exterior.distance(m) < 6e-4: ev[-1] = 0
    out.append(dict(p=[round(float(v), 4) for xy in P for v in xy], t=ears(P), e=ev, g=list(k)))
def cellinfo(ps, c, seed):
    r = np.random.default_rng(seed + 300); L = []
    for q in ps:
        m = np.array(q.centroid.coords[0]); g = m - c; d = np.linalg.norm(g) + 1e-6; t = g / d * r.uniform(.15, .8) + r.normal(0, .5, 2)
        L.append([round(float(v), 4) for v in (*m, *np.clip(t, -1.2, 1.2), d)])
    return L
json.dump(dict(cells=[cellinfo(v, np.array(IMPACT[i][0]), IMPACT[i][2]) for i, v in enumerate(V)], shards=out), open(D + 'fx/magatsu_shards.json', 'w'), separators=(',', ':'))
print('破片', len(out), '平均の角', np.mean([len(o['e']) for o in out]), '面積の割合 %.4f' % (sum(q.area for q, _ in S) / FRAME.area), os.path.getsize(D + 'fx/magatsu_shards.json') // 1024, 'KB')
