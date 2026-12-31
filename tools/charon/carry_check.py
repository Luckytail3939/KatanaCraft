from PIL import Image, ImageDraw
import geo, render
from walk_check import walk
render.use(geo.charon)
shots = []
C = [(0.2, 0.3, 0.6, -1.7, 0.05), (0.2, 0.3, 0.6, -1.95, 0.05), (0.0, 0.35, 0.9, -1.8, 0.1), (0.35, 0.3, 0.5, -2.1, 0.1)]
for arm in C:
    p, o, h = walk(0.0, 0.8)
    p['arm_r'] = (arm[0], 0, arm[1]); p['forearm_r'] = (arm[2], 0, 0); p['oar'] = (arm[3], 0, arm[4])
    for yaw in (95, 30):
        im = render.render(p, o, h, yaw, 6, W=300, H=420, scale=3.4, center=(0, 26, 0))
        g = 420 * 0.62 + 26 * 3.4
        d = ImageDraw.Draw(im); d.line([(0, g), (300, g)], fill=(120, 120, 120)); d.text((4, 4), str(arm), fill=(255, 255, 255)); shots.append(im)
im = Image.new('RGB', (300 * 4, 840))
for i, s in enumerate(shots): im.paste(s, ((i // 2) * 300, (i % 2) * 420))
im.save('/tmp/charon/carry.png')
