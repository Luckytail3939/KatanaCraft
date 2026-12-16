# ヒュドラの毒の弾・弾頭・水球の箱に貼る 16x16 のテクスチャ（マイクラらしいまだら模様）
import sys, random
from PIL import Image
def make(path, pal, seed, spots):
    random.seed(seed)
    im = Image.new('RGBA', (16, 16))
    px = im.load()
    for y in range(16):
        for x in range(16):
            v = random.random()
            # となりと少し揃えて、ドット絵らしいまだらに
            c = pal[min(len(pal) - 1, int(v * len(pal)))]
            px[x, y] = c
    for _ in range(spots[0]):
        x, y = random.randrange(16), random.randrange(16)
        px[x, y] = spots[1]
    # 縁を1ドット暗く（箱の輪郭がはっきりする）
    for i in range(16):
        for (x, y) in ((i, 0), (i, 15), (0, i), (15, i)):
            r, g, b, a = px[x, y]
            px[x, y] = (int(r * 0.55), int(g * 0.55), int(b * 0.6), a)
    im.save(path)
D = sys.argv[1]
venom = [(120, 40, 170, 255), (150, 60, 200, 255), (175, 85, 225, 255), (200, 120, 240, 255)]
make(D + '/venom_block.png', venom, 3, (10, (245, 210, 255, 255)))
water = [(70, 60, 190, 215), (90, 80, 210, 215), (110, 100, 225, 220), (140, 120, 240, 225)]
make(D + '/water_block.png', water, 5, (12, (220, 215, 255, 235)))
