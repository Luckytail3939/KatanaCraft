import numpy as np, view, sys
NAME = sys.argv[1]; OUT = sys.argv[2] if len(sys.argv) > 2 else 'out_' + NAME
from PIL import Image
d = np.load(f'{OUT}/mc.npz')
tex_sw = Image.open(f'{OUT}/{NAME}_sword_obj.png'); tex_sa = Image.open(f'{OUT}/{NAME}_saya_obj.png')
def side(P):   # 横から（峰が右 +Z, 上が +Y）→ 画面: x = -Y? 横長に: x = Y, y = Z
    return np.stack([P[:, 1], P[:, 2], P[:, 0]], 1)
fit = (np.array([17.5, 8.3, 0]), 34)
W, H = 1100, 220
imgs = []
a = view.render(side(d['P_sw']), d['suv'], d['st'], tex_sw, np.eye(3), W, H, fit=fit)
b = view.render(side(d['P_sa']), d['yuv'], d['yt'], tex_sa, np.eye(3), W, H, fit=fit)
# 重ね: 刀身（線）を鞘の上に描く
ov = Image.blend(a, b, 0.5)
for im in (a, b, ov): imgs.append(im)
# 旧モデル（紫電）の外形を線で
import json
from PIL import ImageDraw
els = json.load(open('/mnt/user-data/outputs/KatanaCraft/src/main/resources/assets/katanacraft/models/item/shiden_sheathed_3d.json'))['elements']
dr = ImageDraw.Draw(ov)
for e in els:
    (x0, y0, z0), (x1, y1, z1) = e['from'], e['to']
    X0 = (y0 - fit[0][0]) * fit[1] + W / 2; X1 = (y1 - fit[0][0]) * fit[1] + W / 2
    Y0 = H / 2 - (z0 - fit[0][1]) * fit[1]; Y1 = H / 2 - (z1 - fit[0][1]) * fit[1]
    dr.rectangle([X0, min(Y0, Y1), X1, max(Y0, Y1)], outline=(255, 200, 60))
im = Image.new('RGB', (W, H * 3))
for i, x in enumerate(imgs): im.paste(x, (0, i * H))
im.save(f'{OUT}/check.png')
