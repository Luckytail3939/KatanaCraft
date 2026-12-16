# 冥界の月の表面（正距円筒図法 512x256）。球面上の3Dノイズとクレーターから作るので、継ぎ目・極のゆがみがない
import numpy as np, sys
from PIL import Image
W, H = 512, 256
lon = (np.arange(W) + 0.5) / W * 2 * np.pi
lat = (0.5 - (np.arange(H) + 0.5) / H) * np.pi
LON, LAT = np.meshgrid(lon, lat)
P = np.stack([np.cos(LAT) * np.cos(LON), np.sin(LAT), np.cos(LAT) * np.sin(LON)], -1)
rng = np.random.default_rng(7)

def vnoise(p, freq, seed):
    r = np.random.default_rng(seed)
    acc = np.zeros(p.shape[:2])
    for k in range(6):
        d = r.normal(size=3); d /= np.linalg.norm(d)
        ph = r.uniform(0, 6.28)
        acc += np.sin((p @ d) * freq * (1 + 0.3 * k) + ph)
    return acc / 6

h = 0.55 * vnoise(P, 3, 1) + 0.25 * vnoise(P, 9, 2) + 0.12 * vnoise(P, 23, 3) + 0.06 * vnoise(P, 61, 4)
# 海（暗い所）
mare = np.clip((vnoise(P, 2.2, 9) - 0.12) * 3, 0, 1)
shade = 0.78 + 0.18 * h - 0.22 * mare
# クレーター
for i in range(170):
    c = rng.normal(size=3); c /= np.linalg.norm(c)
    rad = 0.02 + 0.13 * rng.random() ** 3
    d = np.arccos(np.clip(P @ c, -1, 1)) / rad
    rim = np.exp(-((d - 1) / 0.18) ** 2) * 0.10
    bowl = np.where(d < 1, -0.13 * (1 - d ** 2), 0)
    rays = np.where((d > 1) & (d < 3) & (rad < 0.05), 0.04 * np.exp(-(d - 1)), 0)
    shade += rim + bowl + rays
shade = np.clip(shade, 0.25, 1.05)
base = np.array([0.80, 0.86, 0.95])
tint = np.array([0.62, 0.66, 0.82])
col = shade[..., None] * (base * (1 - 0.5 * mare[..., None]) + tint * 0.5 * mare[..., None])
img = (np.clip(col, 0, 1) * 255).astype(np.uint8)
Image.fromarray(img, 'RGB').convert('RGBA').save(sys.argv[1])
