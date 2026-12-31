"""プレビュー: python3 preview.py → /tmp/charon/preview.png（構えの値は CharonGeoModel と同じ）"""
import math
from PIL import Image, ImageDraw
import geo, render
R = math.radians
ARMS = {'R_REST': (0.49, 0.14, 0.73, -1.08, -0.1), 'R_RAISE': (2.8, 0.25, 0.2, -0.6, -0.1), 'R_FWD': (1.45, 0.05, 0.1, -1.55, 0),
        'R_PALM': (1.55, -0.05, 0.0, -1.55, 0.0), 'R_UP': (2.6, 0.5, 0.3, -1.2, 0), 'R_OUT': (1.3, 1.35, 0.25, -1.5, 0)}
L = {'L_REST': (0.35, -0.17, 0.87), 'L_UP': (2.6, -0.5, 0.3), 'L_OUT': (0.5, -1.3, 0.3)}

def pose(r, l, phase=1, chest=-0.25):
    p, o, h = {}, {}, set()
    ax, az, fx, ox, oz = ARMS[r]
    p['arm_r'] = (ax, 0, az); p['forearm_r'] = (fx, 0, 0); p['oar'] = (ox, 0, oz)
    lx, lz, lf = L[l]
    p['arm_l'] = (lx, 0, lz); p['forearm_l'] = (lf, 0, 0)
    p['chest'] = (chest, 0, 0); p['head'] = (0.17, 0, 0)
    p['cape0'] = (0.31 - chest * 0.5, 0, 0); p['cape1'] = (0.1, 0, 0)
    if phase == 1:
        o['body'] = (0, 3.2, 0); h |= {'tail0', 'oar_edge'}
    else:
        h.add('boat'); p['tail0'] = (0.55, 0, 0)
        for k in range(1, geo.TAIL_N): p[f'tail{k}'] = (-0.06, 0.12 * math.sin(k * 0.55), 0)
    return p, o, h

shots = []
def shot(name, pp, yaw=30, pitch=8, center=(0, 28, 0), scale=4.6, w=330):
    im = render.render(*pp, yaw, pitch, W=w, H=460, scale=scale, center=center)
    ImageDraw.Draw(im).text((6, 6), name, fill=(255, 255, 255)); shots.append(im)
render.use(geo.charon)
shot('phase1', pose('R_REST', 'L_REST'))
shot('phase1 side', pose('R_REST', 'L_REST'), yaw=95)
shot('palm thrust', pose('R_PALM', 'L_REST', chest=-0.35))
shot('palms barrage', pose('R_UP', 'L_UP', chest=-0.5))
shot('phase2', pose('R_REST', 'L_REST', 2), yaw=-40, center=(0, 26, 12), scale=4.2)
shot('phase2 back', pose('R_OUT', 'L_OUT', 2, chest=-0.45), yaw=200, center=(0, 26, 10), scale=4.2)
render.use(geo.palm)
shot('palm', ({}, {}, set()), yaw=20, pitch=5, center=(0, 10, 4), scale=14)
render.use(geo.big)
shot('big skull', ({}, {}, set()), yaw=25, pitch=10, center=(0, 26, 0), scale=4)
im = Image.new('RGB', (330 * 4, 920))
for i, s in enumerate(shots): im.paste(s, ((i % 4) * 330, (i // 4) * 460))
im.save('/tmp/charon/preview.png')
