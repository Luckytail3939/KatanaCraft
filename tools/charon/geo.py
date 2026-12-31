"""
カロン（冥界の川の渡し守）の GeckoLib モデル（.geo.json）。テクスチャは素材の見本を並べたアトラス（tex.py）。
座標は「描画される空間」（y 上・前が -Z・単位はピクセル、地面が y=0）で書き、geo.json へ書き出す時に x を反転する。
右の腕は +x、左は -x。

  python3 geo.py <出力フォルダ>  → charon / charon_skull / charon_bigskull / charon_bone の .geo.json
"""
import math, json, sys, hashlib

D = math.radians


class Model:
    def __init__(self):
        self.bones = {}
        self.order = []

    def bone(self, name, parent, pivot):
        self.bones[name] = dict(parent=parent, pivot=list(pivot), cubes=[])
        self.order.append(name)

    def cube(self, b, mn, size, mat, rot=(0, 0, 0), pivot=None, faces=None):
        if pivot is None:
            pivot = [mn[0] + size[0] / 2, mn[1] + size[1] / 2, mn[2] + size[2] / 2]
        self.bones[b]['cubes'].append(dict(mn=list(mn), size=list(size), mat=mat, rot=list(rot), pivot=list(pivot), faces=faces or {}))

    def box(self, b, c, size, mat, rot=(0, 0, 0), faces=None):
        """中心 c の箱（回転の中心も c）"""
        mn = [c[0] - size[0] / 2, c[1] - size[1] / 2, c[2] - size[2] / 2]
        self.cube(b, mn, size, mat, rot, list(c), faces)


# ---------------------------------------------------------------- テクスチャの見本
TEX = 512
TILE = 64
DENS = 1          # 1 ピクセルに 1 テクセル（マイクラらしい粗さ）
tiles = ['robe', 'robe_dark', 'rag', 'hood_face', 'void', 'skin', 'bone', 'bone_dark',
         'wood', 'wood_dark', 'iron', 'lantern', 'spirit', 'glow', 'skull_face', 'eye_glow',
         'vertebra', 'robe_light', 'oar_blade', 'spirit_dark', 'skull_face_big']
tile_pos = {n: ((i % 8) * TILE, (i // 8) * TILE) for i, n in enumerate(tiles)}
# 面いっぱいに見本を1枚貼る素材（顔など）。値はその見本の使う大きさ
FULL = {'hood_face': (10, 12), 'skull_face': (8, 7), 'skull_face_big': (20, 17)}

# ================================================================== カロン本体
charon = Model()
M = charon
M.bone('root', None, [0, 0, 0])

# ---------------- 小舟（第一形態。舳先は前 = -Z）
M.bone('boat', 'root', [0, 0, 0])
BL = 60          # 胴の長さ
M.box('boat', (0, 1.5, 0), [15, 3, BL], 'wood_dark')
for sx in (-1, 1):
    M.box('boat', (sx * 8.0, 5.5, 0), [2, 7, BL - 2], 'wood', faces={'up': 'wood_dark'})
    M.box('boat', (sx * 8.6, 9.4, 0), [2.6, 1.4, BL + 1], 'wood_dark')
    for k in range(5):    # 外側の板の継ぎ目
        M.box('boat', (sx * 9.2, 3.0 + (k % 2) * 3.4, -BL / 2 + 6 + k * 12), [0.6, 1.0, 10], 'wood_dark')
for k in range(4):        # 中の肋材
    M.box('boat', (0, 3.6, -21 + k * 14), [14, 1.2, 1.6], 'wood_dark')
# 舳先（前へ細くなりながら反り上がる）
M.bone('prow', 'boat', [0, 3, -BL / 2])
for k in range(7):
    t = k / 6
    w = 15 - 11 * t
    z = -BL / 2 - 2 - k * 2.2
    y0 = 1.0 + 6 * t * t
    M.box('prow', (0, y0 + (8 - 6 * t) / 2, z), [w, 8 + 4 * t, 2.6], 'wood', faces={'up': 'wood_dark'})
M.box('prow', (0, 17.5, -BL / 2 - 17), [3, 9, 3], 'wood_dark', rot=(D(-18), 0, 0))
# 舳先の灯り（棒の先に吊るした角灯）
M.bone('lantern', 'prow', [0, 21, -BL / 2 - 19])
M.box('lantern', (0, 21.5, -BL / 2 - 21), [1.2, 1.2, 5], 'iron')
M.box('lantern', (0, 18.6, -BL / 2 - 23.5), [0.6, 4, 0.6], 'iron')
M.box('lantern', (0, 14.2, -BL / 2 - 23.5), [4.4, 5.6, 4.4], 'lantern')
M.box('lantern', (0, 17.4, -BL / 2 - 23.5), [5.2, 1, 5.2], 'iron')
M.box('lantern', (0, 11.0, -BL / 2 - 23.5), [5.2, 1, 5.2], 'iron')
# 艫（後ろ。少し反る）
for k in range(4):
    t = k / 3
    w = 15 - 8 * t
    M.box('boat', (0, 1.0 + 3 * t + (8 - 2 * t) / 2, BL / 2 + 1.5 + k * 2.2), [w, 8, 2.6], 'wood', faces={'up': 'wood_dark'})
# 舟べりから垂れる鎖
for sx in (-1, 1):
    for j, z in enumerate((-14, 8)):
        for k in range(4):
            M.box('boat', (sx * 9.8, 8.6 - k * 2.0, z + (k % 2) * 0.6), [0.7, 1.8, 1.2 if k % 2 else 0.7], 'iron')

# ---------------- 体（細身で背が高い。腰の高さ 22。第一形態では舟の床に立つように持ち上げる）
HIP = (0, 22, 0)
M.bone('body', 'root', HIP)
# 長衣の裾（下へ広がる、輪切りの箱）。下半分は 'skirt'（しゃがむと縮んで広がる）
# 裾は左右に割れていて（skirt_r / skirt_l）、歩くと脚に合わせて引っぱられる
M.bone('skirt', 'body', [0, 12, 0.9])
for side, sx in (('r', 1), ('l', -1)):
    M.bone(f'skirt_{side}', 'skirt', [sx * 2.5, 13, 0.9])
for k in range(8):
    t = k / 7                       # 0 = 腰, 1 = 裾
    y = 23 - t * 21
    w = 8.0 + 6.5 * t
    d = 5.6 + 4.8 * t
    mat = 'robe' if k % 3 else 'robe_dark'
    if k < 4:
        M.box('body', (0, y - 1.6, 0.6 + 0.6 * t), [w, 3.3, d], mat)
    else:
        for side, sx in (('r', 1), ('l', -1)):
            M.box(f'skirt_{side}', (sx * w / 4, y - 1.6, 0.6 + 0.6 * t), [w / 2, 3.3, d], mat)
# 脚（ふだんは長衣の中。壁に足をつけて、しゃがんで力をためる時に見える）
for side, sx in (('r', 1), ('l', -1)):
    hx = sx * 2.5
    M.bone(f'leg_{side}', 'body', [hx, 20, 0.8])
    M.box(f'leg_{side}', (hx, 15.5, 0.8), [2.8, 10, 2.8], 'robe_dark')
    M.bone(f'shin_{side}', f'leg_{side}', [hx, 11, 0.8])
    M.box(f'shin_{side}', (hx, 6.6, 0.8), [2.2, 9.2, 2.2], 'rag')
    M.box(f'shin_{side}', (hx, 10.6, 0.5), [2.6, 2.0, 2.6], 'bone')          # ひざ
    M.bone(f'foot_{side}', f'shin_{side}', [hx, 2, 0.8])
    M.box(f'foot_{side}', (hx, 0.9, -0.4), [2.4, 1.8, 4.6], 'skin')
    for f in range(3):
        M.box(f'foot_{side}', (hx + (f - 1) * 0.7, 0.4, -3.1), [0.5, 0.8, 1.2], 'bone_dark')   # 爪
# 裾のぼろ（揺れる）
RAGS = 14
for i in range(RAGS):
    a = i / RAGS * math.tau
    r_x, r_z = 7.6, 5.6
    px, pz = math.sin(a) * r_x, 1.2 - math.cos(a) * r_z
    L = 4 + (i * 7 % 5)
    M.bone(f'rag{i}', 'skirt_r' if px >= 0 else 'skirt_l', [px, 3, pz])
    M.box(f'rag{i}', (px, 3 - L / 2, pz), [2.4, L, 0.7], 'rag', rot=(0, -a, 0))
# 胸（前かがみ）
M.bone('chest', 'body', [0, 24, 1])
M.box('chest', (0, 30.5, 1.2), [8.5, 13, 6], 'robe')
M.box('chest', (0, 36.6, 1.4), [12, 4.4, 8], 'robe_dark')                    # 肩にかかる外套
for sx in (-1, 1):
    M.box('chest', (sx * 5.9, 34.0, 1.4), [1.8, 4.6, 7.6], 'rag')             # 肩のぼろ
for k in range(6):                                                           # 胸に掛けた鎖
    t = k / 5
    M.box('chest', (-3.8 + 7.6 * t, 34 - 6 * t, -1.95), [1.2, 0.9, 0.7], 'iron', rot=(0, 0, D(-30)))
# 背中の外套（3段に垂れる）
M.bone('cape0', 'chest', [0, 38, 5.2])
M.box('cape0', (0, 31.5, 5.6), [10.5, 13, 1.2], 'robe_dark')
M.bone('cape1', 'cape0', [0, 25, 6.0])
M.box('cape1', (0, 19, 6.3), [11.5, 12, 1.2], 'robe_dark')
M.bone('cape2', 'cape1', [0, 13, 6.6])
for k in range(5):
    L = 5 + (k * 5 % 6)
    M.box('cape2', (-4.8 + k * 2.4, 13 - L / 2, 6.8 + (k % 2) * 0.3), [2.2, L, 0.9], 'rag')
# 頭（深くとがった頭巾。顔は闇で、目だけ光る）
M.bone('head', 'chest', [0, 38.5, 0])
M.box('head', (0, 44.5, -0.3), [9, 11, 9], 'robe', faces={'north': 'hood_face'})
M.box('head', (0, 50.8, 1.0), [7, 3.0, 7], 'robe', rot=(D(16), 0, 0))
M.box('head', (0, 52.6, 4.6), [3.2, 3.2, 4.6], 'robe_dark', rot=(D(34), 0, 0))
M.box('head', (0, 54.0, 7.6), [1.8, 1.8, 3.0], 'robe_dark', rot=(D(48), 0, 0))   # 頭巾の先が後ろへたれる
M.box('head', (0, 49.6, -4.9), [9.6, 1.8, 2.2], 'robe_dark')                  # ひさし
for sx in (-1, 1):
    M.box('head', (sx * 4.75, 44, -4.6), [1.0, 10, 1.6], 'robe_dark')         # 頭巾の縁
    M.box('head', (sx * 3.6, 38.2, -2.8), [2.0, 3.6, 2.4], 'rag')             # 襟元のぼろ
# 腕（細い袖。右手にオール）
for side, sx in (('r', 1), ('l', -1)):
    sh = (sx * 6.0, 36.0, 1.2)
    M.bone(f'arm_{side}', 'chest', sh)
    M.box(f'arm_{side}', (sh[0] + sx * 0.8, 31.0, 1.2), [3.4, 10, 3.6], 'robe')
    el = (sh[0] + sx * 0.8, 26.0, 1.2)
    M.bone(f'forearm_{side}', f'arm_{side}', el)
    M.box(f'forearm_{side}', (el[0], 21.6, 0.9), [4.4, 9.0, 4.6], 'robe_dark')       # 袖
    M.box(f'forearm_{side}', (el[0], 16.8, 0.9), [4.8, 1.8, 5.0], 'rag')             # 袖口のぼろ
    hd = (el[0], 16.6, 0.8)
    M.bone(f'hand_{side}', f'forearm_{side}', hd)
    M.box(f'hand_{side}', (hd[0], 14.8, 0.8), [2.0, 3.4, 2.2], 'skin')
    for f in range(3):
        M.box(f'hand_{side}', (hd[0] - sx * 0.6, 12.7, 0.0 + f * 0.75), [0.6, 2.2, 0.6], 'skin')
# オール（右手で握る。縦に長く、下の端が水かき）
OAR = (6.8, 14.6, 0.8)
M.bone('oar', 'hand_r', OAR)
M.box('oar', (OAR[0], OAR[1] + 4, OAR[2]), [1.3, 74, 1.3], 'wood')                       # 柄（上へ 41・下へ 33）
M.box('oar', (OAR[0], OAR[1] + 41.5, OAR[2]), [2.2, 2.2, 2.2], 'wood_dark')
M.box('oar', (OAR[0], OAR[1] - 38, OAR[2]), [5.4, 14, 0.9], 'oar_blade')                  # 水かき
M.box('oar', (OAR[0], OAR[1] - 30.5, OAR[2]), [3.0, 3, 1.3], 'wood_dark')
# 振った時の軌跡を描くための目印（箱なし）: 水かきの根もとと切っ先
M.bone('oar_mid', 'oar', [OAR[0], OAR[1] - 28, OAR[2]])
M.bone('oar_tip', 'oar', [OAR[0], OAR[1] - 50, OAR[2]])
# 第二形態: 瘴気をまとって鋭くなった刃（青白く光る）
M.bone('oar_edge', 'oar', OAR)
for sx in (-1, 1):
    M.box('oar_edge', (OAR[0] + sx * 3.0, OAR[1] - 38, OAR[2]), [0.6, 14.5, 1.1], 'glow')
M.box('oar_edge', (OAR[0], OAR[1] - 48.5, OAR[2]), [2.6, 6, 0.8], 'glow', rot=(0, 0, D(45)))   # 切っ先
M.box('oar_edge', (OAR[0], OAR[1] - 53, OAR[2]), [1.0, 6, 0.7], 'glow')
for k in range(4):
    M.box('oar_edge', (OAR[0] + (k - 1.5) * 1.3, OAR[1] - 31 - k * 3, OAR[2] + 0.8), [0.8, 2.5, 0.5], 'spirit')
# 腰から生える蛇の骨のような尾（第二形態）。骨の +Z（後ろ）へつながる
TAIL_N = 14
SEG = 6.5
M.bone('tail0', 'body', [0, 20.5, 4.6])
prev = 'tail0'
z = 4.6
TY = 20.5
for k in range(TAIL_N):
    name = f'tail{k}' if k else 'tail0'
    if k:
        M.bone(name, prev, [0, TY, z])
    f = 1.0 - 0.5 * k / TAIL_N
    M.box(name, (0, TY, z + SEG / 2), [3.2 * f, 3.2 * f, SEG - 0.6], 'vertebra')
    M.box(name, (0, TY + 2.4 * f, z + SEG / 2 + 0.6), [0.8, 3.6 * f, 1.6 * f], 'bone', rot=(D(-35), 0, 0))       # 背の棘
    M.box(name, (0, TY, z + SEG / 2), [8.5 * f, 0.9, 1.2], 'bone_dark')                                       # 横の突起
    for sx in (-1, 1):                                                                                     # 肋のような鉤
        M.box(name, (sx * 3.8 * f, TY - 1.9 - 0.8 * f, z + SEG / 2 + 0.4), [0.8, 3.4 * f, 0.9], 'bone', rot=(D(-20), 0, D(sx * 25)))
    prev = name
    z += SEG
M.bone('tail_tip', prev, [0, TY, z])
M.box('tail_tip', (0, TY, z + 4.5), [2.4, 2.4, 9], 'bone')
M.box('tail_tip', (0, TY, z + 10.5), [1.4, 1.4, 4], 'glow')
for sx in (-1, 1):
    M.box('tail_tip', (sx * 1.8, TY, z + 5), [0.8, 0.8, 6], 'bone', rot=(0, D(sx * 25), 0))

# ================================================================== 追尾する髑髏
skull = Model()
skull.bone('root', None, [0, 0, 0])
skull.bone('skull', 'root', [0, 4, 0])
skull.box('skull', (0, 5, 0), [8, 7, 8], 'bone', faces={'north': 'skull_face'})
skull.box('skull', (0, 9, 0.6), [7, 1.4, 6.6], 'bone')
skull.bone('jaw', 'skull', [0, 2, 1])
skull.box('jaw', (0, 1.0, -0.6), [6.4, 2.0, 5.6], 'bone_dark')
for k in range(4):   # 後ろへたなびく怨霊の尾
    t = k / 3
    skull.box('skull', (0, 5 - t * 0.6, 5 + k * 2.6), [6.5 - t * 4.5, 5.5 - t * 3.8, 2.6], 'spirit' if k % 2 else 'spirit_dark')

# ================================================================== 地面から出る大きな髑髏（砲台）
big = Model()
big.bone('root', None, [0, 0, 0])
big.bone('pile', 'root', [0, 0, 0])
for i in range(12):   # 足もとの骨の山
    a = i / 12 * math.tau
    r = 22 + (i * 5 % 7)
    big.box('pile', (math.sin(a) * r, 2.5, math.cos(a) * r), [16, 2.4, 2.6], 'bone' if i % 2 else 'bone_dark', rot=(0, a + 0.4, D(10 * ((i % 3) - 1))))
for i in range(6):    # 小さな髑髏
    a = i / 6 * math.tau + 0.3
    r = 26
    big.box('pile', (math.sin(a) * r, 4, math.cos(a) * r), [7, 6.5, 7], 'bone', rot=(0, a + math.pi, 0), faces={'south': 'skull_face'})
big.bone('bigskull', 'root', [0, 14, 4])
big.box('bigskull', (0, 32, 2), [40, 34, 40], 'bone', faces={'north': 'skull_face_big'})
big.box('bigskull', (0, 51, 4), [34, 5, 34], 'bone')
big.box('bigskull', (0, 32, 24), [32, 28, 4], 'bone_dark')
for sx in (-1, 1):
    big.box('bigskull', (sx * 21, 30, 0), [3, 18, 26], 'bone_dark')                 # 頬骨
big.bone('bjaw', 'bigskull', [0, 16, 8])
big.box('bjaw', (0, 12.5, -2), [32, 8, 30], 'bone_dark')
for k in range(8):
    big.box('bjaw', (-12.25 + k * 3.5, 17.2, -16.5), [2.6, 3.5, 2.2], 'bone')        # 下の歯
big.bone('beye', 'bigskull', [-9, 34, -18.5])
big.box('beye', (-9, 34, -16.6), [5, 5, 1.0], 'eye_glow')                            # 目の奥の光（ここからビーム）
big.box('beye', (9, 34, -16.6), [5, 5, 1.0], 'eye_glow')

# ================================================================== 地面から突き出る骨・尾の切っ先
bone = Model()
bone.bone('root', None, [0, 0, 0])
bone.bone('bones', 'root', [0, 0, 0])
for i, (x, z, h, tilt) in enumerate([(0, 0, 40, 0), (5, 3, 28, 14), (-5, 2, 24, -16), (2, -5, 20, -10), (-3, -4, 16, 12)]):
    rx, rz = D(tilt * 0.6), D(tilt)
    bone.box('bones', (x, h / 2, z), [3.2, h, 3.2], 'bone', rot=(rx, 0, rz))
    # 先の関節の膨らみ（傾きにあわせて先へずらす）
    tx = x - math.sin(rz) * h * 0.5
    tz = z + math.sin(rx) * h * 0.5
    ty = h * math.cos(rz) * 0.98
    bone.box('bones', (tx, ty, tz), [5.5, 4.5, 5.5], 'bone_dark', rot=(rx, 0, rz))
bone.bone('spike', 'root', [0, 0, 0])   # 尾の切っ先（地面から突き上げる）
for k in range(6):
    t = k / 5
    bone.box('spike', (0, 4 + k * 6, 0), [6 - 3.5 * t, 6.4, 6 - 3.5 * t], 'vertebra' if k < 5 else 'bone')
bone.box('spike', (0, 41, 0), [1.6, 8, 1.6], 'glow')
for sx in (-1, 1):
    bone.box('spike', (sx * 3.5, 22, 0), [0.8, 7, 0.8], 'bone', rot=(0, 0, D(-sx * 25)))


# ================================================================== 飛んでくる死者の手（開いた手のひら＝はりて）
# 手のひらは前（-Z）を向き、指は上（+Y）。手首は y=0、後ろ（+Z）へ怨霊の腕がたなびく
palm = Model()
palm.bone('root', None, [0, 0, 0])
palm.bone('palm', 'root', [0, 0, 0])
palm.box('palm', (0, 6.5, 0), [10, 10, 2.2], 'spirit', faces={'north': 'spirit_dark'})
for f in range(4):
    fx = -3.75 + f * 2.5
    ln = [7.5, 9, 8.5, 6.5][f]
    spread = (f - 1.5) * 7
    palm.box('palm', (fx + math.sin(D(spread)) * ln / 2, 11.5 + ln / 2, 0), [1.8, ln, 1.8], 'spirit', rot=(0, 0, D(-spread)))
    palm.box('palm', (fx + math.sin(D(spread)) * (ln + 0.6), 11.5 + ln + 0.4, -0.4), [1.2, 1.6, 1.2], 'glow', rot=(D(-20), 0, D(-spread)))
palm.box('palm', (6.6, 7, 0.2), [2.0, 6.5, 2.0], 'spirit', rot=(0, 0, D(-55)))   # 親指
palm.box('palm', (0, 6.0, -1.25), [4, 4, 0.4], 'glow')                          # 手のひらの光
for k in range(4):                                                               # 後ろへたなびく腕
    t = k / 3
    palm.box('palm', (0, 1.5 - t * 1.5, 3 + k * 3.2), [6.5 - t * 4.2, 6.0 - t * 3.6, 3.2], 'spirit' if k % 2 == 0 else 'spirit_dark')

# ================================================================== 地面から斜めに突き出る大きな骨（乗れる）
# 骨の +Y が伸びる向き。根もと y=0 から先 y=192（12 ブロック）。描く時に傾ける
gbone = Model()
gbone.bone('root', None, [0, 0, 0])
gbone.bone('gb', 'root', [0, 0, 0])
GB_LEN = 192
gbone.box('gb', (0, GB_LEN / 2, 0), [20, GB_LEN, 20], 'bone')
gbone.box('gb', (0, GB_LEN / 2, 0), [20, GB_LEN - 12, 20], 'bone_dark', rot=(0, D(45), 0))
for k in range(5):     # 節のような膨らみとひび
    y = 30 + k * 30
    gbone.box('gb', (0, y, 0), [22.5, 3, 22.5], 'bone_dark')
for sx in (-1, 1):     # 先のこぶ（二つに割れる）と、根もとのこぶ
    gbone.box('gb', (sx * 10, GB_LEN + 6, 0), [24, 26, 24], 'bone')
    gbone.box('gb', (sx * 10, GB_LEN + 15, 1), [18, 8, 18], 'bone_dark')
    gbone.box('gb', (sx * 9, 8, 0), [22, 22, 22], 'bone')

# ================================================================== 投げたオール（まん中が原点。柄は +Y、水かきは -Y）
oar = Model()
oar.bone('root', None, [0, 0, 0])
oar.bone('spin', 'root', [0, 0, 0])
oar.box('spin', (0, 4, 0), [1.3, 74, 1.3], 'wood')
oar.box('spin', (0, 41.5, 0), [2.2, 2.2, 2.2], 'wood_dark')
oar.box('spin', (0, -30, 0), [5.4, 14, 0.9], 'oar_blade')
oar.box('spin', (0, -22.5, 0), [3.0, 3, 1.3], 'wood_dark')
for sx in (-1, 1):
    oar.box('spin', (sx * 3.0, -30, 0), [0.6, 14.5, 1.1], 'glow')
oar.box('spin', (0, -40.5, 0), [2.6, 6, 0.8], 'glow', rot=(0, 0, D(45)))
oar.box('spin', (0, -45, 0), [1.0, 6, 0.7], 'glow')

# ================================================================== 書き出し
def write(model, path_geo, ident, bounds=(4, 4)):
    out = []
    for name in model.order:
        b = model.bones[name]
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
                    uw, uh = FULL[mat]
                    u, v = tx, ty
                else:
                    uw, uh = min(TILE, max(1, fw * DENS)), min(TILE, max(1, fh * DENS))
                    hsh = int(hashlib.md5(f'{ident}{name}{ci}{fn}'.encode()).hexdigest()[:8], 16)
                    u = tx + (hsh % 1000) / 1000 * (TILE - uw)
                    v = ty + ((hsh // 1000) % 1000) / 1000 * (TILE - uh)
                uv[fn] = {'uv': [round(u, 2), round(v, 2)], 'uv_size': [round(uw, 2), round(uh, 2)]}
            cj['uv'] = uv
            # 重なった面のちらつきよけ: 箱ごとにほんの少しずつふくらませる
            cj['inflate'] = round(0.01 + 0.005 * (len(cubes) * 7 + sum(map(ord, name))) % 0.045, 4)
            cubes.append(cj)
        if cubes: bj['cubes'] = cubes
        out.append(bj)
    geo = {'format_version': '1.12.0', 'minecraft:geometry': [{'description': {
        'identifier': ident, 'texture_width': TEX, 'texture_height': TEX,
        'visible_bounds_width': bounds[0], 'visible_bounds_height': bounds[1], 'visible_bounds_offset': [0, bounds[1] / 2, 0]},
        'bones': out}]}
    json.dump(geo, open(path_geo, 'w'), indent=1)
    n = sum(len(model.bones[b]['cubes']) for b in model.order)
    print(ident, 'bones', len(model.order), 'cubes', n)


if __name__ == '__main__':
    o = sys.argv[1]
    write(charon, o + '/charon.geo.json', 'geometry.charon', (8, 6))
    write(skull, o + '/charon_skull.geo.json', 'geometry.charon_skull', (2, 2))
    write(big, o + '/charon_bigskull.geo.json', 'geometry.charon_bigskull', (6, 5))
    write(bone, o + '/charon_bone.geo.json', 'geometry.charon_bone', (3, 4))
    write(palm, o + '/charon_palm.geo.json', 'geometry.charon_palm', (3, 3))
    write(gbone, o + '/charon_bigbone.geo.json', 'geometry.charon_bigbone', (16, 16))
    write(oar, o + '/charon_oar.geo.json', 'geometry.charon_oar', (6, 6))
