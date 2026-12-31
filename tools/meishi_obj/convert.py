"""Meshy の GLB（冥糸の刀・鞘）→ Forge OBJ（紫電の 3D モデルと同じ位置・大きさ）"""
import numpy as np, glb, os, sys
from PIL import Image
import io
# 使い方: python convert.py <刀の名前（meishi など）> <刀の GLB> <鞘の GLB> <出力先>
NAME, SWORD, SAYA = sys.argv[1], sys.argv[2], sys.argv[3]
OUT = sys.argv[4] if len(sys.argv) > 4 else 'out_' + NAME
os.makedirs(OUT, exist_ok=True)
def load(f):
    js, b = glb.load(f); p = js['meshes'][0]['primitives'][0]
    pos = glb.acc(js, b, p['attributes']['POSITION']).astype(float)
    nrm = glb.acc(js, b, p['attributes']['NORMAL']).astype(float)
    uv = glb.acc(js, b, p['attributes']['TEXCOORD_0']).astype(float)
    tri = glb.acc(js, b, p['indices']).reshape(-1, 3).astype(int)
    data, _ = glb.image(js, b, js['textures'][js['materials'][0]['pbrMetallicRoughness']['baseColorTexture']['index']]['source'])
    return pos, nrm, uv, tri, Image.open(io.BytesIO(data))
# GLB: +X = 柄（鞘は口）, -X = 切っ先, +Y = 峰, Z = 厚み
# MC : 柄が下（-Y）、切っ先が上（+Y）、峰が +Z、厚みが X  →  MC = (-z, -x, y)
def to_mc(v): return np.stack([-v[:, 2], -v[:, 0], v[:, 1]], 1)
# 紫電: 鍔の中心 (8.25, 10.2, 8.5)、切っ先 y=30.1、鞘は 10.3 → 30.2
TSUBA = np.array([8.25, 10.2, 8.5])
# ---- 刀
sp, sn, suv, st, stex = load(SWORD)
# 鍔: いちばん幅（Z）の広い所
wide = np.abs(sp[:, 2]) > 0.6 * np.abs(sp[:, 2]).max()
TSUBA_X, TIP_X = (sp[wide, 0].min() + sp[wide, 0].max()) / 2, sp[:, 0].min()
s_sw = (30.1 - 10.2) / (TSUBA_X - TIP_X)
hilt = (sp[:, 0] > sp[wide, 0].min() - 0.04) & (sp[:, 0] < sp[wide, 0].min() - 0.001) & ~wide   # 鎺（はばき）の中心を刀の軸に
axis_sw = np.array([TSUBA_X, (sp[hilt, 1].min() + sp[hilt, 1].max()) / 2, (sp[hilt, 2].min() + sp[hilt, 2].max()) / 2])
P_sw = to_mc((sp - axis_sw) * s_sw) + TSUBA
N_sw = to_mc(sn)
# ---- 鞘
yp, yn, yuv, yt, ytex = load(SAYA)
MOUTH_X = yp[:, 0].max(); END_X = yp[:, 0].min()
s_sa = (30.2 - 10.3) / (MOUTH_X - END_X)
mouth = yp[:, 0] > MOUTH_X - 0.02
axis_sa = np.array([MOUTH_X, (yp[mouth, 1].min() + yp[mouth, 1].max()) / 2, (yp[mouth, 2].min() + yp[mouth, 2].max()) / 2])
P_sa = to_mc((yp - axis_sa) * s_sa) + np.array([TSUBA[0], 10.3, TSUBA[2]])
N_sa = to_mc(yn)
print('sword scale', s_sw, 'bbox', P_sw.min(0).round(2), P_sw.max(0).round(2))
print('saya  scale', s_sa, 'bbox', P_sa.min(0).round(2), P_sa.max(0).round(2))
np.savez(f'{OUT}/mc.npz', P_sw=P_sw, N_sw=N_sw, suv=suv, st=st, P_sa=P_sa, N_sa=N_sa, yuv=yuv, yt=yt)

def write(name, parts):
    """parts: [(mtl, P(mc px), N, uv, tri)]"""
    L = [f'# {name}: 冥糸（Meshy から変換）', f'mtllib {name}.mtl']
    vo = 0
    for mtl, P, N, UV, T in parts:
        L.append(f'o {mtl}')
        for p in P / 16.0: L.append(f'v {p[0]:.5f} {p[1]:.5f} {p[2]:.5f}')
        for n in N:
            n = n / (np.linalg.norm(n) + 1e-9); L.append(f'vn {n[0]:.4f} {n[1]:.4f} {n[2]:.4f}')
        for t in UV: L.append(f'vt {t[0]:.5f} {1 - t[1]:.5f}')
        L.append(f'usemtl {mtl}')
        for a, b, c in T + vo + 1: L.append(f'f {a}/{a}/{a} {b}/{b}/{b} {c}/{c}/{c}')
        vo += len(P)
    open(f'{OUT}/{name}.obj', 'w').write('\n'.join(L) + '\n')
    mt = []
    for mtl, *_ in parts:
        mt += [f'newmtl {mtl}', 'Kd 1.0 1.0 1.0', f'map_Kd katanacraft:item/{mtl}', '']
    open(f'{OUT}/{name}.mtl', 'w').write('\n'.join(mt))

def keep(P, T, pred):
    m = pred(P[T]).any(1) if False else pred(P[T]).all(1)
    return T[m]
SW, SA = f'{NAME}_sword_obj', f'{NAME}_saya_obj'
write(f'{NAME}_drawn', [(SW, P_sw, N_sw, suv, st)])
write(f'{NAME}_sheath', [(SA, P_sa, N_sa, yuv, yt)])
# 納刀: 鞘＋刀の鎺より下（刀身は鞘の中なので省く）
low = keep(P_sw, st, lambda q: q[..., 1] < 11.2)
write(f'{NAME}_sheathed', [(SW, P_sw, N_sw, suv, low), (SA, P_sa, N_sa, yuv, yt)])
for im, dst in [(stex, SW + '.png'), (ytex, SA + '.png')]:
    im = im.convert('RGB')
    TEX = 512   # ゲーム内の解像度
    if im.size != (TEX, TEX): im = im.resize((TEX, TEX), Image.BOX)
    im.save(f'{OUT}/{dst}')
