# 欠片と、はがれた鎧の模型
import json, random, math
from PIL import Image
import parts, export
main_uv = parts.pack()
cubes_of = {p['name']: p['cubes'] for p in parts.P}

# ---- はがれた鎧（本体のテクスチャをそのまま使う）----
pieces = []
uvm = {}
def piece(name, src, idx_list, center):
    cs = []
    for k, i in enumerate(idx_list):
        c = cubes_of[src][i]
        ox, oy, oz, dx, dy, dz = c[:6]
        t = (ox - center[0], oy - center[1], oz - center[2], dx, dy, dz)
        if len(c) > 6:
            cc = c[6]['center']
            t = t + ({'rot': c[6]['rot'], 'center': (cc[0] - center[0], cc[1] - center[1], cc[2] - center[2])},)
        cs.append(t)
        uvm[(name, k)] = main_uv[(src, i)]
    pieces.append(dict(name=name, parent=None, pivot=(0, 22, 0), rot=(0, 0, 0), cubes=cs, kind='armor'))
piece('piece_chest', 'armor_chest', [0, 1, 2, 3, 4, 5], (0, -1, -14.5))
piece('piece_back', 'armor_back', [0, 1, 3, 4, 5, 9], (0, -9, -6))
piece('piece_back2', 'armor_back', [2, 6, 7, 8, 10], (0, -9, 7))
piece('piece_shoulder', 'armor_shoulder_l', [0, 1, 2, 3, 4], (1.5, 1, 0))
piece('piece_helm', 'armor_helm', [0, 1, 2, 3, 4, 5, 6, 7], (0, -6, -6))
piece('piece_hip', 'armor_hip_l', [0, 1, 2, 3], (1.5, 2, 1))
json.dump(export.geo("geometry.raiju_armor_piece", pieces, parts.TEX_W, parts.TEX_H, uvm, (3, 2, 0.5)),
          open('raiju_armor_piece.geo.json', 'w'), indent=1)

# ---- 磁鉄鉱の欠片（厚みのある結晶）----
sh = []
sh.append(dict(name='shard', parent=None, pivot=(0, 20, 0), rot=(0, 0, 0), cubes=[], kind='x'))
sh.append(dict(name='crystal_a', parent='shard', pivot=(0, 0, 0), rot=(0, 0, 0.785), cubes=[(-2, -2, -5, 4, 4, 10)], kind='x'))
sh.append(dict(name='crystal_b', parent='shard', pivot=(0, 0, 0), rot=(0.785, 0, 0), cubes=[(-1.5, -1.5, -3, 3, 3, 6)], kind='x'))
sh.append(dict(name='tip_f', parent='shard', pivot=(0, 0, -5), rot=(0, 0, 0.785), cubes=[(-1, -1, -3, 2, 2, 3)], kind='x'))
sh.append(dict(name='tip_b', parent='shard', pivot=(0, 0, 5), rot=(0, 0, 0.785), cubes=[(-1, -1, 0, 2, 2, 2)], kind='x'))
suv = {('crystal_a', 0): (0, 0), ('crystal_b', 0): (0, 14), ('tip_f', 0): (18, 14), ('tip_b', 0): (18, 19)}
json.dump(export.geo("geometry.raiju_shard", sh, 32, 32, suv, (2, 2, 0)), open('raiju_shard.geo.json', 'w'), indent=1)

S = 4
img = Image.new('RGBA', (32 * S, 32 * S), (0, 0, 0, 0)); p = img.load()
gl = Image.new('RGBA', (32 * S, 32 * S), (0, 0, 0, 0)); g = gl.load()
random.seed(5)
def box(u, v, dx, dy, dz):
    return (u * S, v * S, 2 * (dx + dz) * S, (dz + dy) * S)
for (u, v), (dx, dy, dz) in (((0, 0), (4, 4, 10)), ((0, 14), (3, 3, 6)), ((18, 14), (2, 2, 3)), ((18, 19), (2, 2, 2))):
    x, y, w, h = box(u, v, dx, dy, dz)
    for i in range(x, x + w):
        for j in range(y, y + h):
            t = (j - y) / h
            c = (int(70 - 35 * t + random.uniform(-8, 8)), int(74 - 36 * t + random.uniform(-8, 8)), int(90 - 40 * t + random.uniform(-8, 8)))
            if random.random() < 0.08: c = (110, 130, 175)
            p[i, j] = c + (255,)
    # 紫の筋
    for _ in range(max(1, w * h // 900)):
        cx = random.randint(x, x + w - 1); cy = y
        while cy < y + h:
            p[cx, cy] = (200, 140, 255, 255); g[cx, cy] = (200, 140, 255, 255)
            cy += 1; cx = max(x, min(x + w - 1, cx + random.choice((-1, 0, 0, 1))))
    for i in range(x, x + w):
        p[i, y] = (150, 155, 175, 255)
img.save('raiju_shard.png'); gl.save('raiju_shard_glowmask.png')
print('extra ok')
