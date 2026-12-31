"""Java（CharonGeoModel）の構えの値で描いて確かめる → /tmp/charon/poses.png"""
import math
from PIL import Image, ImageDraw
import geo, render
render.use(geo.charon)
ARMS = {'R_REST': (0.49, 0.14, 0.73, -1.08, -0.1), 'R_RAISE': (2.8, 0.25, 0.2, -0.6, -0.1), 'R_SLAM': (0.9, 0.2, 0.3, -0.6, -0.05),
        'R_FWD': (1.45, 0.05, 0.1, -1.55, 0), 'R_OUT': (1.3, 1.35, 0.25, -1.5, 0), 'R_ACROSS': (1.3, -0.5, 0.25, -1.5, 0), 'R_SPREAD': (0.6, 1.2, 0.3, -1.0, -0.1)}
L = {'L_REST': (0.35, -0.17, 0.87), 'L_FWD': (1.4, -0.1, 0.2), 'L_OUT': (0.5, -1.3, 0.3)}
def pose(r, l, phase=1, chest=-0.25, body_y=0.0, extra=None):
    p, o, h = {}, {}, set()
    ax, az, fx, ox, oz = ARMS[r]
    p['arm_r'] = (ax, 0, az); p['forearm_r'] = (fx, 0, 0); p['oar'] = (ox, 0, oz)
    lx, lz, lf = L[l]
    p['arm_l'] = (lx, 0, lz); p['forearm_l'] = (lf, 0, 0)
    p['chest'] = (chest, 0, 0); p['head'] = (0.17, 0, 0)
    p['cape0'] = (0.31 - chest * 0.5, 0, 0); p['cape1'] = (0.1, 0, 0)
    h |= {f'ghand{i}' for i in range(4)}
    if phase == 1:
        o['body'] = (0, 3.2, 0); h |= {'tail0', 'oar_edge'}
    else:
        h.add('boat'); p['tail0'] = (0.55, 0, 0)
        for k in range(1, 14): p[f'tail{k}'] = (-0.06, 0.12 * math.sin(k * 0.55), 0)
    p['body'] = (0, body_y, 0)
    if extra: extra(p, o, h)
    return p, o, h
shots = []
def shot(name, pp, yaw=30, pitch=8, center=(0, 26, 0), scale=4.6):
    im = render.render(*pp, yaw, pitch, W=330, H=440, scale=scale, center=center)
    ImageDraw.Draw(im).text((6, 6), name, fill=(255, 255, 255)); shots.append(im)
shot('rest p1', pose('R_REST', 'L_REST'))
shot('summon raise', pose('R_RAISE', 'L_OUT'))
shot('beam', pose('R_FWD', 'L_FWD', chest=-0.45))
shot('combo out', pose('R_OUT', 'L_OUT', 2, chest=-0.45, body_y=0.6))
shot('combo across', pose('R_ACROSS', 'L_OUT', 2, chest=-0.45, body_y=-0.6))
def hands(p, o, h):
    # 前方 6 ブロック・地面から 1 ブロックの点を狙う（体の空間で: 前 = -Z）
    tgt = (0, 16, -96)
    for i, pv in enumerate([(-3.5, 32, 5.5), (3.5, 32, 5.5), (-4.5, 27, 5.5), (4.5, 27, 5.5)]):
        h.discard(f'ghand{i}')
        d = [tgt[0] - pv[0], tgt[1] - pv[1] - 3.2, tgt[2] - pv[2]]
        dl = math.sqrt(sum(x * x for x in d))
        p[f'ghand{i}'] = (math.acos(d[1] / dl), math.atan2(d[0], d[2]), 0)
        ln = dl - 6
        render.SCALES[f'ghand{i}_arm'] = (1, (ln - 2) / 24, 1)
        o[f'ghand{i}_hand'] = (0, ln - 2 - 24, 0)
shot('hands strike', pose('R_SPREAD', 'L_OUT', extra=hands), yaw=60, center=(0, 22, -30), scale=2.6)
render.SCALES.clear()
def wallp(p, o, h):
    d = [40, 60, -50]
    dl = math.sqrt(sum(x * x for x in d))
    p['tail0'] = (-math.asin(d[1] / dl), math.atan2(d[0], d[2]), 0)
    for k in range(1, 14): p[f'tail{k}'] = (0, 0, 0)
    render.SCALES['tail0'] = (1, 1, dl / (14 * 6.5 + 9))
shot('tail to wall', pose('R_OUT', 'L_OUT', 2, chest=-0.6, extra=wallp), yaw=70, center=(0, 40, -10), scale=2.8)
render.SCALES.clear()
def stab(p, o, h):
    p['tail0'] = (1.25, 0, 0)
    for k in range(1, 14): p[f'tail{k}'] = (0.05, 0, 0)
    render.SCALES['tail0'] = (1, 1, 1.6)
shot('tail stab', pose('R_SLAM', 'L_REST', 2, chest=-0.6, extra=stab), yaw=80, center=(0, 14, 10), scale=3.2)
render.SCALES.clear()
W = 330 * 4
im = Image.new('RGB', (W, 880))
for i, s in enumerate(shots): im.paste(s, ((i % 4) * 330, (i // 4) * 440))
im.save('/tmp/charon/poses.png')
