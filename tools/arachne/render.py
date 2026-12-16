"""プレビュー: GeckoLib と同じ変換（骨: pivot まわりに Z→Y→X、箱: 自分の pivot まわり）で、テクスチャ付きで描く"""
import math, sys
import numpy as np
from PIL import Image
import geo
from geo import bones, order, tile_pos, TILE

atlas = np.array(Image.open('/tmp/arachne.png').convert('RGBA'), np.float32)

def R(rx, ry, rz):
    cx, sx = math.cos(rx), math.sin(rx); cy, sy = math.cos(ry), math.sin(ry); cz, sz = math.cos(rz), math.sin(rz)
    Rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    Ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    Rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return Rz @ Ry @ Rx

SCALES = {}
def bone_mats(pose, offs):
    mats = {}
    for name in order:
        b = bones[name]
        p = np.array(b['pivot'], float)
        rot = pose.get(name, (0, 0, 0))
        off = np.array(offs.get(name, (0, 0, 0)), float)
        A = np.eye(4)
        A[:3, :3] = R(*rot) @ np.diag(SCALES.get(name, (1, 1, 1)))
        Tp = np.eye(4); Tp[:3, 3] = p + off
        Tm = np.eye(4); Tm[:3, 3] = -p
        local = Tp @ A @ Tm
        mats[name] = local if b['parent'] is None else mats[b['parent']] @ local
    return mats

def render(pose, offs, hidden, yaw_deg, pitch_deg, W=520, H=560, scale=6.5, center=(0, 20, 0)):
    mats = bone_mats(pose, offs)
    img = np.zeros((H, W, 3), np.float32) + np.array([40, 34, 52])
    zb = np.full((H, W), -1e9)
    V = R(math.radians(pitch_deg), math.radians(yaw_deg), 0)
    light = np.array([0.4, 0.8, -0.45]); light /= np.linalg.norm(light)
    def hid(n):
        while n:
            if n in hidden: return True
            n = bones[n]['parent']
        return False
    for name in order:
        if hid(name): continue
        M = mats[name]
        for ci, c in enumerate(bones[name]['cubes']):
            mn = np.array(c['mn']); s = np.array(c['size'])
            C = np.eye(4); C[:3, :3] = R(*c['rot'])
            Tp = np.eye(4); Tp[:3, 3] = c['pivot']; Tm = np.eye(4); Tm[:3, 3] = -np.array(c['pivot'])
            MM = M @ Tp @ C @ Tm
            corner = lambda a, b_, cc: (MM @ np.array([mn[0] + a * s[0], mn[1] + b_ * s[1], mn[2] + cc * s[2], 1]))[:3]
            faces = {'north': [(0, 1, 0), (1, 1, 0), (1, 0, 0), (0, 0, 0)], 'south': [(1, 1, 1), (0, 1, 1), (0, 0, 1), (1, 0, 1)],
                     'west': [(0, 1, 1), (0, 1, 0), (0, 0, 0), (0, 0, 1)], 'east': [(1, 1, 0), (1, 1, 1), (1, 0, 1), (1, 0, 0)],
                     'up': [(0, 1, 1), (1, 1, 1), (1, 1, 0), (0, 1, 0)], 'down': [(0, 0, 0), (1, 0, 0), (1, 0, 1), (0, 0, 1)]}
            for fn, idx in faces.items():
                P = np.array([corner(*k) for k in idx])
                nrm = np.cross(P[1] - P[0], P[3] - P[0])
                if np.linalg.norm(nrm) < 1e-9: continue
                nrm /= np.linalg.norm(nrm)
                shade = 0.45 + 0.55 * max(0, nrm @ light)
                mat = c['faces'].get(fn, c['mat'])
                tx, ty = tile_pos[mat]
                Q = (V @ (P - np.array(center)).T).T
                sx = W / 2 + Q[:, 0] * scale; sy = H * 0.62 - Q[:, 1] * scale; sz = -Q[:, 2]
                # 2つの三角形
                for tri, uvs in (((0, 1, 2), ((0, 0), (1, 0), (1, 1))), ((0, 2, 3), ((0, 0), (1, 1), (0, 1)))):
                    xs, ys, zs = sx[list(tri)], sy[list(tri)], sz[list(tri)]
                    x0, x1 = int(max(0, math.floor(xs.min()))), int(min(W - 1, math.ceil(xs.max())))
                    y0, y1 = int(max(0, math.floor(ys.min()))), int(min(H - 1, math.ceil(ys.max())))
                    if x0 > x1 or y0 > y1: continue
                    gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
                    d = (ys[1] - ys[2]) * (xs[0] - xs[2]) + (xs[2] - xs[1]) * (ys[0] - ys[2])
                    if abs(d) < 1e-9: continue
                    l0 = ((ys[1] - ys[2]) * (gx - xs[2]) + (xs[2] - xs[1]) * (gy - ys[2])) / d
                    l1 = ((ys[2] - ys[0]) * (gx - xs[2]) + (xs[0] - xs[2]) * (gy - ys[2])) / d
                    l2 = 1 - l0 - l1
                    m = (l0 >= -0.01) & (l1 >= -0.01) & (l2 >= -0.01)
                    z = l0 * zs[0] + l1 * zs[1] + l2 * zs[2]
                    sub = zb[y0:y1 + 1, x0:x1 + 1]
                    m &= z > sub
                    if not m.any(): continue
                    u = l0 * uvs[0][0] + l1 * uvs[1][0] + l2 * uvs[2][0]
                    v = l0 * uvs[0][1] + l1 * uvs[1][1] + l2 * uvs[2][1]
                    fw = {'north': s[0], 'south': s[0], 'east': s[2], 'west': s[2], 'up': s[0], 'down': s[0]}[fn]
                    fh = {'north': s[1], 'south': s[1], 'east': s[1], 'west': s[1], 'up': s[2], 'down': s[2]}[fn]
                    uw, uh = min(TILE - 1, fw * 2), min(TILE - 1, fh * 2)
                    if mat == 'face': uw, uh = 23, 23
                    if mat == 'spidereyes': uw, uh = 31, 19
                    if mat == 'rune': uw, uh = 63, 63
                    if fn == 'north':
                        sp = {'face_skin': (23, 23), 'iris': (17, 24), 'mouth_in': (27, 17), 'eye_white': (31, 29), 'eye2': (9.99, 14.99)}
                        if mat in sp: uw, uh = sp[mat]
                    tu = np.clip((tx + u * uw).astype(int), 0, 511); tv = np.clip((ty + v * uh).astype(int), 0, 511)
                    colr = atlas[tv, tu, :3] * shade
                    sub[m] = z[m]
                    img[y0:y1 + 1, x0:x1 + 1][m] = colr[m]
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
