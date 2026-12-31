"""冥糸の大太刀（強化奥義で刀身が伸びた姿）: Meshy の GLB → Forge OBJ
使い方: python odachi.py <ふつうの大太刀 GLB> <赤黒く光る大太刀 GLB> <出力先>
 - 鍔の位置は冥糸の刀と同じ（握る所が変わらない）。刀身は冥糸の約 1.55 倍
 - 赤黒い版は、刀身だけ「暗い所でも明るい」材質（emissive）にする
"""
import numpy as np, glb, io, os, sys
from PIL import Image
NORMAL, CRIMSON, OUT = sys.argv[1:4]
os.makedirs(OUT, exist_ok=True)
TSUBA = np.array([8.25, 10.2, 8.5])
BLADE_PX = 19.9 * 1.55   # 鍔 → 切っ先（冥糸は 19.9）

def load(f):
    js, b = glb.load(f); p = js['meshes'][0]['primitives'][0]
    pos = glb.acc(js, b, p['attributes']['POSITION']).astype(float)
    nrm = glb.acc(js, b, p['attributes']['NORMAL']).astype(float)
    uv = glb.acc(js, b, p['attributes']['TEXCOORD_0']).astype(float)
    tri = glb.acc(js, b, p['indices']).reshape(-1, 3).astype(int)
    # ノードの拡大・移動（Retexture した版に付いている）
    for nd in js.get('nodes', []):
        if 'scale' in nd: pos = pos * np.array(nd['scale'])
        if 'translation' in nd: pos = pos + np.array(nd['translation'])
    mat = js['materials'][0]['pbrMetallicRoughness']['baseColorTexture']['index']
    data, _ = glb.image(js, b, js['textures'][mat]['source'])
    return pos, nrm, uv, tri, Image.open(io.BytesIO(data))

def to_mc(v): return np.stack([-v[:, 2], -v[:, 0], v[:, 1]], 1)

def place(pos):
    wide = np.abs(pos[:, 2]) > 0.6 * np.abs(pos[:, 2]).max()
    tsuba_x, tip_x = (pos[wide, 0].min() + pos[wide, 0].max()) / 2, pos[:, 0].min()
    s = BLADE_PX / (tsuba_x - tip_x)
    hilt = (pos[:, 0] > pos[wide, 0].min() - 0.04) & (pos[:, 0] < pos[wide, 0].min() - 0.001) & ~wide
    axis = np.array([tsuba_x, (pos[hilt, 1].min() + pos[hilt, 1].max()) / 2, (pos[hilt, 2].min() + pos[hilt, 2].max()) / 2])
    P = to_mc((pos - axis) * s)
    # 太さ・幅は少し細く（そのままだと柄が冥糸の倍の太さになり、手に余る）
    P[:, 0] *= 0.72
    P[:, 2] *= 0.72
    # 柄は少し短く（鍔より下だけ縮める）
    low = P[:, 1] < -0.3
    P[low, 1] = -0.3 + (P[low, 1] + 0.3) * 0.75
    return P + TSUBA

def write(name, P, N, UV, T, tex_name, emissive_blade):
    blade = (P[T][:, :, 1].max(1) > TSUBA[1] + 1.3) & (P[T][:, :, 1].min(1) > TSUBA[1] - 0.25)
    L = [f'# {name}: 冥糸の大太刀（Meshy から変換）', f'mtllib {name}.mtl']
    for p in P / 16: L.append(f'v {p[0]:.5f} {p[1]:.5f} {p[2]:.5f}')
    for n in N:
        n = n / (np.linalg.norm(n) + 1e-9); L.append(f'vn {n[0]:.4f} {n[1]:.4f} {n[2]:.4f}')
    for t in UV: L.append(f'vt {t[0]:.5f} {1 - t[1]:.5f}')
    for grp, sel in (('blade', blade), ('rest', ~blade)):
        L.append(f'o {grp}'); L.append(f'usemtl {grp}')
        for a, b, c in T[sel] + 1: L.append(f'f {a}/{a}/{a} {b}/{b}/{b} {c}/{c}/{c}')
    open(f'{OUT}/{name}.obj', 'w').write('\n'.join(L) + '\n')
    ka = '\nKa 1.0 1.0 1.0' if emissive_blade else ''
    open(f'{OUT}/{name}.mtl', 'w').write(
        f'newmtl blade\nKd 1.0 1.0 1.0{ka}\nmap_Kd katanacraft:item/{tex_name}\n\n'
        f'newmtl rest\nKd 1.0 1.0 1.0\nmap_Kd katanacraft:item/{tex_name}\n')
    print(name, 'bbox', P.min(0).round(2), P.max(0).round(2), 'blade tris', blade.sum(), '/', len(T))

for src, name, emissive in ((NORMAL, 'meishi_odachi', False), (CRIMSON, 'meishi_odachi_crimson', True)):
    pos, nrm, uv, tri, tex = load(src)
    P = place(pos)
    write(name, P, to_mc(nrm), uv, tri, name, emissive)
    tex.convert('RGB').resize((512, 512), Image.BOX).save(f'{OUT}/{name}.png')
    np.savez(f'{OUT}/{name}.npz', P=P, UV=uv, T=tri)
