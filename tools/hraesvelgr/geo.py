"""
フレースヴェルグ（角の生えた大鷲）の GeckoLib モデル（.geo.json）。
座標は「描画される空間」（y 上・前が -Z・単位はピクセル、地面が y=0）で書き、geo.json へ書き出す時に x を反転する
（tools/arachne/geo.py と同じやり方）。右の翼・脚は +x。
翼を広げるとおよそ11ブロック。人が足につかまってぶら下がれる大きさ。
"""
import math, json, sys, hashlib

bones = {}
order = []
def bone(name, parent, pivot):
    bones[name] = dict(parent=parent, pivot=list(pivot), cubes=[])
    order.append(name)

def cube(b, mn, size, mat, rot=(0, 0, 0), pivot=None, faces=None):
    if pivot is None:
        pivot = [mn[0] + size[0] / 2, mn[1] + size[1] / 2, mn[2] + size[2] / 2]
    bones[b]['cubes'].append(dict(mn=list(mn), size=list(size), mat=mat, rot=list(rot), pivot=list(pivot), faces=faces or {}))

def box_c(b, c, size, mat, rot=(0, 0, 0), faces=None):
    mn = [c[0] - size[0] / 2, c[1] - size[1] / 2, c[2] - size[2] / 2]
    cube(b, mn, size, mat, rot, list(c), faces)

D = math.radians

# ---------------------------------------------------------------- 寸法（Java の HraesvelgrModel と同じ）
BODY = (0.0, 27.0, 2.0)        # 胴の中心
SHOULDER = (9.0, 32.0, -7.0)   # 右の肩（左は x を反転）
ARM, FORE, HAND = 22.0, 20.0, 12.0
NECK = (0.0, 31.0, -15.0)
HEAD = (0.0, 38.0, -23.0)
JAW = (0.0, 35.0, -29.0)
TAIL = (0.0, 28.0, 18.0)
HIP = (6.0, 20.0, 4.0)
KNEE = (6.0, 11.0, 5.0)
ANKLE = (6.0, 2.0, 4.0)
HORN = (4.0, 43.0, -20.0)

bone('root', None, (0, 0, 0))
bone('body', 'root', BODY)
# 胴: 背は暗い羽、胸はふくらんだ縞の羽
box_c('body', (0, 27, 3), [20, 17, 32], 'plume', faces={'down': 'breast'})
box_c('body', (0, 24.5, -10), [18, 17, 10], 'breast', faces={'up': 'plume'})
box_c('body', (0, 21, 6), [16, 6, 22], 'breast')
box_c('body', (0, 35.4, 4), [16, 2.4, 26], 'covert')                      # 背の羽の重なり
box_c('body', (0, 34.0, -8), [17, 4, 8], 'nape')                          # 首の付け根の金色の羽
# 首
bone('neck', 'body', NECK)
box_c('neck', (0, 33, -18), [11, 11, 10], 'nape', rot=(D(25), 0, 0))
# 頭
bone('head', 'neck', HEAD)
box_c('head', (0, 38.5, -24), [11, 11, 12], 'nape', faces={'east': 'eye', 'west': 'eye'})
box_c('head', (0, 43.2, -25), [12, 2.6, 9], 'plume')                        # 眉の張り出し
box_c('head', (0, 39.5, -17.5), [10, 9, 3], 'nape', rot=(D(-15), 0, 0))     # 後頭部の羽
for k, (dx, dy) in enumerate([(-3, 0), (0, 1.5), (3, 0)]):                    # 冠羽
    box_c('head', (dx, 43.5 + dy, -16.5), [2.5, 1.2, 7], 'plume', rot=(D(-28), D(dx * 4), 0))
# くちばし（上）: 太く、先が下へ鉤のように曲がる
box_c('head', (0, 38.0, -32.5), [6, 6, 6], 'beak')
box_c('head', (0, 36.5, -36.6), [4.6, 5, 3], 'beak', rot=(D(18), 0, 0))
box_c('head', (0, 33.6, -38.0), [3.2, 3.6, 2.2], 'beak_tip', rot=(D(30), 0, 0))
box_c('head', (0, 35.5, -31.5), [5.2, 1.2, 6.5], 'mouth')                    # 口の中（上あご）
# 下あご（ブレスの時に開く）
bone('jaw', 'head', JAW)
box_c('jaw', (0, 34.2, -33.0), [4.6, 1.6, 7.5], 'beak', faces={'up': 'mouth'})
# 角: 頭の後ろから後ろへ伸び、上へ反る（アイベックスのような節）
for sx, side in ((1, 'r'), (-1, 'l')):
    base = (sx * HORN[0], HORN[1], HORN[2])
    bone(f'horn_{side}', 'head', base)
    p = list(base)
    ang = D(-20)          # 後ろ上がり（x 軸まわり、正で前が上）
    th = 4.2
    for i, L in enumerate([7.0, 7.0, 6.5, 6.0, 5.0]):
        # 後ろ（+z）へ伸びながら上へ反っていく
        dirz, diry = math.cos(ang), math.sin(-ang)
        c = (p[0] + sx * 0.6 * i, p[1] + diry * L / 2, p[2] + dirz * L / 2)
        box_c(f'horn_{side}', c, [th, th, L + 0.6], 'horn' if i % 2 == 0 else 'horn_ring', rot=(ang, D(sx * -8), 0))
        p = [p[0] + sx * 0.6, p[1] + diry * L, p[2] + dirz * L]
        ang -= D(17)
        th *= 0.82
    box_c(f'horn_{side}', (p[0], p[1] + 0.8, p[2] - 0.4), [th, 2.2, th], 'horn_dark', rot=(ang, 0, 0))

# 翼（右 +x。左は同じ形を反転）
WING_ROWS = []
for sx, side in ((1, 'r'), (-1, 'l')):
    sh = (sx * SHOULDER[0], SHOULDER[1], SHOULDER[2])
    bone(f'wing_{side}', 'body', sh)
    x0 = sh[0]
    def span(a, L):          # sh から ±x へ a..a+L
        return (x0 + sx * a) if sx > 0 else (x0 + sx * (a + L))
    cube(f'wing_{side}', [span(0, ARM), sh[1] - 1.5, sh[2] - 2], [ARM, 3, 18], 'covert')
    # 次列風切（後ろの縁の長い羽）
    for k in range(4):
        a = 1 + k * 5.2
        cube(f'wing_{side}', [span(a, 5.6), sh[1] - 0.6, sh[2] + 15], [5.6, 1, 9 - k * 0.4], 'flight_z')
    fo = (sh[0] + sx * ARM, sh[1], sh[2])
    bone(f'fore_{side}', f'wing_{side}', fo)
    x0 = fo[0]
    cube(f'fore_{side}', [span(0, FORE), fo[1] - 1.1, fo[2] - 1.5], [FORE, 2.2, 16], 'covert')
    for k in range(4):
        a = 0.5 + k * 4.9
        cube(f'fore_{side}', [span(a, 5.2), fo[1] - 0.5, fo[2] + 13.5], [5.2, 1, 9.5 - k * 0.6], 'flight_z')
    ha = (fo[0] + sx * FORE, fo[1], fo[2])
    bone(f'hand_{side}', f'fore_{side}', ha)
    x0 = ha[0]
    cube(f'hand_{side}', [span(0, HAND), ha[1] - 0.8, ha[2] - 1], [HAND, 1.6, 13], 'covert')
    # 初列風切: 指のように開いた6枚
    for k in range(6):
        L = 26 - abs(k - 2) * 1.8
        phi = D(6 + k * 12)                 # 後ろへ扇のように開く
        root = (ha[0] + sx * (HAND - 2), ha[1] - 0.2 + k * 0.06, ha[2] + 1.0 + k * 2.0)
        d = (sx * math.cos(phi), 0, math.sin(phi))
        c = (root[0] + d[0] * L / 2, root[1], root[2] + d[2] * L / 2)
        box_c(f'hand_{side}', c, [L, 0.9, 3.8], 'flight_x', rot=(0, -sx * phi, 0))

# 尾: 7枚の扇
bone('tail', 'body', TAIL)
for k in range(7):
    a = (k - 3) * D(11)
    L = 22 - abs(k - 3) * 1.2
    c = (math.sin(a) * L / 2, TAIL[1] - 0.2 + abs(k - 3) * 0.05, TAIL[2] + math.cos(a) * L / 2)
    box_c('tail', c, [4.6, 1, L], 'flight_z', rot=(0, a, 0))
box_c('tail', (0, TAIL[1] + 0.7, TAIL[2] + 4), [12, 1.5, 9], 'covert')

# 脚: 羽毛の「ズボン」、黄色い鱗の脛、黒い大きな爪
for sx, side in ((1, 'r'), (-1, 'l')):
    hip = (sx * HIP[0], HIP[1], HIP[2])
    bone(f'thigh_{side}', 'body', hip)
    box_c(f'thigh_{side}', (hip[0], hip[1] - 4, hip[2] + 0.5), [7, 10, 7.5], 'pants')
    kn = (sx * KNEE[0], KNEE[1], KNEE[2])
    bone(f'shin_{side}', f'thigh_{side}', kn)
    box_c(f'shin_{side}', (kn[0], kn[1] + 1.5, kn[2]), [6, 4, 6], 'pants')
    box_c(f'shin_{side}', (kn[0], kn[1] - 4.2, kn[2] - 0.5), [3.6, 9, 3.6], 'tarsus')
    an = (sx * ANKLE[0], ANKLE[1], ANKLE[2])
    bone(f'foot_{side}', f'shin_{side}', an)
    box_c(f'foot_{side}', (an[0], an[1] - 0.6, an[2]), [5, 2.4, 5], 'tarsus')
    for k, yaw in enumerate([-28, 0, 28]):
        bone(f'toe_{side}{k}', f'foot_{side}', (an[0], an[1] - 0.8, an[2] - 1.5))
        y = D(yaw)
        L = 7.5 if k == 1 else 6.5
        c = (an[0] - math.sin(y) * L / 2, an[1] - 0.9, an[2] - 1.5 - math.cos(y) * L / 2)
        box_c(f'toe_{side}{k}', c, [2.2, 1.8, L], 'tarsus', rot=(0, y, 0))
        tip = (an[0] - math.sin(y) * L, an[1] - 1.4, an[2] - 1.5 - math.cos(y) * L)
        box_c(f'toe_{side}{k}', (tip[0], tip[1], tip[2] - 0.6), [1.5, 1.6, 3.2], 'talon', rot=(D(-35), y, 0))
    bone(f'toe_{side}b', f'foot_{side}', (an[0], an[1] - 0.8, an[2] + 1.5))
    box_c(f'toe_{side}b', (an[0], an[1] - 0.9, an[2] + 4), [2.2, 1.8, 5], 'tarsus')
    box_c(f'toe_{side}b', (an[0], an[1] - 1.3, an[2] + 6.8), [1.5, 1.6, 3.0], 'talon', rot=(D(35), 0, 0))

# ---------------------------------------------------------------- テクスチャの素材
TEX = 512
TILE = 64
DENS = 2
tiles = ['plume', 'breast', 'covert', 'nape', 'flight_x', 'flight_z', 'pants', 'tarsus', 'talon', 'beak', 'beak_tip',
         'mouth', 'horn', 'horn_ring', 'horn_dark', 'eye']
tile_pos = {n: ((i % 8) * TILE, (i // 8) * TILE) for i, n in enumerate(tiles)}
FULL = {'eye'}          # 面にタイルをまるごと貼る

def write(path_geo, ident):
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
            fs = {'north': (sz[0], sz[1]), 'south': (sz[0], sz[1]), 'east': (sz[2], sz[1]), 'west': (sz[2], sz[1]),
                  'up': (sz[0], sz[2]), 'down': (sz[0], sz[2])}
            for fn, (fw, fh) in fs.items():
                mat = c['faces'].get(fn, c['mat'])
                tx, ty = tile_pos[mat]
                if mat in FULL:
                    # 目: 面の大きさ×DENS だけを、素材の左上から（模様の1ドット＝モデルの1ドット。細かく見えない）
                    u, v, uw, uh = tx, ty, min(TILE, max(1, fw * DENS)), min(TILE, max(1, fh * DENS))
                else:
                    uw, uh = min(TILE, max(1, fw * DENS)), min(TILE, max(1, fh * DENS))
                    hsh = int(hashlib.md5(f'{name}{ci}{fn}'.encode()).hexdigest()[:8], 16)
                    u = tx + (hsh % 1000) / 1000 * (TILE - uw)
                    v = ty + ((hsh // 1000) % 1000) / 1000 * (TILE - uh)
                uv[fn] = {'uv': [round(u, 2), round(v, 2)], 'uv_size': [round(uw, 2), round(uh, 2)]}
            cj['uv'] = uv
            cj['inflate'] = round(0.01 + 0.005 * (len(cubes) * 7 + sum(map(ord, name))) % 0.045, 4)
            cubes.append(cj)
        if cubes: bj['cubes'] = cubes
        out.append(bj)
    geo = {'format_version': '1.12.0', 'minecraft:geometry': [{'description': {'identifier': ident, 'texture_width': TEX, 'texture_height': TEX,
                                                                                 'visible_bounds_width': 14, 'visible_bounds_height': 6, 'visible_bounds_offset': [0, 2, 0]},
                                                                 'bones': out}]}
    json.dump(geo, open(path_geo, 'w'), indent=1)
    print('bones', len(order), 'cubes', sum(len(bones[b]['cubes']) for b in order))

if __name__ == '__main__':
    write(sys.argv[1], 'geometry.hraesvelgr')
