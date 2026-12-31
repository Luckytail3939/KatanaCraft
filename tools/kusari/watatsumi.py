"""神格「鎖蛇・海神穿ち」の形の表を作る。python3 watatsumi.py で client/mizuchi/WatatsumiShape.java を書き出す（player_anim の watatsumi_cast を直したら、もう一度）。
  腕   : 動きの json から、右肩・右肘・手首・鍔もと・刀身の向きを読み取る（水の螺旋を腕と鎖に巻きつけるため）
  蛇の首: ボス「ヒュドラ」の頭とあごのモデルを、水のピクセル（小さな立方体）の殻に置き換える
"""
import json, math, os, sys
import numpy as np
H = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, os.path.join(H, '../player_anim')); import rig
A = os.path.join(H, '../../src/main/resources/assets/katanacraft/')
# ---------------------------------------------------------------- 腕
at = rig.load('watatsumi_cast'); T = sorted(set(range(0, 289, 3)) | set(range(107, 125)))
rows = []
for t in T:
    fk = rig.FK(at(min(t, 287))); f = lambda p: (p[0], p[1], -p[2])
    sh, el, wr = fk.limb('rightArm', (-1, -1, 0), False), fk.limb('rightArm', (-1, 4, 0), False), fk.limb('rightArm', (-1, 9.5, 0), True)
    g, d = fk.item((.25, 2.6, 0)), rig.unit(fk.item((.25, 12, 0)) - fk.item((.25, 2.6, 0)))
    rows.append([v for p in (sh, el, wr, g, d) for v in f(p)])
# ---------------------------------------------------------------- 頭
C = 2.6                     # ピクセル 1 個の大きさ（モデルの px）
G = json.load(open(os.path.join(A, next(p for p in ('geo/entity/hydra.geo.json', 'geo/hydra.geo.json') if os.path.exists(os.path.join(A, p))))))['minecraft:geometry'][0]['bones']
def voxels(name):
    b = next(b for b in G if b['name'] == name); n = 33; ax = (np.arange(-n, n) + .5) * C; P = np.stack(np.meshgrid(ax, ax, ax, indexing='ij'), -1).reshape(-1, 3); S = np.zeros(len(P), bool)
    for c in b['cubes']:
        o, s = np.array(c['origin']), np.array(c['size']); q = P
        if 'rotation' in c:
            r, p = [math.radians(v) for v in c['rotation']], np.array(c['pivot']); q = (P - p) @ (rig.Z(-r[2]) @ rig.Y(-r[1]) @ rig.X(r[0]) if False else rig.Z(r[2]) @ rig.Y(r[1]) @ rig.X(-r[0])) + p
        pad = np.maximum(0, (C * .98 - s) / 2)          # 細い牙・角も、必ず 1 列は拾う
        S |= ((q >= o - pad) & (q <= o + s + pad)).all(1)
    V = S.reshape(2 * n, 2 * n, 2 * n); W = np.pad(V, 1); inner = W[2:, 1:-1, 1:-1] & W[:-2, 1:-1, 1:-1] & W[1:-1, 2:, 1:-1] & W[1:-1, :-2, 1:-1] & W[1:-1, 1:-1, 2:] & W[1:-1, 1:-1, :-2]
    return [(i - n, j - n, k - n) for i, j, k in np.argwhere(V & ~inner)]
head, jaw = voxels('head_0'), voxels('jaw_0'); print('頭', len(head), 'あご', len(jaw))
# 左右対称: x >= 0 の側だけ書く
half = lambda v: sorted({(x, y, z) for x, y, z in v if x >= 0})
enc = lambda v: ''.join(chr(48 + x) + chr(80 + y) + chr(80 + z) for x, y, z in v)       # 3 文字で 1 個
esc = lambda s: s.replace('\\', '\\\\').replace('"', '\\"')
f = lambda v: ('%.3f' % v).rstrip('0').rstrip('.').replace('-0.', '-.').replace('0.', '.', 1) if abs(v) < 1 else '%.3f' % v
body = ',\n            '.join('{' + ', '.join('%.3fF' % v for v in r) + '}' for r in rows)
src = '''package luckytail.katanacraft.client.mizuchi;

/** 神格「鎖蛇・海神穿ち」の形の表。tools/kusari/watatsumi.py が書き出す（手で直さない） */
final class WatatsumiShape {
    private WatatsumiShape() {}

    /** 動き watatsumi_cast の時刻と、その時の {右肩, 右肘, 手首, 鍔もと, 刀身の向き} の (右, 上, 前) */
    static final float[] TIME = {%s};
    static final float[][] ARM = {
            %s};

    /** 蛇の頭とあごのピクセル（右半分。3 文字で 1 個: x + '0', y + 'P', z + 'P'）と、1 個の大きさ（ブロック）。前は -z */
    static final float CELL = %.5fF;
    static final String HEAD = "%s";
    static final String JAW = "%s";
}
''' % (', '.join('%dF' % t for t in T), body, C / 16, esc(enc(half(head))), esc(enc(half(jaw))))
open(os.path.join(H, '../../src/main/java/luckytail/katanacraft/client/mizuchi/WatatsumiShape.java'), 'w', encoding='utf-8', newline='\n').write(src)
if len(sys.argv) > 1:       # 確認用の絵
    from PIL import Image
    C2 = 5; im = Image.new('RGB', (900, 300), (20, 30, 50)); px = im.load()
    for k, (a, b, d) in enumerate(((2, 1, 0), (0, 1, 2), (0, 2, 1))):
        for v in sorted(head + jaw, key=lambda v: v[d] * (-1 if d == 2 else 1)):
            s = 120 + 5 * v[d] * (-1 if d == 2 else 1); s = max(30, min(255, s))
            for i in range(4):
                for j in range(4): px[min(899, max(0, 150 + 300 * k + v[a] * 5 + i + (60 if a == 2 else 0))), min(299, max(0, (150 - v[b] * 5 + j) if b == 1 else 210 + v[b] * 5 + j))] = (s // 3, s * 3 // 4, s)
    im.save(sys.argv[1])
