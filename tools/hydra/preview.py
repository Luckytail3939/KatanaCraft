import sys, math
import numpy as np
from PIL import Image
import geo, render, rig

def pose_all(t=0.0, heads=9, look=np.array([0, 2.0, -25.0]), fin_ph=0.0):
    pose, offs, hidden = {}, {}, set()
    render.SCALES.clear()
    for k in range(rig.SLOTS):
        if k >= heads:
            for i in range(rig.SEGS): hidden.add(f'neck_{k}_{i}')
            hidden.add(f'head_{k}')
            continue
        base = rig.neck_base(k)
        head = rig.rest_head(k, t)
        hdir = rig.norm(look - head)
        pts = rig.neck_points(base, head, hdir)
        for i in range(rig.SEGS):
            a, b = pts[i], pts[i + 1]
            mid = (a + b) / 2
            rx, ry = rig.orient(b - a)
            n = f'neck_{k}_{i}'
            pose[n] = (rx, ry, 0)
            offs[n] = tuple(mid * 16)
            render.SCALES[n] = (1, 1, np.linalg.norm(b - a) * 16 * 1.3 / geo.SEG_LEN)
        rx, ry = rig.orient(hdir)
        pose[f'head_{k}'] = (rx, ry, 0)
        offs[f'head_{k}'] = tuple(head * 16)
        pose[f'jaw_{k}'] = (-0.25 if k % 3 == 0 else -0.05, 0, 0)
    # 尾
    prev = np.array([0, 1.17, 7.6])
    d = np.array([0, 0, 1.0])
    L = geo.TAIL_LEN / 16
    pts = [prev]
    for i in range(rig.TAIL):
        sway = math.sin(t * 0.08 - i * 0.45) * (0.05 + i * 0.022)
        d = rig.norm(np.array([sway, -0.02 + math.sin(t * 0.05 - i * 0.3) * 0.03, 1.0]))
        nxt = pts[-1] + d * L
        pts.append(nxt)
    for i in range(rig.TAIL):
        a, b = pts[i], pts[i + 1]
        n = f'tail_{i}'
        rx, ry = rig.orient(a - b)   # 尾の節の -Z は胴の方
        pose[n] = (rx, ry, 0); offs[n] = tuple((a + b) / 2 * 16)
    # ひれ
    s = math.sin(fin_ph)
    pose['fin_fr'] = (0, 0.25 * s, -0.12 + 0.18 * s); pose['fin_fl'] = (0, -0.25 * s, 0.12 - 0.18 * s)
    pose['fin_br'] = (0, -0.2 * s, -0.1); pose['fin_bl'] = (0, 0.2 * s, 0.1)
    return pose, offs, hidden

shots = [(pose_all(0, 9), 35, 18, 1.4, (0, 120, 60)), (pose_all(3, 9), 160, 8, 1.4, (0, 110, 60)), (pose_all(1, 15), 0, 70, 1.0, (0, 60, 100)), (pose_all(2, 9), 90, 2, 1.3, (0, 110, 60))]
ims = []
for (p, o, h), yaw, pitch, sc, c in shots:
    ims.append(render.render(p, o, h, yaw, pitch, W=700, H=520, scale=sc, center=c))
W = Image.new('RGB', (1400, 1040))
for i, im in enumerate(ims): W.paste(im, ((i % 2) * 700, (i // 2) * 520))
W.save(sys.argv[1])
