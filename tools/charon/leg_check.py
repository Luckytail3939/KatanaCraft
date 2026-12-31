"""しゃがみ（脚の曲げ・裾）の確かめ → /tmp/charon/legs.png（CharonGeoModel と同じ値）"""
import math
from PIL import Image, ImageDraw
import geo, render
render.use(geo.charon)
L1, CMAX = 9.0, 9.0
def crouch(c, chest=-0.25, arm=(0.49, 0.14, 0.73, -1.08, -0.1)):
    p, o, h, sc = {}, {}, {'boat', 'oar_edge', 'tail0'}, {}
    d = CMAX * c
    a = math.acos(max(-1, min(1, (2 * L1 - d) / (2 * L1))))
    o['body'] = (0, -d, 0)
    for s, sp in (('r', 0.12), ('l', -0.12)):
        p[f'leg_{s}'] = (a, 0, sp * c); p[f'shin_{s}'] = (-2 * a, 0, 0); p[f'foot_{s}'] = (a, 0, -sp * c)
    p['skirt'] = (0.25 * c, 0, 0)
    ax, az, fx, ox, oz = arm
    p['arm_r'] = (ax, 0, az); p['forearm_r'] = (fx, 0, 0); p['oar'] = (ox, 0, oz)
    p['arm_l'] = (0.35, 0, -0.17); p['forearm_l'] = (0.87, 0, 0)
    p['chest'] = (chest, 0, 0); p['head'] = (0.17, 0, 0)
    return p, o, h, {'skirt': (1 + 0.2 * c, 1 - 0.66 * c, 1 + 0.3 * c)}
shots = []
R_PULL = (-0.5, 0.35, 1.3, -0.6, -0.1)
for name, pp, yaw in [('stand', crouch(0), 95), ('c0.5', crouch(0.5, -0.5, R_PULL), 95), ('c1 side', crouch(1, -0.85, R_PULL), 95), ('c1 front', crouch(1, -0.85, R_PULL), 25)]:
    p, o, h, sc = pp
    render.SCALES = sc
    im = render.render(p, o, h, yaw, 8, W=330, H=440, scale=5, center=(0, 20, 0))
    ImageDraw.Draw(im).text((6, 6), name, fill=(255, 255, 255)); shots.append(im)
im = Image.new('RGB', (330 * 4, 440))
for i, s in enumerate(shots): im.paste(s, (i * 330, 0))
im.save('/tmp/charon/legs.png')
