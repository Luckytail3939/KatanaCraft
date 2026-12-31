"""鎖蛇: GLB → Forge OBJ（紫電・冥糸の 3D モデルと同じ位置・大きさ）。
  python3 convert.py   … models/item/kusarihebi_*.obj とテクスチャ、変形用の寸法（KusariRig.java に貼る表）を書き出す
外から見えない面は捨て、陰（どれだけ外が見えるか）を色に焼き込む。vis.c を先に: gcc -O3 -shared -fPIC vis.c -o /tmp/vis.so -lm
"""
import ctypes, json, os, sys
import numpy as np
from PIL import Image
import src
R = os.path.join(src.D, '../../src/main/resources/assets/katanacraft/')
GUARD_X, AXIS_Y, TIP_X = -.129, -.0035, -1.007
S = (30.1 - 10.2) / (GUARD_X - TIP_X)
TS = np.array([8.25, 10.2, 8.5])
TILT = np.radians(4.)                                        # 反りの分だけ起こして、切っ先を握りの延長に近づける
def mc(v):
    y, z = -(v[..., 0] - GUARD_X), v[..., 1] - AXIS_Y; c, s = np.cos(TILT), np.sin(TILT)
    return np.stack([-v[..., 2], y * c + z * s, z * c - y * s], -1) * S + TS
kat, col = src.load('katana.glb'); say, c2 = src.load('saya.glb'); col.update(c2)
SK = 1.06                                                   # 鞘を刀身の反りと長さに合わせる
say = [(n, m, np.stack([-.1425 - (.84 - t[..., 0]) * SK, t[..., 1] * SK + .0045, t[..., 2] * SK], -1)) for n, m, t in say]
def latch_shift(n, t):                                      # 掛け金の台を柄側の刃に乗せ、牙が継ぎ目をまたぐように
    if not n.startswith('fang'): return t
    i = int(n[-2:]); a = blade_c(i + 1) - blade_c(i); a /= np.linalg.norm(a); return t + np.append(a * .015, 0)
def blade_c(i):
    q = np.concatenate([t for n, m, t in kat if n == f'blade_{i:02d}' and m == 'steel']).reshape(-1, 3); return ((q.min(0) + q.max(0)) / 2)[:2]
kat = [(n, m, latch_shift(n, t)) for n, m, t in kat]

# ---------------------------------------------------------------- 見える面だけ残す
lib = ctypes.CDLL('/tmp/vis.so')
def visible(tris, dirs=240, size=1100):
    k = np.arange(dirs) + .5; ph = np.arccos(1 - 2 * k / dirs); th = np.pi * (1 + 5 ** .5) * k
    d = np.stack([np.cos(th) * np.sin(ph), np.sin(th) * np.sin(ph), np.cos(ph)], 1).astype(np.float32); t = np.ascontiguousarray(tris, np.float32)
    a, b = np.zeros(len(t), np.float32), np.zeros(len(t), np.float32); F = ctypes.POINTER(ctypes.c_float); p = lambda x: x.ctypes.data_as(F)
    lib.vis(len(t), p(t), dirs, p(d), size, p(a), p(b)); return a, b
def bake(parts):
    """→ [(部品, 材質, 三角形, 明るさ 0〜1)]。中に隠れた面は無くす"""
    A = np.concatenate([t for _, _, t in parts]); seen, full = visible(A); out, i = [], 0; keep = 0
    for n, m, t in parts:
        s, f = seen[i:i + len(t)], full[i:i + len(t)]; i += len(t); ok = (f > 0) & (s > f * .012); keep += ok.sum()
        if ok.any(): out.append((n, m, t[ok], (s / np.maximum(f, 1e-6))[ok]))
    print('  面 %d → %d' % (len(A), keep)); return out

# ---------------------------------------------------------------- テクスチャ: 材質×明るさの升目 + 刀身の帯
MATS = sorted(col); LV = 6; CELL = 12; TW = 256
LIFT = {'black': 1.5, 'frame': 1.35, 'inset': 1.3, 'dark': 1.2, 'steel': 1.15, 'rim': 1.05, 'purple': 1.5, 'purple_high': 1.5, 'navy0': 1.2, 'navy1': 1.2, 'navy2': 1.2, 'navy3': 1.2}
STRIP = {'rim': 0, 'steel': 1, 'bevel': 2, 'edge': 3}; SH = 20; SY = TW - 4 * SH
srgb = lambda c: np.where(c < .0031308, c * 12.92, 1.055 * np.clip(c, 0, 1) ** (1 / 2.4) - .055) * 255
def texture():
    im = np.zeros((TW, TW, 3)); per = TW // CELL
    for i, m in enumerate(MATS):
        for l in range(LV):
            k = i * LV + l; y, x = divmod(k, per); im[y * CELL:(y + 1) * CELL, x * CELL:(x + 1) * CELL] = np.clip(srgb(col[m]) * LIFT.get(m, 1) * (.58 + .47 * l / (LV - 1)), 0, 255)
    assert (len(MATS) * LV - 1) // per * CELL + CELL <= SY
    rng = np.random.default_rng(4)
    for m, k in STRIP.items():                              # 研ぎ目と擦り傷のある鋼
        base = np.clip(srgb(col[m]) * LIFT.get(m, 1), 0, 255); g = rng.normal(0, 1, (SH, TW))
        g = (g + np.roll(g, 1, 1) + np.roll(g, 2, 1) + np.roll(g, 3, 1)) / 2.; a = 1 + g * (.035 if m == 'edge' else .06)
        for _ in range(26 if m != 'edge' else 8):
            y, x, w = rng.integers(1, SH - 1), rng.integers(0, TW - 24), rng.integers(4, 22); a[y, x:x + w] += rng.uniform(.10, .30)
        if m == 'edge': a *= np.linspace(.86, 1.10, SH)[:, None]
        im[SY + k * SH:SY + (k + 1) * SH] = np.clip(base * a[..., None], 0, 255)
    return Image.fromarray(im.astype(np.uint8))
def uv(m, n, t, ao):
    """三角形の UV（左上原点、0〜1）"""
    if m in STRIP and n.startswith('blade'):
        x = np.clip((t[..., 0] - TIP_X) / .9, .004, .996); q = t[..., 1]; lo, hi = BAND[n, m]; y = 1 - np.clip((q - lo(t[..., 0])) / hi, 0, 1)
        return np.stack([x, (SY + STRIP[m] * SH + 2 + y * (SH - 4)) / TW], -1)
    l = np.clip(np.round((np.clip(ao, .15, .95) - .15) / .8 * (LV - 1)), 0, LV - 1).astype(int); k = MATS.index(m) * LV + l; per = TW // CELL
    u = (k % per * CELL + CELL / 2) / TW; v = (k // per * CELL + CELL / 2) / TW; return np.repeat(np.stack([u, v], -1)[:, None], 3, 1)
BAND = {}
for n, m, t in kat:
    if n.startswith('blade') and m in STRIP:
        q = t.reshape(-1, 3); a = np.polyfit(q[:, 0], q[:, 1], 1); d = q[:, 1] - np.polyval(a, q[:, 0]); BAND[n, m] = (lambda x, a=a, d=d: np.polyval(a, x) + d.min(), max(1e-4, np.ptp(d)))

# ---------------------------------------------------------------- 書き出し（同じ平面で隣り合う三角形は四角形に）
def quads(P, U):
    n = np.cross(P[:, 1] - P[:, 0], P[:, 2] - P[:, 0]); n /= np.linalg.norm(n, axis=1, keepdims=True) + 1e-12
    key = lambda p, u: tuple(np.round(np.append(p, u), 4)); E, used, F = {}, set(), []
    for i in range(len(P)):
        for a in range(3): E[key(P[i, a], U[i, a]), key(P[i, (a + 1) % 3], U[i, (a + 1) % 3])] = (i, a)
    for i in range(len(P)):
        if i in used: continue
        used.add(i); done = False
        for a in range(3):
            j = E.get((key(P[i, (a + 1) % 3], U[i, (a + 1) % 3]), key(P[i, a], U[i, a])))
            if j and j[0] not in used and n[i] @ n[j[0]] > .9999:
                q = [(i, a), (j[0], (j[1] + 2) % 3), (i, (a + 1) % 3), (i, (a + 2) % 3)]; p = [P[x] for x in q]
                c = [np.cross(p[(z + 1) % 4] - p[z], p[(z + 2) % 4] - p[(z + 1) % 4]) @ n[i] for z in range(4)]
                if min(c) > -1e-7: used.add(j[0]); F.append((q, n[i])); done = True; break
        if not done: F.append(([(i, 0), (i, 1), (i, 2)], n[i]))
    return F
def write(name, parts, comment):
    P = np.concatenate([mc(t) / 16 for _, _, t, _ in parts]); U = np.concatenate([uv(m, n, t, a) for n, m, t, a in parts]); F = quads(P, U)
    V, T, N, L = {}, {}, {}, []
    ix = lambda d, k: d.setdefault(tuple(k), len(d) + 1)
    for q, n in F: L.append('f ' + ' '.join('%d/%d/%d' % (ix(V, np.round(P[a], 5)), ix(T, np.round((U[a][0], 1 - U[a][1]), 5)), ix(N, np.round(n, 3))) for a in q))
    w = lambda p, d: '\n'.join(p + ' ' + ' '.join('%g' % x for x in k) for k in d)
    f = R + f'models/item/{name}.obj'
    open(f, 'w', newline='\n', encoding='utf-8').write(f'# {comment}（tools/kusari/convert.py）\nmtllib kusarihebi.mtl\no {name}\n{w("v", V)}\n{w("vt", T)}\n{w("vn", N)}\nusemtl kusarihebi\n' + '\n'.join(L) + '\n')
    print('  %s: %d 枚 %d KB  %s %s' % (name, len(F), os.path.getsize(f) // 1024, (P.min((0, 1)) * 16).round(1), (P.max((0, 1)) * 16).round(1))); return len(F)
if __name__ == '__main__':
    texture().save(R + 'textures/item/kusarihebi_model.png', optimize=True)
    open(R + 'models/item/kusarihebi.mtl', 'w', newline='\n').write('newmtl kusarihebi\nKd 1.0 1.0 1.0\nmap_Kd katanacraft:item/kusarihebi_model\n')
    isb = lambda n: n.startswith(('blade', 'fang'))
    print('刀'); K = bake(kat); write('kusarihebi_drawn', K, '抜いた刀')
    print('鞘'); Y = bake(say); write('kusarihebi_sheath', Y, '鞘だけ')
    hilt = [q for q in kat if not isb(q[0])]
    print('納刀'); write('kusarihebi_sheathed', bake(hilt + say), '納刀')
    print('柄'); write('kusarihebi_hilt', bake(hilt), '変形中の柄')
    for i in range(9):                                      # 0 = 鍔元、8 = 切っ先
        n = f'blade_{9 - i:02d}'; write(f'kusarihebi_seg{i}', bake([q for q in kat if q[0] == n]), f'変形中の刃 {i}')
    for i in range(8): 
        n = f'fang_latch_{8 - i:02d}'; write(f'kusarihebi_latch{i}', bake([q for q in kat if q[0] == n]), f'掛け金 {i}')
    # 鎖の輪（原点が中心、長さは y）。細長い八角の輪を、断面 4 角で
    A = np.arange(8) * np.pi / 4 + np.pi / 8; ring = np.stack([np.cos(A) * .26, np.sign(np.sin(A)) * (np.abs(np.sin(A)) * .30 + .30)], 1); nr = np.stack([np.cos(A), np.sin(A)], 1); q = []
    sec = [(1, 1), (1, -1), (-1, -1), (-1, 1)]; w = .085
    V = np.array([[[0, 0, 0]] * 4] * 8, float)
    for i in range(8):
        for j, (a, b) in enumerate(sec): V[i, j] = (b * w, ring[i, 1] + nr[i, 1] * a * w, ring[i, 0] + nr[i, 0] * a * w)
    for i in range(8):
        k = (i + 1) % 8
        for j in range(4):
            l = (j + 1) % 4; a, b, c, d = V[i, j], V[k, j], V[k, l], V[i, l]; q += [(a, b, c, d)]
    P = np.array([[a, b, c] for a, b, c, d in q] + [[a, c, d] for a, b, c, d in q])
    cen = V.mean(1); 
    for i in range(len(P)):                                 # 外向きにそろえる
        n = np.cross(P[i, 1] - P[i, 0], P[i, 2] - P[i, 0]); m = P[i].mean(0); o = m - cen[np.argmin(np.linalg.norm(cen - m, axis=1))]
        if n @ o < 0: P[i] = P[i][::-1]
    U = uv('rim', 'link', P, np.full(len(P), .9)); G = P / 16
    F = quads(G, U); Vd, Td, Nd, L = {}, {}, {}, []; ix = lambda d, k: d.setdefault(tuple(k), len(d) + 1)
    for f, n in F: L.append('f ' + ' '.join('%d/%d/%d' % (ix(Vd, np.round(G[a], 5)), ix(Td, np.round((U[a][0], 1 - U[a][1]), 5)), ix(Nd, np.round(n, 3))) for a in f))
    w_ = lambda p, d: '\n'.join(p + ' ' + ' '.join('%g' % x for x in k) for k in d)
    open(R + 'models/item/kusarihebi_link.obj', 'w', newline='\n').write(f'mtllib kusarihebi.mtl\no link\n{w_("v", Vd)}\n{w_("vt", Td)}\n{w_("vn", Nd)}\nusemtl kusarihebi\n' + '\n'.join(L) + '\n'); print('鎖の輪', len(F))
    # ---- 変形の計算に使う寸法（px。刀モデルの座標）→ KusariRig.java
    J = lambda a: '{' + ', '.join('%.3fF' % x for x in a) + '}'
    rows = []
    for i in range(9):
        n = f'blade_{9 - i:02d}'; st_ = np.concatenate([t for a, m, t in kat if a == n and m == 'steel']).reshape(-1, 3); b = st_[:, 0]; lo = BAND[n, 'steel'][0]
        yc = lambda x: np.polyval(AX, x)
        if i == 0: allq = np.concatenate([t for a, m, t in kat if a.startswith('blade') and m == 'steel']).reshape(-1, 3); AX = np.polyfit(allq[:, 0], allq[:, 1] - .004, 3)
        # 継ぎ目は斜め。中心線での始まりと終わり
        x1 = -.168 if i == 0 else EDGE; x0 = -.907 + .096 * (7 - i) + .012 if i < 8 else -.985; EDGE = x0
        a, c = (mc(np.array([x, yc(x), 0.])) for x in (x1, x0)); g = [mc(np.array([x, float(lo(x)), .0056])) for x in (min(b.max(), -.17) - .012, b.min() + (.012 if i < 8 else .05))]
        rows.append((a[1], a[2], c[1], c[2], g[0][1], g[0][2], g[1][1], g[1][2]))
    lat = []
    for i in range(8):
        q_ = np.concatenate([t for a, m, t in kat if a == f'fang_latch_{8 - i:02d}' and m in ('black', 'frame')]).reshape(-1, 3); p = mc(np.array([q_[:, 0].max() - .006, 0, 0])); r_ = mc(q_[q_[:, 0] > q_[:, 0].max() - .012]); lat.append((r_[:, 1].mean(), r_[:, 2].mean()))
    print('SEG = {'); [print('    ' + J(r) + ',') for r in rows]; print('}'); print('LATCH = {' + ', '.join(J(r) for r in lat) + '}')
