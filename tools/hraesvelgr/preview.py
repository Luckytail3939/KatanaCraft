import sys
from PIL import Image
import geo, pose, render
shots = [('fly', pose.fly(1.2), 30, 25), ('fly_top', pose.fly(0.0), 0, 80), ('perch', pose.perch(), 55, 8), ('perch_f', pose.perch(), 160, 5),
         ('breath', pose.breath(1.0), 70, 5), ('dive', pose.dive(), 90, 0), ('drink', pose.drink(), 90, 0), ('carry', pose.carry(0.5), 30, 5)]
ims = []
for name, (p, o), yaw, pitch in shots:
    im = render.render(p, o, set(), yaw, pitch, W=520, H=440, scale=2.6, center=(0, 24, 0))
    ims.append(im)
W = Image.new('RGB', (520 * 4, 440 * 2))
for i, im in enumerate(ims): W.paste(im, ((i % 4) * 520, (i // 4) * 440))
W.save(sys.argv[1])
