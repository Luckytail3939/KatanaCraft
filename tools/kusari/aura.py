"""鎖蛇がまとう紫の毒の気の模様 textures/entity/kusari_aura.png（128×32）。
横 = 鞭に沿って（端がつながる）、縦 = 上が芯・下が外。色は KusariAura が付けるので、ほぼ白黒。加算で描くので黒は見えない。"""
import os
import numpy as np
from PIL import Image
W, H = 128, 32
rng = np.random.default_rng(7)
def noise(cx, cy, stretch=1.):
    """横だけ端がつながる、なめらかな雑音 0〜1"""
    g = rng.random((cy + 2, cx)); y = np.linspace(0, cy, H)[:, None] * stretch % cy; x = np.arange(W)[None] / W * cx
    y0 = y.astype(int); x0 = x.astype(int); fy = y - y0; fx = x - x0; fy = fy * fy * (3 - 2 * fy); fx = fx * fx * (3 - 2 * fx); x1 = (x0 + 1) % cx
    return (g[y0, x0] * (1 - fx) + g[y0, x1] * fx) * (1 - fy) + (g[y0 + 1, x0] * (1 - fx) + g[y0 + 1, x1] * fx) * fy
v = np.linspace(0, 1, H)[:, None]
tongue = .55 * noise(9, 1) + .30 * noise(19, 2) + .15 * noise(41, 4)          # 炎の舌の高さ
tongue = (tongue - tongue.min()) / (tongue.max() - tongue.min())
hgt = .22 + .78 * tongue ** 1.3
body = np.clip(1 - v / hgt, 0, 1) ** 1.35
wisp = np.clip(noise(23, 6) * 1.7 - .55, 0, 1) * np.clip(1 - v, 0, 1) ** 2 * .35  # 舌の間の、うすい煙
a = np.clip(body * (.62 + .38 * noise(31, 5)) + wisp, 0, 1); a[-2:] = 0; a[-3] *= .4
a = a * (.30 + .70 * np.clip((v - .06) / .26, 0, 1))                             # 芯は暗く: 刃そのものが見えるように、ふちの方で光る
rgb = np.stack([a * .95, a * .86, a], -1).clip(0, 1)
out = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/assets/katanacraft/textures/entity/kusari_aura.png')
Image.fromarray((np.dstack([rgb, np.ones((H, W, 1))]) * 255).round().astype('uint8'), 'RGBA').save(out)
