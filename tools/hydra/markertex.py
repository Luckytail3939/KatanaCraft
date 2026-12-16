# 叩きつけの地面の予告: 外周の輪（ring）と、中を満たしていく円（fill）
import sys, math
from PIL import Image
N = 64
def make(path, ring):
    im = Image.new('RGBA', (N, N))
    px = im.load()
    for y in range(N):
        for x in range(N):
            r = math.hypot(x + 0.5 - N / 2, y + 0.5 - N / 2) / (N / 2)
            if r > 1:
                continue
            if ring:
                a = 0
                if r > 0.88: a = 255 * (1 - abs(r - 0.94) / 0.06)      # 外周の線
                a = max(a, 70 * r ** 3)                                  # 内側へ薄くなるにじみ
                # 外周の切れ目（8本の刻み）
                ang = math.atan2(y - N / 2, x - N / 2)
                if r > 0.8 and r < 0.88 and abs(math.sin(ang * 4)) < 0.12: a = 200
                px[x, y] = (255, 255, 255, int(max(0, min(255, a))))
            else:
                a = 150 + 80 * r ** 2
                px[x, y] = (255, 255, 255, int(a * (1 if r < 0.97 else (1 - r) / 0.03)))
    im.save(path)
make(sys.argv[1], True)
make(sys.argv[2], False)
