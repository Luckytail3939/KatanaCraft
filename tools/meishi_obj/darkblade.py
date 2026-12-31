"""神格の技「禍津大蜘蛛」: 刀身が黒く怪しく光る版（3段階）の OBJ とテクスチャを作る
使い方: python darkblade.py <刀の名前> <mc.npz のある変換出力> <刀のテクスチャ png> <出力先>"""
import sys, numpy as np, json
from PIL import Image, ImageDraw, ImageFilter
NAME, SRC, TEXP, OUT = sys.argv[1:5]
d = np.load(f'{SRC}/mc.npz')
P, N, UV, T = d['P_sw'], d['N_sw'], d['suv'], d['st']
tex = Image.open(TEXP).convert('RGB'); S = tex.size[0]
blade = (P[T][:, :, 1].max(1) > 11.5) & (P[T][:, :, 1].min(1) > 9.95)   # 刀身（鍔より先へ伸びる三角形）
# 刀身の UV の所だけ塗り替える
mask = Image.new('L', (S, S), 0); md = ImageDraw.Draw(mask)
for tri in T[blade]:
    md.polygon([(UV[i, 0] * S, UV[i, 1] * S) for i in tri], fill=255)
mask = mask.filter(ImageFilter.MaxFilter(5))
m = np.asarray(mask, np.float32)[..., None] / 255
src = np.asarray(tex, np.float32)
lum = src.mean(2, keepdims=True) / 255
yy, xx = np.mgrid[0:S, 0:S] / S
rng = np.random.default_rng(7)
# 紫の筋（脈打つ模様）
vein = np.zeros((S, S), np.float32)
for k in range(9):
    fx, fy, ph = rng.uniform(6, 22), rng.uniform(6, 22), rng.uniform(0, 6.3)
    v = np.abs(np.sin(xx * fx * 6.28 + np.sin(yy * fy * 3.1 + ph) * 2.2 + ph))
    vein = np.maximum(vein, np.clip(1 - v / 0.06, 0, 1) * rng.uniform(0.5, 1))
vein = vein[..., None]
dark = lum * np.array([22, 8, 34]) + vein * np.array([170, 70, 255])
for lv, a in ((1, 0.45), (2, 0.75), (3, 1.0)):
    out = src * (1 - m * a) + np.clip(dark, 0, 255) * (m * a)
    Image.fromarray(out.clip(0, 255).astype(np.uint8)).save(f'{OUT}/{NAME}_sword_dark{lv}.png')
    # OBJ: 刀身は光る材質（暗い版）、ほかは元の材質
    L = [f'# {NAME}: 禍津大蜘蛛で刀身が黒く光る（段階 {lv}）', f'mtllib {NAME}_drawn_dark{lv}.mtl']
    for p in P / 16: L.append(f'v {p[0]:.5f} {p[1]:.5f} {p[2]:.5f}')
    for n in N:
        n = n / (np.linalg.norm(n) + 1e-9); L.append(f'vn {n[0]:.4f} {n[1]:.4f} {n[2]:.4f}')
    for t in UV: L.append(f'vt {t[0]:.5f} {1 - t[1]:.5f}')
    for grp, sel in (('blade', blade), ('rest', ~blade)):
        L.append(f'o {grp}'); L.append(f'usemtl {grp}')
        for a_, b_, c_ in T[sel] + 1: L.append(f'f {a_}/{a_}/{a_} {b_}/{b_}/{b_} {c_}/{c_}/{c_}')
    open(f'{OUT}/{NAME}_drawn_dark{lv}.obj', 'w').write('\n'.join(L) + '\n')
    ka = {1: 0.55, 2: 0.8, 3: 1.0}[lv]
    open(f'{OUT}/{NAME}_drawn_dark{lv}.mtl', 'w').write(
        f'newmtl blade\nKd 1.0 1.0 1.0\nKa {ka} {ka} {ka}\nmap_Kd katanacraft:item/{NAME}_sword_dark{lv}\n\n'
        f'newmtl rest\nKd 1.0 1.0 1.0\nmap_Kd katanacraft:item/{NAME}_sword_obj\n')
print(NAME, 'blade tris', blade.sum(), '/', len(T))
