# 間欠泉・大波の水のテクスチャ（縦に流れる筋と泡。縦横ともつなぎ目なし）
import sys, math, random
from PIL import Image
W, H = 32, 64
random.seed(7)
im = Image.new('RGBA', (W, H))
px = im.load()
ph = [random.random() * 6.28 for _ in range(6)]
for y in range(H):
    for x in range(W):
        v = 0
        for i in range(3):
            v += math.sin(x / W * 6.283 * (i + 1) + ph[i] + math.sin(y / H * 6.283 * (i + 1) + ph[i + 3]) * 1.5) / (i + 1)
        v = v / 1.8
        streak = 0.5 + 0.5 * v
        r = int(90 + 70 * streak); g = int(60 + 60 * streak); b = int(200 + 50 * streak)
        a = int(150 + 70 * streak)
        if streak > 0.86:   # 泡の筋
            r, g, b, a = 225, 215, 250, 235
        px[x, y] = (r, g, b, a)
# 泡の粒
for _ in range(60):
    x, y = random.randrange(W), random.randrange(H)
    px[x, y] = (240, 235, 255, 245)
im.save(sys.argv[1])
