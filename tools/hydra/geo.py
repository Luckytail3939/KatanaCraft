"""
ヒュドラ（冥界の湖の門番）の GeckoLib モデル（.geo.json）。
座標は描画される空間（y 上・前が -Z・単位はピクセル）。geo.json へ書く時に x を反転する（tools/arachne/geo.py と同じ）。
首（18本ぶん）・尾の節は、root の下の「自由な骨」: ピボットは原点、立方体は原点を中心に -Z 向きに置く。
Java（HydraModel）が HydraRig の計算した位置・向きへ1本ずつ動かす。
"""
import math, json, sys, hashlib

bones, order = {}, []
def bone(name, parent, pivot):
    bones[name] = dict(parent=parent, pivot=list(pivot), cubes=[]); order.append(name)

def cube(b, mn, size, mat, rot=(0, 0, 0), pivot=None, faces=None):
    if pivot is None: pivot = [mn[0] + size[0] / 2, mn[1] + size[1] / 2, mn[2] + size[2] / 2]
    bones[b]['cubes'].append(dict(mn=list(mn), size=list(size), mat=mat, rot=list(rot), pivot=list(pivot), faces=faces or {}))

def box_c(b, c, size, mat, rot=(0, 0, 0), faces=None):
    cube(b, [c[0] - size[0] / 2, c[1] - size[1] / 2, c[2] - size[2] / 2], size, mat, rot, list(c), faces)

D = math.radians
SLOTS, SEGS, TAIL = 18, 10, 14
SEG_LEN = 16.0          # 首の節の長さ（Java で伸び縮みさせる）
TAIL_LEN = 26.0
HS = 1.55               # 頭の大きさ
BS = 1.3                # 胴とひれの大きさ（下で全部この倍に）

def neck_w(i): return 34.0 - i * 1.5
def tail_w(i): return 56.0 * (1 - i / TAIL) ** 0.9 + 7
def sail_h(i): return 54.0 * math.sin(math.pi * (i + 1.0) / (TAIL + 1)) ** 1.4

bone('root', None, (0, 0, 0))
# ---------------------------------------------------------------- 胴（海竜）
bone('body', 'root', (0, 16, 0))
box_c('body', (0, 16, 0), [80, 50, 150], 'scale', faces={'down': 'belly'})
box_c('body', (0, 13, -80), [66, 42, 22], 'scale', faces={'down': 'belly', 'north': 'scale2'})
box_c('body', (0, 13, 84), [58, 36, 26], 'scale', faces={'down': 'belly'})
box_c('body', (0, -10.5, -4), [64, 4, 140], 'belly')
box_c('body', (0, 42, -58), [60, 12, 36], 'scale2')          # 首の付け根の盛り上がり
for k in range(9):                                            # 背の棘
    z = -40 + k * 15
    h = 16 - abs(k - 3) * 1.3
    box_c('body', (0, 42 + h / 2 - 2, z), [7, h, 9], 'spike', rot=(D(-28), 0, 0))
for sx in (1, -1):                                            # 脇腹の発光する斑
    for k in range(4):
        box_c('body', (sx * 40.4, 20 - k % 2 * 6, -50 + k * 30), [1, 4, 8], 'glowspot')
# ひれ: 前の2枚は巨大な櫂のよう、後ろの2枚は小さめ
def flipper(side, sx, pivot, arm, span, chord, back):
    bone(f'fin_{side}', 'body', pivot)
    x0 = pivot[0]
    def sp(a, L): return (x0 + a) if sx > 0 else (x0 - a - L)
    cube(f'fin_{side}', [sp(0, arm), pivot[1] - 6, pivot[2] - 12], [arm, 12, 24], 'scale')
    pp = (pivot[0] + sx * arm, pivot[1], pivot[2])
    bone(f'fin_{side}_p', f'fin_{side}', pp)
    x0 = pp[0]
    # 櫂のような形: 根もとは幅広く、先へ行くほど細く後ろへ反る（3枚を重ねる）
    for (a0, a1, c0, back0) in ((0, 0.55, 1.0, 0.0), (0.5, 0.85, 0.75, 0.10), (0.8, 1.0, 0.45, 0.22)):
        L = span * (a1 - a0)
        ch = chord * c0
        cube(f'fin_{side}_p', [sp(span * a0, L), pp[1] - 2 + a0 * 1.5, pp[2] - chord * 0.35 + chord * back0], [L, 4 - a0 * 2, ch], 'fin')
    # 骨のすじ（ひれの中の骨）が扇に広がる
    for k in range(5):
        ang = D(-6 + k * 7)
        L = span * (0.92 - abs(k - 2) * 0.08)
        c = (pp[0] + sx * math.cos(ang) * L / 2, pp[1] + 2.4, pp[2] - chord * 0.2 + math.sin(ang) * L / 2 + k * 5)
        box_c(f'fin_{side}_p', c, [L, 2.2, 2.6], 'spike', rot=(0, -sx * ang, 0))
flipper('fr', 1, (40, 12, -40), 30, 130, 85, False)
flipper('fl', -1, (-40, 12, -40), 30, 130, 85, False)
flipper('br', 1, (34, 10, 52), 20, 72, 48, True)
flipper('bl', -1, (-34, 10, 52), 20, 72, 48, True)
# 胴とひれを BS 倍に
for _b in [b for b in order if b == 'body' or b.startswith('fin_')]:
    bones[_b]['pivot'] = [v * BS for v in bones[_b]['pivot']]
    for _c in bones[_b]['cubes']:
        _c['mn'] = [v * BS for v in _c['mn']]
        _c['size'] = [v * BS for v in _c['size']]
        _c['pivot'] = [v * BS for v in _c['pivot']]

# ---------------------------------------------------------------- 首の節（自由な骨）
for k in range(SLOTS):
    for i in range(SEGS):
        n = f'neck_{k}_{i}'
        bone(n, 'root', (0, 0, 0))
        w = neck_w(i)
        box_c(n, (0, 0, 0), [w, w * 0.92, SEG_LEN], 'scale', faces={'down': 'belly'})
        box_c(n, (0, w * 0.46 + 2.5, 0), [3, 6, 8], 'spike', rot=(D(-30), 0, 0))
# ---------------------------------------------------------------- 頭（自由な骨）。原点が首とのつなぎ目、-Z が前
def head(k):
    n = f'head_{k}'
    bone(n, 'root', (0, 0, 0))
    S = HS
    def B(c, size, mat, rot=(0, 0, 0), faces=None, b=n):
        box_c(b, (c[0] * S, c[1] * S, c[2] * S), [size[0] * S, size[1] * S, size[2] * S], mat, rot, faces)
    B((0, 1, -9), [20, 15, 18], 'head', faces={'east': 'eye', 'west': 'eye'})
    B((0, -0.5, -25), [14, 9, 16], 'head', faces={'down': 'mouth'})
    B((0, 4.5, -26), [10, 3, 12], 'scale2')                          # 鼻筋
    for sx in (1, -1):
        B((sx * 7, 8.5, -12), [5, 3, 13], 'scale2', rot=(D(8), 0, 0))   # 眉の張り出し
        B((sx * 4, 3.2, -32.5), [2, 2, 2], 'scale2')                     # 鼻孔
        for t in range(5):                                               # 上の牙
            B((sx * 6.2, -5.5, -31 + t * 4), [1.4, 3.2 if t % 2 == 0 else 2.2, 1.4], 'tooth')
        # 角（後ろへ反る3本）
        for j, (ox, oy, L, a, yw) in enumerate([(6, 8, 16, -30, 18), (8.5, 4, 13, -12, 32), (9, -1, 10, 0, 45)]):
            B((sx * (ox + 2), oy + 3, -2 + L * 0.3), [3, 3, L], 'horn', rot=(D(a), D(sx * yw), 0))
        B((sx * 10.5, -2, -4), [2, 7, 10], 'fin', rot=(0, D(sx * 20), 0))  # えらのひだ
    for j in range(4):                                                   # 頭の後ろのとさか
        B((0, 9 + j * 0.8, -2 + j * 4), [2, 6 - j, 5], 'spike', rot=(D(-35), 0, 0))
    jb = f'jaw_{k}'
    bone(jb, n, (0, -5 * S, -6 * S))
    B((0, -7.5, -20), [12, 4, 26], 'head', faces={'up': 'mouth'}, b=jb)
    for sx in (1, -1):
        for t in range(5):
            B((sx * 5, -4.6, -30 + t * 4), [1.3, 2.6 if t % 2 else 1.8, 1.3], 'tooth', b=jb)
for k in range(SLOTS): head(k)
# ---------------------------------------------------------------- 尾（自由な骨）。上に大きな背びれ
for i in range(TAIL):
    n = f'tail_{i}'
    bone(n, 'root', (0, 0, 0))
    w = tail_w(i)
    box_c(n, (0, 0, 0), [w, w * 0.75, TAIL_LEN + 2], 'scale', faces={'down': 'belly'})
    h = sail_h(i)
    if h > 3:
        box_c(n, (0, w * 0.37 + h / 2 - 1, 0), [2.2, h, TAIL_LEN + 1], 'sail')
        box_c(n, (0, w * 0.37 + h - 1, -TAIL_LEN * 0.3), [3, 3, 4], 'spike', rot=(D(-30), 0, 0))
    if i == TAIL - 1:
        box_c(n, (0, 0, TAIL_LEN * 0.6), [40, 2, 24], 'fin')               # 尾の先の横びれ

# ---------------------------------------------------------------- テクスチャ
TEX, TILE, DENS = 512, 64, 1
tiles = ['scale', 'scale2', 'belly', 'fin', 'spike', 'horn', 'tooth', 'mouth', 'eye', 'head', 'sail', 'glowspot', 'stump']
tile_pos = {n: ((i % 8) * TILE, (i // 8) * TILE) for i, n in enumerate(tiles)}
FULL = {'eye'}

def write(path, ident):
    out = []
    for name in order:
        b = bones[name]
        bj = {'name': name, 'pivot': [-b['pivot'][0], b['pivot'][1], b['pivot'][2]]}
        if b['parent']: bj['parent'] = b['parent']
        cubes = []
        for ci, c in enumerate(b['cubes']):
            mn, sz = c['mn'], c['size']
            cj = {'origin': [round(-(mn[0] + sz[0]), 3), round(mn[1], 3), round(mn[2], 3)], 'size': [round(s, 3) for s in sz]}
            if any(abs(r) > 1e-6 for r in c['rot']):
                cj['pivot'] = [round(-c['pivot'][0], 3), round(c['pivot'][1], 3), round(c['pivot'][2], 3)]
                cj['rotation'] = [round(-math.degrees(c['rot'][0]), 3), round(-math.degrees(c['rot'][1]), 3), round(math.degrees(c['rot'][2]), 3)]
            uv = {}
            fs = {'north': (sz[0], sz[1]), 'south': (sz[0], sz[1]), 'east': (sz[2], sz[1]), 'west': (sz[2], sz[1]), 'up': (sz[0], sz[2]), 'down': (sz[0], sz[2])}
            for fn, (fw, fh) in fs.items():
                mat = c['faces'].get(fn, c['mat'])
                tx, ty = tile_pos[mat]
                if mat in FULL:
                    # 目: 面の大きさ×DENS だけを、素材の左上から（模様の1ドット＝モデルの1ドット。細かく見えない）
                    u, v, uw, uh = tx, ty, min(TILE, max(1, fw * DENS)), min(TILE, max(1, fh * DENS))
                else:
                    uw, uh = min(TILE, max(1, fw * DENS)), min(TILE, max(1, fh * DENS))
                    hsh = int(hashlib.md5(f'{name}{ci}{fn}'.encode()).hexdigest()[:8], 16)
                    u = tx + (hsh % 1000) / 1000 * (TILE - uw); v = ty + ((hsh // 1000) % 1000) / 1000 * (TILE - uh)
                uv[fn] = {'uv': [round(u, 2), round(v, 2)], 'uv_size': [round(uw, 2), round(uh, 2)]}
            cj['uv'] = uv
            cj['inflate'] = round(0.01 + 0.004 * ((len(cubes) * 7 + sum(map(ord, name))) % 10), 4)
            cubes.append(cj)
        if cubes: bj['cubes'] = cubes
        out.append(bj)
    geo = {'format_version': '1.12.0', 'minecraft:geometry': [{'description': {'identifier': ident, 'texture_width': TEX, 'texture_height': TEX,
            'visible_bounds_width': 80, 'visible_bounds_height': 24, 'visible_bounds_offset': [0, 6, 0]}, 'bones': out}]}
    json.dump(geo, open(path, 'w'), separators=(',', ':'))
    print('bones', len(order), 'cubes', sum(len(bones[b]['cubes']) for b in order))

if __name__ == '__main__':
    write(sys.argv[1], 'geometry.hydra')
