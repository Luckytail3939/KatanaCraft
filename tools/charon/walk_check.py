"""歩きの確かめ（CharonGeoModel と同じ計算）→ /tmp/charon/walk.png"""
import math
from PIL import Image, ImageDraw
import geo, render
render.use(geo.charon)
LEG = 9.0
def lerp(k, a, b): return a + (b - a) * k
R_REST = (0.49, 0.14, 0.73, -1.08, -0.1); R_PULL = (-0.5, 0.35, 1.3, -0.6, -0.1)
def walk(ph, amt, t=0):
    gs, gc = math.sin(ph), math.cos(ph)
    p, o, h = {}, {}, {'boat', 'oar_edge'}
    sw = (0.3 + 0.32 * amt) * amt; bend = (0.55 + 0.75 * amt) * amt
    thR, thL = sw * gs, -sw * gs
    shR = -bend * max(0, gc) - 0.1 * amt; shL = -bend * max(0, -gc) - 0.1 * amt
    hR = LEG * math.cos(thR) + LEG * math.cos(thR + shR); hL = LEG * math.cos(thL) + LEG * math.cos(thL + shL)
    o['body'] = (0, -(2 * LEG - max(hR, hL)), 0)
    p['body'] = (0, 0.16 * gs * amt, 0.05 * gc * amt)
    p['leg_r'] = (thR, 0, 0); p['shin_r'] = (shR, 0, 0); p['foot_r'] = (-(thR + shR) * 0.85, 0, 0)
    p['leg_l'] = (thL, 0, 0); p['shin_l'] = (shL, 0, 0); p['foot_l'] = (-(thL + shL) * 0.85, 0, 0)
    p['skirt_r'] = (thR * 0.65 + 0.12 * amt, 0, 0.05 * amt); p['skirt_l'] = (thL * 0.65 + 0.12 * amt, 0, -0.05 * amt)
    chY = -0.26 * gs * amt
    p['chest'] = (-0.25 - 0.22 * amt, chY, 0); p['head'] = (0.17 + 0.12 * amt, -chY * 0.7, 0)
    ra = [0.2 - 0.15 * gs, 0.3, 0.6, -1.7, 0.05]
    r = [lerp(amt, a, b) for a, b in zip(R_REST, ra)]
    p['arm_r'] = (r[0], 0, r[1]); p['forearm_r'] = (r[2], 0, 0); p['oar'] = (r[3], 0, r[4])
    p['arm_l'] = (lerp(amt, 0.35, 0.35 + 0.6 * gs), 0, -0.18); p['forearm_l'] = (0.87 + 0.5 * amt * amt, 0, 0)
    p['cape0'] = (0.31 + 0.3 * amt + 0.12, 0, 0)
    p['tail0'] = (0.55, 0, 0)
    return p, o, h
shots = []
for amt, yaw in (((0.6, 95), (1.0, 95)) if __name__ == '__main__' else ()):
    for i in range(6):
        ph = i / 6 * 2 * math.pi
        im = render.render(*walk(ph, amt), yaw, 6, W=220, H=380, scale=4, center=(0, 26, 6))
        d = ImageDraw.Draw(im); d.line([(0, 380 * 0.62 + 26 * 4), (220, 380 * 0.62 + 26 * 4)], fill=(90, 90, 90))
        d.text((4, 4), f'amt{amt} ph{i}/6', fill=(255, 255, 255)); shots.append(im)
if __name__ == '__main__':
  im = Image.new('RGB', (220 * 6, 760))
  for i, s in enumerate(shots): im.paste(s, ((i % 6) * 220, (i // 6) * 380))
  im.save('/tmp/charon/walk.png')
