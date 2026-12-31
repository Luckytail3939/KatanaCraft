"""GLB/OBJ メッシュの簡易プレビュー（テクスチャ付き・Zバッファ）"""
import numpy as np
from PIL import Image
def rot(yaw, pitch, roll=0):
    cy, sy, cp, sp = np.cos(yaw), np.sin(yaw), np.cos(pitch), np.sin(pitch)
    Ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]); Rx = np.array([[1, 0, 0], [0, cp, -sp], [0, sp, cp]])
    cr, sr = np.cos(roll), np.sin(roll); Rz = np.array([[cr, -sr, 0], [sr, cr, 0], [0, 0, 1]])
    return Rx @ Ry @ Rz
def render(pos, uv, tri, tex, R, W=900, H=300, pad=0.05, light=(0.3, 0.6, 0.75), bg=(28, 30, 36), fit=None):
    tex = np.asarray(tex.convert('RGB'), np.float32); th, tw = tex.shape[:2]
    P = pos @ R.T
    if fit is None:
        lo, hi = P.min(0), P.max(0); c = (lo + hi) / 2; s = min(W * (1 - 2 * pad) / (hi[0] - lo[0] + 1e-9), H * (1 - 2 * pad) / (hi[1] - lo[1] + 1e-9))
    else: c, s = fit
    X = (P[:, 0] - c[0]) * s + W / 2; Y = H / 2 - (P[:, 1] - c[1]) * s; Z = P[:, 2]
    img = np.zeros((H, W, 3), np.float32); img[:] = bg; zb = np.full((H, W), -1e9)
    L = np.array(light); L = L / np.linalg.norm(L)
    for t in tri:
        a, b, cc = t
        xs, ys = X[t], Y[t]
        x0, x1 = int(max(0, np.floor(xs.min()))), int(min(W - 1, np.ceil(xs.max())))
        y0, y1 = int(max(0, np.floor(ys.min()))), int(min(H - 1, np.ceil(ys.max())))
        if x1 < x0 or y1 < y0: continue
        n = np.cross(P[b] - P[a], P[cc] - P[a]); nl = np.linalg.norm(n)
        if nl < 1e-12: continue
        n /= nl
        sh = 0.35 + 0.65 * abs(n @ L)
        gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
        d = (ys[1] - ys[2]) * (xs[0] - xs[2]) + (xs[2] - xs[1]) * (ys[0] - ys[2])
        if abs(d) < 1e-9: continue
        w0 = ((ys[1] - ys[2]) * (gx - xs[2]) + (xs[2] - xs[1]) * (gy - ys[2])) / d
        w1 = ((ys[2] - ys[0]) * (gx - xs[2]) + (xs[0] - xs[2]) * (gy - ys[2])) / d
        w2 = 1 - w0 - w1
        m = (w0 >= -1e-4) & (w1 >= -1e-4) & (w2 >= -1e-4)
        if not m.any(): continue
        z = w0 * Z[a] + w1 * Z[b] + w2 * Z[cc]
        sub = zb[y0:y1 + 1, x0:x1 + 1]; m &= z > sub
        if not m.any(): continue
        u = w0 * uv[a, 0] + w1 * uv[b, 0] + w2 * uv[cc, 0]; v = w0 * uv[a, 1] + w1 * uv[b, 1] + w2 * uv[cc, 1]
        tx = np.clip((u % 1) * tw, 0, tw - 1).astype(int); ty = np.clip((v % 1) * th, 0, th - 1).astype(int)
        col = tex[ty, tx] * sh
        sub[m] = z[m]
        img[y0:y1 + 1, x0:x1 + 1][m] = col[m]
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
