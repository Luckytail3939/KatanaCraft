# ストラクチャーのかんたんな見取り図（上から・横から・斜めから）
import sys, os, gzip
sys.path.insert(0, os.path.dirname(__file__))
from nbt import *
import numpy as np
from PIL import Image, ImageDraw

COL = {'stone': (125, 125, 125), 'andesite': (136, 136, 138), 'cobblestone': (110, 110, 110), 'diorite': (190, 190, 192),
       'tuff': (108, 109, 102), 'stone_bricks': (122, 121, 122), 'cracked_stone_bricks': (112, 110, 110), 'gray_stained_glass': (76, 76, 76),
       'water': (60, 80, 200), 'oak_planks': (160, 130, 80), 'spruce_planks': (110, 80, 50), 'dark_oak_planks': (66, 43, 20),
       'stripped_dark_oak_log': (96, 76, 50), 'dark_oak_log': (60, 46, 28), 'dark_oak_fence': (66, 43, 20), 'polished_deepslate': (72, 72, 74),
       'mossy_stone_bricks': (100, 120, 90), 'polished_blackstone_wall': (54, 49, 57), 'polished_blackstone_button': (54, 49, 57),
       'chain': (60, 65, 75), 'soul_lantern': (110, 220, 230), 'ladder': (125, 95, 55)}
def col(name):
    n = name.split(':')[1]
    for k, v in COL.items():
        if n == k: return v
    h = hash(n) & 0xFFFFFF
    return ((h >> 16) & 255, (h >> 8) & 255, h & 255)

def load(path):
    t = read(gzip.open(path).read())
    s = plain(t)
    W, H, D = s['size']
    pal = [p['Name'] for p in s['palette']]
    vox = np.zeros((W, H, D), np.int32) - 1
    for b in s['blocks']:
        x, y, z = b['pos']
        vox[x, y, z] = b['state']
    return vox, pal

def views(vox, pal, out, scale=6):
    W, H, D = vox.shape
    cols = np.array([col(n) for n in pal] + [(0, 0, 0)], np.float32)
    def proj(axis_order, flip):
        pass
    # 上から（いちばん上のブロック、高さで明るさ）
    top = np.zeros((D, W, 3))
    for x in range(W):
        for z in range(D):
            ys = np.nonzero(vox[x, :, z] >= 0)[0]
            if len(ys):
                y = ys[-1]; top[z, x] = cols[vox[x, y, z]] * (0.45 + 0.55 * y / H)
    # 横から（南から北を見る: x 横・y 縦、手前のブロック）
    side = np.zeros((H, W, 3))
    for x in range(W):
        for y in range(H):
            zs = np.nonzero(vox[x, y, :] >= 0)[0]
            if len(zs):
                z = zs[-1]; side[H - 1 - y, x] = cols[vox[x, y, z]] * (0.45 + 0.55 * z / D)
    side2 = np.zeros((H, D, 3))
    for z in range(D):
        for y in range(H):
            xs = np.nonzero(vox[:, y, z] >= 0)[0]
            if len(xs):
                x = xs[-1]; side2[H - 1 - y, z] = cols[vox[x, y, z]] * (0.45 + 0.55 * x / W)
    ims = [Image.fromarray(a.clip(0, 255).astype(np.uint8)).resize((a.shape[1] * scale, a.shape[0] * scale), Image.NEAREST) for a in (top, side, side2)]
    Wt = sum(i.width for i in ims) + 40
    Ht = max(i.height for i in ims) + 30
    canvas = Image.new('RGB', (Wt, Ht), (30, 30, 40))
    d = ImageDraw.Draw(canvas)
    x = 10
    for i, lab in zip(ims, ('top (x right, z down)', 'from south (x right)', 'from east (z right)')):
        canvas.paste(i, (x, 25)); d.text((x, 5), lab, fill=(255, 255, 255)); x += i.width + 10
    canvas.save(out)

def iso(vox, pal, out, s=5):
    W, H, D = vox.shape
    cols = [col(n) for n in pal]
    img = Image.new('RGB', ((W + D) * s * 2 + 40, (W + D) * s + H * s * 2 + 40), (30, 30, 40))
    d = ImageDraw.Draw(img)
    ox = D * s * 2 + 20; oy = 20 + H * s * 2
    order = sorted(((x, y, z) for x, y, z in zip(*np.nonzero(vox >= 0))), key=lambda p: (p[0] + p[2], p[1]))
    for x, y, z in order:
        c = cols[vox[x, y, z]]
        px = ox + (x - z) * s * 2; py = oy + (x + z) * s - y * s * 2
        top = [(px, py - s), (px + 2 * s, py), (px, py + s), (px - 2 * s, py)]
        d.polygon(top, fill=tuple(min(255, int(v * 1.1)) for v in c))
        d.polygon([(px - 2 * s, py), (px, py + s), (px, py + 3 * s), (px - 2 * s, py + 2 * s)], fill=tuple(int(v * 0.8) for v in c))
        d.polygon([(px + 2 * s, py), (px, py + s), (px, py + 3 * s), (px + 2 * s, py + 2 * s)], fill=tuple(int(v * 0.62) for v in c))
    img.save(out)

if __name__ == '__main__':
    vox, pal = load(sys.argv[1])
    views(vox, pal, sys.argv[2])
    if len(sys.argv) > 3: iso(vox, pal, sys.argv[3])
