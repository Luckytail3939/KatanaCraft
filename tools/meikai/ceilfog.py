# 冥界第一層の天井の霧（雲の切れ間から月がのぞく）: 256x256、つなぎ目なし
import sys
import numpy as np
from PIL import Image
N = 256
rng = np.random.default_rng(42)
def periodic_noise(scale_lo, scale_hi, seed):
    r = np.random.default_rng(seed)
    f = np.fft.fftfreq(N)
    fx, fy = np.meshgrid(f, f)
    k = np.sqrt(fx * fx + fy * fy) * N
    amp = np.where((k >= scale_lo) & (k <= scale_hi), 1.0 / np.maximum(k, 1) ** 0.9, 0)
    ph = r.random((N, N)) * 2 * np.pi
    n = np.real(np.fft.ifft2(amp * np.exp(1j * ph)))
    return (n - n.min()) / (n.max() - n.min())
base = 0.6 * periodic_noise(1, 6, 1) + 0.3 * periodic_noise(6, 18, 2) + 0.1 * periodic_noise(18, 60, 3)
base = (base - base.min()) / (base.max() - base.min())
# 雲のかたまりと切れ間（4割ほどが切れ間）
t0, t1 = 0.40, 0.62
a = np.clip((base - t0) / (t1 - t0), 0, 1)
a = a * a * (3 - 2 * a)
light = 0.78 + 0.22 * periodic_noise(4, 30, 4)
img = np.zeros((N, N, 4), np.uint8)
img[..., 0] = np.clip(light * 235, 0, 255)
img[..., 1] = np.clip(light * 235, 0, 255)
img[..., 2] = np.clip(light * 250, 0, 255)
img[..., 3] = (a * 255).astype(np.uint8)
Image.fromarray(img).save(sys.argv[1])
print('gap fraction', (a < 0.05).mean())
