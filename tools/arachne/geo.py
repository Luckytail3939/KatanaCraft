"""
アラクネの GeckoLib モデル（.geo.json）と、面ごとに貼るテクスチャ（素材の見本を並べたアトラス）を作る。
座標は「描画される空間」（y 上・前が -Z・単位はピクセル、地面が y=0）で書き、geo.json へ書き出す時に x を反転する。
"""
import math, json, sys
import numpy as np

# ---------------------------------------------------------------- 部品
bones = {}      # name -> dict(parent, pivot, cubes=[])
order = []
def bone(name, parent, pivot):
    bones[name] = dict(parent=parent, pivot=list(pivot), cubes=[])
    order.append(name)

def cube(b, mn, size, mat, rot=(0, 0, 0), pivot=None, faces=None):
    """mn = 最小の角, size = 大きさ, rot = 箱の回転（ラジアン, 中心は pivot）。faces で面ごとの素材を上書き"""
    if pivot is None:
        pivot = [mn[0] + size[0] / 2, mn[1] + size[1] / 2, mn[2] + size[2] / 2]
    bones[b]['cubes'].append(dict(mn=list(mn), size=list(size), mat=mat, rot=list(rot), pivot=list(pivot), faces=faces or {}))

def box_c(b, c, size, mat, rot=(0, 0, 0), faces=None):
    """中心 c の箱（回転の中心も c）"""
    mn = [c[0] - size[0] / 2, c[1] - size[1] / 2, c[2] - size[2] / 2]
    cube(b, mn, size, mat, rot, list(c), faces)

def seg_x(b, start, length, thick, mat, sx=1, rot=(0, 0, 0), faces=None, yoff=0.0, zoff=0.0):
    """start から ±x へ伸びる棒"""
    x0 = start[0] if sx > 0 else start[0] - length
    cube(b, [x0, start[1] - thick / 2 + yoff, start[2] - thick / 2 + zoff], [length, thick, thick], mat, rot, list(start), faces)

D = math.radians
bone('root', None, [0, 0, 0])

# ================= 蜘蛛の下半身（第一形態） =================
T = (0.0, 11.0, 1.0)  # 頭胸部の中心
bone('spider', 'root', T)
bone('thorax', 'spider', T)
box_c('thorax', T, [12, 6, 12], 'carapace')
box_c('thorax', (0, T[1] + 3.2, T[2] + 0.5), [9, 2, 9], 'carapace')
box_c('thorax', (0, T[1] - 3.0, T[2]), [10, 1.5, 10], 'carapace')
bone('face', 'thorax', (0, T[1] + 0.5, T[2] - 6))
box_c('face', (0, T[1] + 0.5, T[2] - 8), [8, 5, 4], 'carapace', faces={'north': 'spidereyes'})
bone('fang_l', 'face', (-2, T[1] - 1.5, T[2] - 9.5))
box_c('fang_l', (-2, T[1] - 3.5, T[2] - 10), [1.4, 4, 1.4], 'bone', rot=(D(-15), 0, D(8)))
bone('fang_r', 'face', (2, T[1] - 1.5, T[2] - 9.5))
box_c('fang_r', (2, T[1] - 3.5, T[2] - 10), [1.4, 4, 1.4], 'bone', rot=(D(-15), 0, D(-8)))
# 腹（大きな丸い腹: 前後に輪切りの板を重ねる）
A0 = (0, 12.5, T[2] + 6)
A = (0, 16.0, T[2] + 20.0)
RX, RY, RZ = 13.0, 12.0, 15.0
bone('abdomen', 'spider', A0)
slices = 9
for k in range(slices):
    zz = -RZ + (k + 0.5) * (2 * RZ / slices)
    f = math.sqrt(max(0.0, 1 - (zz / RZ) ** 2))
    dz = 2 * RZ / slices + 0.2
    for (hy, wf) in ((0.0, 1.0), (0.62, 0.72), (-0.62, 0.72), (0.9, 0.38), (-0.88, 0.4)):
        w = 2 * RX * f * wf
        h = 2 * RY * f * (0.45 if hy == 0 else 0.28)
        if w < 1.2 or h < 0.8: continue
        cy = A[1] + hy * RY * f * 0.78
        mat = 'abdomen'
        faces = {}
        if hy >= 0.85: faces = {'up': 'rune'}
        if hy == 0 and k == slices - 1: faces = {'south': 'rune'}
        box_c('abdomen', (0, cy, A[2] + zz), [w, h, dz], mat, faces=faces)
# 糸疣
box_c('abdomen', (0, A[1] - 2, A[2] + RZ + 1), [4, 3, 3], 'carapace', rot=(D(20), 0, 0))
# 脚: 左右4本ずつ。根もと（yaw）→ 上の節（上へ）→ 下の節（鎌のように長い）
LEG_Z = [-4.0, -1.5, 1.5, 4.0]
L1 = 18.0
L2 = [30.0, 27.0, 27.0, 26.0]
for side, sx in (('l', -1), ('r', 1)):
    for i in range(4):
        hip = (sx * 6.0, T[1] + 0.5, T[2] + LEG_Z[i])
        bone(f'leg_{side}{i}', 'spider', hip)
        bone(f'leg_{side}{i}_up', f'leg_{side}{i}', hip)
        seg_x(f'leg_{side}{i}_up', hip, L1, 2.2, 'bone', sx, faces={'down': 'bone_edge'})
        # 上の節の棘
        for j, u in enumerate((0.35, 0.7)):
            px = hip[0] + sx * L1 * u
            box_c(f'leg_{side}{i}_up', (px, hip[1] + 1.8, hip[2]), [1.0, 2.6, 1.0], 'blackbone', rot=(0, 0, D(-25 * sx)))
        knee = (hip[0] + sx * L1, hip[1], hip[2])
        bone(f'leg_{side}{i}_lo', f'leg_{side}{i}_up', knee)
        box_c(f'leg_{side}{i}_lo', knee, [2.8, 2.8, 2.8], 'carapace', rot=(D(45), 0, 0))
        l2 = L2[i]
        seg_x(f'leg_{side}{i}_lo', knee, l2 * 0.45, 2.0, 'bone', sx, faces={'down': 'bone_edge'})
        seg_x(f'leg_{side}{i}_lo', (knee[0] + sx * l2 * 0.45, knee[1], knee[2]), l2 * 0.3, 1.5, 'bone', sx, faces={'down': 'bone_edge'})
        seg_x(f'leg_{side}{i}_lo', (knee[0] + sx * l2 * 0.75, knee[1], knee[2]), l2 * 0.25, 0.9, 'blackbone', sx)
        # 鎌の刃（下の節の下側に沿う薄い板）
        bl = l2 * (0.7 if i == 0 else 0.55)
        cube(f'leg_{side}{i}_lo', [knee[0] + (sx * l2 * 0.3 if sx > 0 else -l2 * 0.3 - bl), knee[1] - 3.2, knee[2] - 0.3], [bl, 2.6, 0.6],
             'blade', rot=(0, 0, D(-4 * sx)), pivot=[knee[0] + sx * l2 * 0.3, knee[1], knee[2]])

# ================= 人の上半身 =================
HIP = (0.0, 17.0, -4.0)   # 第一形態の腰（第二形態は動きで持ち上げる）
bone('human', 'root', HIP)
bone('hips', 'human', HIP)
box_c('hips', (0, HIP[1] + 1.5, HIP[2]), [6.4, 3.5, 4.0], 'black', faces={'north': 'white'})
bone('chest', 'human', (0, HIP[1] + 3.2, HIP[2]))
C0 = HIP[1] + 3.2
box_c('chest', (0, C0 + 2.0, HIP[2]), [5.4, 4, 3.4], 'black')                 # 腹
box_c('chest', (0, C0 + 6.0, HIP[2]), [7.0, 4.4, 3.8], 'black')               # 胸
box_c('chest', (0, C0 + 3.5, HIP[2] - 1.85), [2.2, 6.5, 0.4], 'white')       # 前の白い帯
box_c('chest', (-1.7, C0 + 6.0, HIP[2] - 2.1), [3.0, 3.0, 1.6], 'black', rot=(D(8), D(-10), 0))  # 胸当て
box_c('chest', (1.7, C0 + 6.0, HIP[2] - 2.1), [3.0, 3.0, 1.6], 'black', rot=(D(8), D(10), 0))
box_c('chest', (0, C0 + 8.6, HIP[2]), [2.2, 1.6, 2.2], 'skin')               # 首
for sx in (-1, 1):  # 肩の棘
    box_c('chest', (sx * 3.8, C0 + 8.3, HIP[2]), [2.6, 1.6, 3.0], 'black', rot=(0, 0, D(-20 * sx)))
    box_c('chest', (sx * 4.8, C0 + 9.4, HIP[2] + 0.3), [0.8, 3.0, 0.8], 'blackbone', rot=(0, 0, D(-30 * sx)))
HEAD = (0, C0 + 9.4, HIP[2])
bone('head', 'chest', HEAD)
box_c('head', (0, HEAD[1] + 3.0, HEAD[2]), [5.6, 6, 5.6], 'skin', faces={'north': 'face_skin'})
# ---- 顔: 縦長の平たい目（瞬きは縦に縮める）と、目の上のまつ毛。口はない ----
FZ = HEAD[2] - 2.8
EYE_W, EYE_H = 1.15, 1.75
EYE_B = HEAD[1] + 0.75            # 目の下端
for side, sx in (('l', -1), ('r', 1)):
    ex = sx * 1.3
    piv = (ex, EYE_B + EYE_H * 0.35, FZ)      # 瞬きで閉じる所（下から 1/3 あたり）
    bone(f'eye_{side}', 'head', piv)
    cube(f'eye_{side}', [ex - EYE_W / 2, EYE_B, FZ - 0.05], [EYE_W, EYE_H, 0.04], 'eye2')
    # まつ毛: 目の上の縁に沿い、目尻へ跳ねる（瞬きで目と一緒に下がる）
    bone(f'lash_{side}', 'head', piv)
    top = EYE_B + EYE_H
    cube(f'lash_{side}', [ex - EYE_W / 2 - 0.05 + (0.1 if sx > 0 else -0.1), top - 0.12, FZ - 0.09], [EYE_W + 0.2, 0.3, 0.04], 'lash')
    cube(f'lash_{side}', [ex + sx * (EYE_W / 2 + 0.05) - 0.25, top - 0.2, FZ - 0.09], [0.5, 0.26, 0.04], 'lash', rot=(0, 0, D(-28 * sx)))

# 黒いフード（縁は紫）
bone('hood', 'head', HEAD)
box_c('hood', (0, HEAD[1] + 6.4, HEAD[2] + 0.4), [7.4, 1.4, 7.4], 'hood')                     # 頭頂
box_c('hood', (0, HEAD[1] + 5.4, HEAD[2] + 3.6), [7.4, 3.6, 1.2], 'hood', rot=(D(-12), 0, 0))  # 後ろ
box_c('hood', (0, HEAD[1] + 1.8, HEAD[2] + 3.9), [7.0, 4.0, 1.0], 'hood', rot=(D(8), 0, 0))
for sx in (-1, 1):
    box_c('hood', (sx * 3.65, HEAD[1] + 3.6, HEAD[2] + 0.6), [0.9, 6.6, 6.6], 'hood', rot=(0, 0, D(-4 * sx)))   # 横
    box_c('hood', (sx * 3.3, HEAD[1] + 0.2, HEAD[2] - 1.6), [1.0, 3.2, 2.6], 'hood', rot=(D(12), D(10 * sx), D(-8 * sx)))  # あごの横の垂れ
box_c('hood', (0, HEAD[1] + 6.2, HEAD[2] - 3.5), [7.6, 1.3, 1.6], 'hood', rot=(D(18), 0, 0), faces={'down': 'hood_in'})  # ひさし
bone('hood_tip', 'hood', (0, HEAD[1] + 6.6, HEAD[2] + 3.6))   # とがった先（揺れる）
box_c('hood_tip', (0, HEAD[1] + 7.0, HEAD[2] + 4.6), [3.0, 2.6, 3.0], 'hood', rot=(D(-35), 0, 0))
box_c('hood_tip', (0, HEAD[1] + 8.0, HEAD[2] + 6.6), [1.8, 1.8, 3.0], 'hood', rot=(D(-55), 0, 0))
box_c('hood_tip', (0, HEAD[1] + 8.4, HEAD[2] + 8.6), [1.0, 1.0, 2.0], 'hood', rot=(D(-70), 0, 0))
# 肩にかかる、フードの裾
for sx in (-1, 1):
    box_c('hood', (sx * 3.2, HEAD[1] - 1.6, HEAD[2] + 1.6), [3.6, 1.0, 5.0], 'hood', rot=(0, 0, D(-28 * sx)))
box_c('hood', (0, HEAD[1] - 1.2, HEAD[2] + 3.6), [7.4, 3.0, 1.0], 'hood', rot=(D(15), 0, 0))
box_c('head', (0, HEAD[1] + 5.4, HEAD[2] - 2.6), [6.0, 1.2, 1.0], 'hair')     # 前髪の付け根
for sx in (-1, 1):
    box_c('head', (sx * 3.1, HEAD[1] + 3.4, HEAD[2] + 0.6), [0.9, 5.4, 5.0], 'hair')  # 横髪の土台
    box_c('head', (sx * 1.0, HEAD[1] + 7.0, HEAD[2] - 0.5), [0.5, 2.0, 0.5], 'hair', rot=(D(-20), 0, D(-20 * sx)))  # アホ毛
# 前髪: 7房（それぞれ別に揺れる）。目の上で止まる長さ、外の2房は頬まで
BANGS = [(-2.5, 3.6, 1.0, 8), (-1.65, 2.3, 1.0, 6), (-0.8, 1.9, 0.95, 3), (0.0, 2.4, 0.9, 0), (0.8, 1.9, 0.95, -3), (1.65, 2.3, 1.0, -6), (2.5, 3.6, 1.0, -8)]
for k, (x, l, w, a) in enumerate(BANGS):
    top = (x, HEAD[1] + 5.6, FZ - 0.35 - 0.05 * (k % 2))
    bone(f'bang_{k}', 'head', top)
    cube(f'bang_{k}', [x - w / 2, top[1] - l, top[2] - 0.25], [w, l, 0.5], 'hair', rot=(D(-6), 0, D(a)), pivot=list(top))
    tip = 0.6 if l < 3 else 0.9
    cube(f'bang_{k}', [x - w * 0.3, top[1] - l - tip + 0.2, top[2] - 0.2], [w * 0.6, tip, 0.4], 'hair', rot=(D(-6), 0, D(a * 1.4)), pivot=list(top))  # 毛先
# もみあげ: フードの外へ出て、胸まで垂れる（左右2房 × 3節）
SIDE = [(2.75, -3.05, 1.0, 0.8, (4.0, 4.0, 3.6)), (3.3, -2.45, 0.8, 0.7, (3.4, 3.4, 3.0))]
for side, sx in (('l', -1), ('r', 1)):
    for s_, (x, zz, w, dd, segs) in enumerate(SIDE):
        p = [sx * x, HEAD[1] + 4.3, HEAD[2] + zz]
        parent = 'head'
        for k, l in enumerate(segs):
            name = f'side_{side}{s_}_{k}'
            bone(name, parent, p)
            ww = w * (1 - 0.15 * k)
            cube(name, [p[0] - ww / 2, p[1] - l - 0.15, p[2] - dd / 2], [ww, l + 0.3, dd], 'hair')
            if k == 2:
                cube(name, [p[0] - ww * 0.3, p[1] - l - 0.9, p[2] - dd * 0.3], [ww * 0.6, 0.9, dd * 0.6], 'hair')
            p = [p[0], p[1] - l, p[2]]
            parent = name
# 長い後ろ髪（何枚もの板を扇に）
bone('hair_back', 'head', (0, HEAD[1] + 5, HEAD[2] + 2.8))
# 長い後ろ髪: 9房 × 3節（根もと → 中 → 毛先）。節ごとに遅れて揺れる
HAIR = [(-3.4, 17, -15), (-2.6, 21, -10), (-1.7, 24, -6), (-0.85, 26, -2.5), (0.0, 27, 0), (0.85, 26, 2.5), (1.7, 24, 6), (2.6, 21, 10), (3.4, 17, 15)]
HAIR_SEG = (0.36, 0.34, 0.30)
for j, (x, l, a) in enumerate(HAIR):
    w = 1.5 if abs(x) < 3 else 1.2
    zz = HEAD[2] + 2.8 + (0.25 if j % 2 else 0.0)
    p = [x, HEAD[1] + 5, zz]
    parent = 'hair_back'
    for k, f in enumerate(HAIR_SEG):
        name = f'hair{j}_{k}'
        bone(name, parent, p)
        seg = l * f
        ww = w * (1.0 - 0.18 * k)
        # 少し外へ開き、後ろへ傾ける
        cube(name, [p[0] - ww / 2, p[1] - seg - 0.2, p[2] - 0.45], [ww, seg + 0.4, 0.9], 'hair', rot=(D(5), 0, D(a * (1 + 0.25 * k))), pivot=list(p))
        if k == 2:
            cube(name, [p[0] - ww * 0.3, p[1] - seg - 1.2, p[2] - 0.3], [ww * 0.6, 1.2, 0.6], 'hair', rot=(D(5), 0, D(a * 1.6)), pivot=list(p))
        ang = D(a * (1 + 0.25 * k))
        p = [p[0] - math.sin(ang) * seg, p[1] - math.cos(ang) * seg, p[2] + math.sin(D(5)) * seg]
        parent = name
# 腕（黒い長手袋と爪）
for side, sx in (('l', -1), ('r', 1)):
    sh = (sx * 4.4, C0 + 7.4, HIP[2])
    bone(f'arm_{side}', 'chest', sh)
    box_c(f'arm_{side}', (sh[0], sh[1] - 2.8, sh[2]), [2.0, 6.0, 2.0], 'skin')
    el = (sh[0], sh[1] - 5.8, sh[2])
    bone(f'forearm_{side}', f'arm_{side}', el)
    box_c(f'forearm_{side}', (el[0], el[1] - 3.0, el[2]), [2.2, 6.0, 2.2], 'black')
    box_c(f'forearm_{side}', (el[0] + sx * 1.2, el[1] - 1.5, el[2]), [0.6, 2.4, 0.6], 'blackbone', rot=(0, 0, D(-30 * sx)))
    hd = (el[0], el[1] - 6.0, el[2])
    bone(f'hand_{side}', f'forearm_{side}', hd)
    box_c(f'hand_{side}', (hd[0], hd[1] - 1.0, hd[2]), [1.8, 2.0, 1.6], 'black')
    for k in range(3):
        box_c(f'hand_{side}', (hd[0] + (k - 1) * 0.6, hd[1] - 3.0, hd[2] - 0.4), [0.4, 2.6, 0.4], 'blackbone', rot=(D(-12), 0, D((k - 1) * 10)))
# 大鎌（右手）: 長い柄、飾りの頭、大きな三日月の刃（刃先が光る・背に棘）、内側の細い刃、石突きの小刃
HR = (4.4, C0 + 7.4 - 5.8 - 6.0 - 1.0, HIP[2])
bone('scythe', 'hand_r', HR)
SL = 54.0                       # 柄の長さ
sb = HR[1] - 16                 # 柄の下端
st = sb + SL                    # 柄の上端
for k, (y0, y1, w) in enumerate([(sb, sb + 14, 1.6), (sb + 14, sb + 30, 1.7), (sb + 30, sb + 44, 1.6), (sb + 44, st, 1.8)]):
    box_c('scythe', (HR[0], (y0 + y1) / 2, HR[2]), [w, y1 - y0, w], 'shaft' if k % 2 == 0 else 'black')
for y in (sb + 14, sb + 30, sb + 44):  # 継ぎ目の輪
    box_c('scythe', (HR[0], y, HR[2]), [2.6, 1.2, 2.6], 'black', rot=(0, D(45), 0))
    box_c('scythe', (HR[0], y, HR[2]), [2.2, 0.6, 2.2], 'glow', rot=(0, D(45), 0))
# 握りの巻き
for k in range(5):
    box_c('scythe', (HR[0], HR[1] - 3 + k * 2.2, HR[2]), [2.0, 0.8, 2.0], 'black', rot=(0, D(20 * k), D(8)))
# 石突き: 下へ尖る小刃
box_c('scythe', (HR[0], sb - 1.2, HR[2]), [2.4, 2.4, 2.4], 'black', rot=(D(45), 0, D(45)))
box_c('scythe', (HR[0], sb - 4.0, HR[2]), [1.2, 4.0, 1.2], 'blackbone', rot=(D(8), 0, 0))
box_c('scythe', (HR[0], sb - 2.5, HR[2] + 2.2), [0.6, 2.0, 4.0], 'scythe_blade', rot=(D(-30), 0, 0))
# 頭の飾り: 菱形の芯・紫の石・巻きつく蜘蛛の脚
top = (HR[0], st + 1.5, HR[2])
box_c('scythe', top, [4.4, 4.4, 4.4], 'black', rot=(D(45), 0, D(45)))
box_c('scythe', (HR[0], top[1], top[2] - 2.4), [1.8, 1.8, 0.8], 'glow', rot=(0, 0, D(45)))
for sx in (-1, 1):
    for k in range(3):
        a = D(25 + k * 35)
        box_c('scythe', (HR[0] + sx * 2.6, top[1] - 1.5 + k * 1.8, top[2] + (k - 1) * 1.2), [0.7, 3.4, 0.7], 'blackbone',
              rot=(D(15 * (k - 1)), 0, sx * a))
box_c('scythe', (HR[0], top[1] + 3.6, top[2]), [1.0, 4.0, 1.0], 'blackbone', rot=(D(10), 0, 0))   # 上の棘
bone('blade1', 'scythe', top)
# 三日月の主刃: 前（-Z）へ伸びて下へ反る。下側の縁が光る
pz, py = top[2] - 1.0, top[1] + 0.5
segsb = [(7.0, 6.4, -6), (7.0, 6.0, 10), (7.0, 5.4, 26), (6.5, 4.6, 42), (6.0, 3.8, 58), (5.5, 2.8, 74), (4.5, 1.8, 90)]
spine = []
for k, (l, w, a) in enumerate(segsb):
    th = D(a)
    cz, cy = pz - math.cos(th) * l / 2, py - math.sin(th) * l / 2
    # 刃の板（上側＝背は黒、下側＝刃先へ）
    box_c('blade1', (HR[0], cy - math.cos(th) * w * 0.3, cz + math.sin(th) * w * 0.3), [0.9, w, l + 0.5], 'scythe_blade', rot=(-th, 0, 0))
    # 刃先の光の帯
    box_c('blade1', (HR[0], cy - math.cos(th) * w * 0.82, cz + math.sin(th) * w * 0.82), [0.5, 0.6, l + 0.4], 'glow', rot=(-th, 0, 0))
    spine.append((cy + math.cos(th) * w * 0.25, cz - math.sin(th) * w * 0.25, th))
    pz, py = pz - math.cos(th) * l, py - math.sin(th) * l
# 切っ先
box_c('blade1', (HR[0], py - 0.8, pz + 0.3), [0.7, 2.6, 0.7], 'blackbone', rot=(D(-20), 0, 0))
# 背の棘
for k in (1, 2, 3, 4):
    cy, cz, th = spine[k]
    box_c('blade1', (HR[0], cy + math.cos(th) * 1.4, cz - math.sin(th) * 1.4), [0.7, 2.4, 1.1], 'blackbone', rot=(-th + D(35), 0, 0))
# 内側の細い刃（二重の刃）
pz, py = top[2] - 1.5, top[1] - 2.2
for k, (l, w, a) in enumerate([(6.0, 1.8, 14), (6.0, 1.6, 32), (5.5, 1.3, 50), (5.0, 1.0, 68)]):
    th = D(a)
    cz, cy = pz - math.cos(th) * l / 2, py - math.sin(th) * l / 2
    box_c('blade1', (HR[0] + 0.9, cy, cz), [0.5, w, l + 0.4], 'blade', rot=(-th, 0, 0))
    pz, py = pz - math.cos(th) * l, py - math.sin(th) * l
# 反対側（後ろ）の鉤
box_c('blade1', (HR[0], top[1] + 0.5, top[2] + 4.5), [0.8, 3.0, 7.0], 'scythe_blade', rot=(D(-30), 0, 0))
box_c('blade1', (HR[0], top[1] - 1.6, top[2] + 8.0), [0.7, 1.4, 3.0], 'blackbone', rot=(D(-65), 0, 0))

# ---- 第一形態: 蜘蛛にまたがる白い脚 ----
bone('seat', 'human', HIP)
for sx in (-1, 1):
    box_c('seat', (sx * 1.8, HIP[1] - 0.5, HIP[2] - 3.0), [3.0, 3.0, 7.0], 'skin', rot=(D(25), D(-12 * sx), 0))
    box_c('seat', (sx * 2.4, HIP[1] - 3.5, HIP[2] - 6.5), [3.2, 3.6, 4.0], 'white', rot=(D(55), D(-12 * sx), 0))

# ---- 第二形態: 二本の脚と、裂けた長い裳裾 ----
for side, sx in (('l', -1), ('r', 1)):
    th0 = (sx * 1.8, HIP[1], HIP[2])
    bone(f'thigh_{side}', 'human', th0)
    box_c(f'thigh_{side}', (th0[0], th0[1] - 5.5, th0[2]), [3.0, 11, 3.0], 'skin' if sx > 0 else 'black')
    kn = (th0[0], th0[1] - 11, th0[2])
    bone(f'shin_{side}', f'thigh_{side}', kn)
    box_c(f'shin_{side}', (kn[0], kn[1] - 5.5, kn[2]), [2.8, 11, 2.8], 'white')
    box_c(f'shin_{side}', (kn[0], kn[1] - 0.5, kn[2] - 1.4), [2.2, 3.0, 1.0], 'black', rot=(D(-15), 0, 0))
    box_c(f'shin_{side}', (kn[0], kn[1] - 11.5, kn[2] - 0.8), [2.0, 2.0, 4.0], 'black', rot=(D(-10), 0, 0))
    box_c(f'shin_{side}', (kn[0], kn[1] - 13.0, kn[2] - 2.6), [0.8, 3.0, 0.8], 'blackbone', rot=(D(-40), 0, 0))
bone('skirt', 'human', (0, HIP[1] + 1.0, HIP[2]))
# 腰回りを広げる張り（腰と裾の付け根のすき間をふさぐ）
box_c('skirt', (0, HIP[1] + 0.9, HIP[2]), [9.0, 1.6, 8.2], 'black')
box_c('skirt', (0, HIP[1] + 1.75, HIP[2]), [7.6, 0.6, 6.8], 'shard')
import random
rnd = random.Random(5)
# 裂けた長い裳裾: 28枚 × 2節（腰 → 裾）。1枚ずつ外へ開き、裾は遅れてはためく
SKIRT_N = 16
for j in range(SKIRT_N):
    a = (j / SKIRT_N) * math.tau
    r0 = 4.6        # 腰回り（脚が裾を貫かないよう、太ももの外側より広く）
    l = rnd.uniform(18, 30) * (1.0 if math.cos(a) > 0 else 1.15)
    w = rnd.uniform(3.0, 4.2)
    mat = ['shard', 'shard', 'white', 'black', 'shard', 'white', 'shard'][j % 7]
    px, pz = math.sin(a) * r0, HIP[2] - math.cos(a) * r0 * 0.92
    top = [px, HIP[1] + 1.0, pz]
    up = l * 0.45
    bone(f'sk{j}', 'skirt', top)
    cube(f'sk{j}', [px - w / 2, top[1] - up - 0.2, pz - 0.3], [w, up + 0.4, 0.6], mat, rot=(0, -a, 0), pivot=list(top))
    # 下の節は、上の節の先から（外へ少し開いた所）
    tilt = D(10)
    mid = [px + math.sin(a) * math.sin(tilt) * up, top[1] - up, pz - math.cos(a) * math.sin(tilt) * up]
    bone(f'sk{j}b', f'sk{j}', mid)
    cube(f'sk{j}b', [mid[0] - w * 0.45, mid[1] - (l - up), mid[2] - 0.3], [w * 0.9, l - up, 0.6], mat, rot=(0, -a, 0), pivot=list(mid))
    cube(f'sk{j}b', [mid[0] - w * 0.2, mid[1] - (l - up) - 1.6, mid[2] - 0.25], [w * 0.4, 1.8, 0.5], mat, rot=(0, -a, 0), pivot=list(mid))  # 裂けた先
# ---- 第二形態: 背中の蜘蛛脚の羽（3対6本。3つの節と、先に三日月の刃。各関節に外へ向く棘） ----
def joint_deco(b, p, sx, f):
    """関節: 菱形の節・紫の輪・外（上と後ろ）へ向く棘"""
    box_c(b, p, [2.6 * f, 2.6 * f, 2.6 * f], 'black', rot=(D(45), 0, D(45)))
    box_c(b, p, [1.0, 2.9 * f, 2.9 * f], 'glow', rot=(D(45), 0, 0))
    box_c(b, (p[0] + sx * 0.6, p[1] + 2.4 * f, p[2] + 0.3), [0.8, 3.6 * f, 0.8], 'blackbone', rot=(D(-15), 0, D(-35 * sx)))
    box_c(b, (p[0] + sx * 0.4, p[1] + 0.8 * f, p[2] + 2.2 * f), [0.7, 0.7, 3.0 * f], 'blackbone', rot=(D(25), D(30 * sx), 0))

def limb(b, p0, length, t0, t1, sx):
    """先細りの節（2枚重ね）と、上側の背びれ"""
    h = length / 2
    seg_x(b, p0, h + 0.3, t0, 'black', sx)
    seg_x(b, (p0[0] + sx * h, p0[1], p0[2]), h, (t0 + t1) / 2, 'black', sx)
    box_c(b, (p0[0] + sx * h * 0.55, p0[1] + t0 * 0.45, p0[2]), [h * 0.9, 0.6, t0 * 0.7], 'carapace')
    box_c(b, (p0[0] + sx * length * 0.55, p0[1] + t0 * 0.55, p0[2] + 0.2), [0.6, 1.8, 0.6], 'blackbone', rot=(0, 0, D(-40 * sx)))

WING_PAIRS = [(7.6, 1.0), (5.4, 0.88), (3.2, 0.76)]   # (高さ, 大きさ)
WING_LEN = {}
for i in range(6):
    pr, sx = i // 2, (-1 if i % 2 == 0 else 1)
    y, f = WING_PAIRS[pr]
    base = (sx * (1.6 + pr * 0.4), C0 + y, HIP[2] + 2.0)
    la, lb, lc = 15 * f, 16 * f, 12 * f
    WING_LEN[i] = (la, lb, lc)
    bone(f'wing{i}', 'chest', base)
    bone(f'wing{i}_a', f'wing{i}', base)
    box_c(f'wing{i}', base, [2.4, 3.0, 2.0], 'black')            # 背中の付け根
    limb(f'wing{i}_a', base, la, 2.6 * f, 2.2 * f, sx)
    j1 = (base[0] + sx * la, base[1], base[2])
    bone(f'wing{i}_b', f'wing{i}_a', j1)
    joint_deco(f'wing{i}_b', j1, sx, f)
    limb(f'wing{i}_b', j1, lb, 2.1 * f, 1.7 * f, sx)
    j2 = (j1[0] + sx * lb, j1[1], j1[2])
    bone(f'wing{i}_c', f'wing{i}_b', j2)
    joint_deco(f'wing{i}_c', j2, sx, f * 0.9)
    limb(f'wing{i}_c', j2, lc, 1.6 * f, 1.3 * f, sx)
    j3 = (j2[0] + sx * lc, j2[1], j2[2])
    # 先の刃（大鎌より簡素な三日月: 外側は黒い背、内側の刃先が紫に光る）
    bone(f'wing{i}_blade', f'wing{i}_c', j3)
    bb = f'wing{i}_blade'
    joint_deco(bb, j3, sx, f * 0.8)
    box_c(bb, (j3[0] + sx * 1.2, j3[1] + 3.0 * f, j3[2]), [0.9, 5.0 * f, 0.9], 'blackbone', rot=(0, 0, D(-20 * sx)))   # 上へ伸びる棘
    px, py = j3[0], j3[1] - 0.5
    for k, (l, w, phi) in enumerate([(5.5, 6.0, 24), (5.5, 6.2, 10), (5.2, 5.6, -6), (4.8, 4.6, -24), (4.2, 3.4, -44), (3.4, 2.0, -64)]):
        l, w, ph = l * f, w * f, D(phi)
        dx, dy = sx * math.sin(ph), -math.cos(ph)
        nx, ny = -sx * math.cos(ph), -math.sin(ph)          # 内側（刃先の側）
        cx, cy = px + dx * l / 2, py + dy * l / 2
        box_c(bb, (cx + nx * w * 0.05, cy + ny * w * 0.05, j3[2]), [w * 0.5, l + 0.4, 0.8], 'scythe_blade', rot=(0, 0, sx * ph))   # 黒い背
        box_c(bb, (cx + nx * w * 0.52, cy + ny * w * 0.52, j3[2]), [w * 0.5, l + 0.3, 0.55], 'shard', rot=(0, 0, sx * ph))     # 紫の刃
        box_c(bb, (cx + nx * w * 0.8, cy + ny * w * 0.8, j3[2]), [0.5, l + 0.3, 0.4], 'glow', rot=(0, 0, sx * ph))
        if k in (1, 3):   # 背の棘
            box_c(bb, (cx - nx * w * 0.35, cy - ny * w * 0.35, j3[2]), [2.2 * f, 0.7, 0.7], 'blackbone', rot=(0, 0, sx * ph + D(25 * sx)))
        px, py = px + dx * l, py + dy * l
    box_c(bb, (px - sx * 0.6, py - 0.4, j3[2]), [1.6, 0.6, 0.6], 'blackbone', rot=(0, 0, D(-10 * sx)))   # 切っ先

# ---------------------------------------------------------------- テクスチャ（素材の見本）
TEX = 512
TILE = 64
DENS = 2  # 1ピクセルあたりのテクセル
tiles = ['carapace', 'abdomen', 'rune', 'bone', 'bone_edge', 'skin', 'hair', 'black', 'white', 'shard', 'membrane', 'glow',
         'face', 'shaft', 'blade', 'scythe_blade', 'spidereyes', 'blackbone', 'hood', 'hood_in',
         'face_skin', 'eye_white', 'iris', 'lash', 'mouth_in', 'lip', 'eye2']
tile_pos = {n: ((i % 8) * TILE, (i // 8) * TILE) for i, n in enumerate(tiles)}

def write(path_geo, ident):
    out = []
    import hashlib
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
                uw, uh = min(TILE, max(1, fw * DENS)), min(TILE, max(1, fh * DENS))
                if mat in ('face', 'spidereyes', 'rune') or (mat in ('face_skin', 'iris', 'mouth_in', 'eye_white', 'eye2') and fn == 'north'):
                    u, v = tx, ty
                    uw, uh = TILE, TILE
                    if mat in ('face', 'face_skin'): uw, uh = 24, 24
                    if mat == 'spidereyes': uw, uh = 32, 20
                    if mat == 'iris': uw, uh = 18, 25
                    if mat == 'mouth_in': uw, uh = 28, 18
                    if mat == 'eye_white': uw, uh = 32, 30
                    if mat == 'eye2': uw, uh = 10, 15
                else:
                    hsh = int(hashlib.md5(f'{name}{ci}{fn}'.encode()).hexdigest()[:8], 16)
                    u = tx + (hsh % 1000) / 1000 * (TILE - uw)
                    v = ty + ((hsh // 1000) % 1000) / 1000 * (TILE - uh)
                uv[fn] = {'uv': [round(u, 2), round(v, 2)], 'uv_size': [round(uw, 2), round(uh, 2)]}
            cj['uv'] = uv
            # ちらつき（同じ所に面が重なる z-fighting）よけ: 箱ごとにほんの少しずつ違う大きさにふくらませる。
            # 顔のパーツは、重なる順番を決めて置いてあるので、そのまま。
            if not name.startswith(('eye_', 'lash_')):
                cj['inflate'] = round(0.01 + 0.005 * (len(cubes) * 7 + sum(map(ord, name))) % 0.045, 4)
            cubes.append(cj)
        if cubes: bj['cubes'] = cubes
        out.append(bj)
    geo = {'format_version': '1.12.0', 'minecraft:geometry': [{'description': {'identifier': ident, 'texture_width': TEX, 'texture_height': TEX,
                                                                                 'visible_bounds_width': 8, 'visible_bounds_height': 6, 'visible_bounds_offset': [0, 2, 0]},
                                                                 'bones': out}]}
    json.dump(geo, open(path_geo, 'w'), indent=1)
    n = sum(len(bones[b]['cubes']) for b in order)
    print('bones', len(order), 'cubes', n)

if __name__ == '__main__':
    write(sys.argv[1], 'geometry.arachne')
