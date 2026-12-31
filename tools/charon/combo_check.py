import math
from PIL import Image, ImageDraw
import geo, render
render.use(geo.charon)
def pose(r, l, chest=-0.3, bodyY=0.0):
    p, o, h = {}, {}, {'boat'}
    ax, az, fx, ox, oz = r; lx, lz, lf = l
    p['arm_r'] = (ax, 0, az); p['forearm_r'] = (fx, 0, 0); p['oar'] = (ox, 0, oz)
    p['arm_l'] = (lx, 0, lz); p['forearm_l'] = (lf, 0, 0)
    p['chest'] = (chest, 0, 0); p['head'] = (0.17, 0, 0); p['body'] = (0, bodyY, 0)
    p['tail0'] = (0.55, 0, 0)
    return p, o, h
P = {
 'OVER (wind)': ((2.75, -0.35, 0.75, 0.9, 0.0), (2.75, 0.35, 0.75), 0.15),
 'SLAM': ((1.05, -0.25, 0.15, -1.45, 0.0), (1.05, 0.45, 0.15), -0.55),
 'SIDE R (wind)': ((1.35, 1.1, 0.4, -1.5, 0.0), (1.25, 0.55, 0.6), -0.3),
 'SIDE L (swing)': ((1.35, -0.55, 0.4, -1.5, 0.0), (1.3, -1.15, 0.5), -0.3),
 'THRUST': ((1.5, -0.2, 0.05, -1.55, 0.0), (1.45, 0.35, 0.15), -0.45),
}
shots = []
for name, (r, l, ch) in P.items():
    for yaw in (30, 110):
        im = render.render(*pose(r, l, ch), yaw, 8, W=300, H=440, scale=4.2, center=(0, 30, -6))
        ImageDraw.Draw(im).text((6, 6), name, fill=(255, 255, 255)); shots.append(im)
im = Image.new('RGB', (300 * 5, 880))
for i, s in enumerate(shots): im.paste(s, ((i // 2) * 300, (i % 2) * 440))
im.save('/tmp/charon/combo.png')
