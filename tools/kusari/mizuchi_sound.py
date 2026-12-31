"""奥義「鎖蛇・水蛟ノ匣」の水の音を作る。python3 mizuchi_sound.py で assets/.../sounds/mizuchi/ に書き出す（ffmpeg が要る）。
  guard_1〜3  水の殻が攻撃を受けとめた音: 重い水が揺れる「ドプン」と、しぶき、細かい泡
  parry       ガードの入りで弾いた音: 軽く高い水音
  fang_charge 水蛟ノ牙の溜め（1.6 秒。32 tick で放つ）: 渦がだんだん速く、高くなる
  fang_fire   水蛟ノ牙を放つ: 圧のかかった水が噴き出して、渦を巻きながら遠ざかる
  breath_in   水蛟ノ息吹: 水を取り込む（1.3 秒。26 tick で蒸気が噴く）
  steam       蒸気が一気に噴き出す「プシューッ」
  puff        続いている間、肩から噴く「シュッ」
  cast        ムービー全体（7.1 秒）: 手が着く 1.1 秒 → 地から水が染み出す → 水の蛇が昇る 2.7 秒〜 → 匣が完成する 5.1 秒
時刻は client/mizuchi/MizuchiSpring の TOUCH, FORM と合わせる（20 tick = 1 秒）。
"""
import os, subprocess
import numpy as np
from scipy.signal import butter, sosfilt, fftconvolve
SR = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/assets/katanacraft/sounds/mizuchi/')
os.makedirs(OUT, exist_ok=True)
R = np.random.default_rng(11)
def filt(x, f, kind, n=2): return sosfilt(butter(n, f, kind, fs=SR, output='sos'), x)
def bp(x, lo, hi): return filt(x, [lo, hi], 'band')
class Mix:
    def __init__(s, sec): s.x = np.zeros(int(sec * SR))
    def add(s, t, y, g=1.):
        i = int(t * SR); n = min(len(y), len(s.x) - i)
        if n > 0: s.x[i:i + n] += y[:n] * g
def bubble(f, d, rise=.35):
    """水の泡ひとつ: 縮みながら高くなって消える「ポコッ」"""
    n = int(d * 6 * SR); t = np.arange(n) / SR; ph = 2 * np.pi * np.cumsum(f * (1 + rise * np.minimum(1, t / d / 3))) / SR
    return np.sin(ph) * np.minimum(1, t / .0015) * np.exp(-t / d)
def splash(sec, lo, hi, d, attack=.004):
    """しぶき: 粒の混じった雑音。だんだんこもっていく"""
    n = int(sec * SR); t = np.arange(n) / SR; x = R.normal(size=n); g = np.convolve(np.abs(R.normal(size=n)) ** 6, np.ones(160) / 160, 'same'); g /= g.mean()
    return (bp(x, lo, hi) * np.exp(-t / d) * .7 + bp(x * np.clip(g, 0, 4), lo * 1.8, min(hi * 1.6, 16000)) * np.exp(-t / d / 1.5) * .35) * np.minimum(1, t / attack)
def plunge(f, d):
    """重い水のかたまりが動く「ドプン」"""
    n = int(d * 7 * SR); t = np.arange(n) / SR; ph = 2 * np.pi * np.cumsum(f * (1 + 1.1 * np.exp(-t / .018) + .55 * np.minimum(1, t / d / 2.4))) / SR
    return (np.sin(ph) + .25 * np.sin(2 * ph)) * np.minimum(1, t / .003) * np.exp(-t / d)
def room(x, sec=.7, wet=.2, lo=250, hi=5200):
    n = int(sec * SR); t = np.arange(n) / SR; h = bp(R.normal(size=n), lo, hi) * np.exp(-t / sec * 5); h /= np.sqrt((h ** 2).sum())
    return x + fftconvolve(x, h)[:len(x)] * wet
def write(name, x, peak=.9, drive=1.2):
    x = np.tanh(x / np.abs(x).max() * drive); x = filt(x, 35, 'high'); x = x / np.abs(x).max() * peak; f = int(.03 * SR); x[-f:] *= np.linspace(1, 0, f)
    subprocess.run(['ffmpeg', '-y', '-v', 'error', '-f', 'f32le', '-ar', str(SR), '-ac', '1', '-i', '-', '-c:a', 'libvorbis', '-q:a', '5', OUT + name + '.ogg'], input=x.astype('f4').tobytes(), check=True)
# ---------------------------------------------------------------- 防いだ音
for k, (f, n) in enumerate(((92, 11), (106, 14), (82, 12))):
    m = Mix(1.1)
    m.add(0, plunge(f, .085), 1.); m.add(.012, plunge(f * 2.35, .06), .62)
    m.add(0, splash(.5, 500, 5200, .05), .42); m.add(.05, splash(.8, 900, 4200, .14, .03), .13)
    for j in range(n):                                  # 揺れた水の中で、泡が続けて弾ける
        t = .035 + R.exponential(.12); m.add(min(t, .75), bubble(R.uniform(330, 1500), R.uniform(.010, .030), R.uniform(.2, .6)), .58 * np.exp(-t * 2.0) * R.uniform(.5, 1.2))
    write('guard_%d' % (k + 1), room(m.x, .6, .22))
m = Mix(.8); m.add(0, plunge(190, .045), .7); m.add(0, splash(.4, 1200, 7500, .04), .34)
for j in range(9): t = .02 + R.exponential(.08); m.add(min(t, .5), bubble(R.uniform(800, 2400), R.uniform(.008, .02)), .5 * np.exp(-t * 2.6))
write('parry', room(m.x, .6, .3))
# ---------------------------------------------------------------- 顕現
T, F = 1.1, 5.1; m = Mix(7.1); N = len(m.x); t = np.arange(N) / SR
m.add(T, plunge(64, .16), 1.0); m.add(T + .015, plunge(150, .07), .5); m.add(T, splash(.7, 400, 4200, .08), .5); m.add(T + .22, bubble(620, .05, .8), .55)      # 手が地に着く: 水面に沈むような音
for j in range(260):                                    # 地から染み出す粒: だんだん増え、だんだん高くなる
    u = R.random() ** .75; at = T + .15 + u * (F - T - .3); m.add(at, bubble(R.uniform(260, 700) * (1 + 1.9 * u ** 2) * R.choice([1, 1, 2]), R.uniform(.008, .034), R.uniform(.2, .8)), R.uniform(.08, .30) * (1 - .35 * u))
x = R.normal(size=N); flow = np.interp(t, [0, T + .3, 2.6, 4.0, F - .12, F, F + .1], [0, 0, .20, .62, 1, .15, 0])                         # 流れ: 蛇が昇るにつれて太く、明るくなる
wob = 1 + .35 * np.sin(2 * np.pi * np.cumsum(np.interp(t, [0, 2.4, F], [1.2, 2.2, 6.5])) / SR)
lo = bp(x, 180, 900); hi = bp(R.normal(size=N), 900, 5200); mix = np.interp(t, [0, 2.4, F], [.1, .3, 1])
m.x += (lo * .30 * (1 - .4 * mix) + hi * .22 * mix) * flow * wob
ph = 2 * np.pi * np.cumsum(np.interp(t, [0, 2.7, F], [55, 62, 175])) / SR; m.x += (np.sin(ph) + .4 * np.sin(2.01 * ph)) * np.interp(t, [0, 2.4, 4.6, F - .05, F], [0, 0, .20, .30, 0])         # 水圧が高まる低い唸り
m.add(F, plunge(58, .22), 1.25); m.add(F, splash(1.4, 500, 6500, .20), .60)                                                                 # 匣が完成する: 重い水音と、澄んだ響き
for f, g in ((784, .20), (1175, .15), (1568, .11), (2349, .07), (3136, .04)):
    n = int(1.9 * SR); q = np.arange(n) / SR; m.add(F + .01, np.sin(2 * np.pi * f * q + .6 * np.sin(2 * np.pi * 5 * q)) * np.minimum(1, q / .004) * np.exp(-q / .48), g)
for j in range(34): at = F + .12 + R.exponential(.45); m.add(min(at, 6.8), bubble(R.uniform(700, 2300), R.uniform(.008, .022)), .16 * np.exp(-(at - F) * 1.3))                                  # 弾けた水が降ってくる
write('cast', room(m.x, 1.2, .28), .92, 1.5)
# ---------------------------------------------------------------- 水蛟ノ牙
C = 1.6; m = Mix(C + .12); N = len(m.x); t = np.arange(N) / SR; g = np.clip(t / C, 0, 1)
rot = np.cumsum(3 + 19 * g ** 1.6) / SR                                       # 渦の回る速さ（回/秒）
sw = .55 + .45 * np.sin(2 * np.pi * rot); x = R.normal(size=N)
m.x += (bp(x, 250, 1100) * (1 - .5 * g) + bp(x, 1100, 5200) * (.2 + .9 * g)) * sw * g ** 1.3 * .45 * (t < C)
ph = 2 * np.pi * np.cumsum(70 + 190 * g ** 2) / SR; m.x += (np.sin(ph) + .35 * np.sin(2 * ph)) * g ** 1.5 * .30 * (.75 + .25 * np.sin(2 * np.pi * 17 * t)) * (t < C)      # 震えながら溜まる圧
for j in range(80): u = R.random() ** .8; m.add(u * (C - .1), bubble(R.uniform(350, 900) * (1 + 1.8 * u), R.uniform(.007, .024), R.uniform(.3, .8)), .30 * (.5 + .6 * u))
write('fang_charge', room(m.x, .5, .16), .85, 1.2)
m = Mix(1.3); m.add(0, plunge(120, .07), 1.1); m.add(.01, plunge(300, .045), .6); m.add(0, splash(.5, 700, 7000, .06), .7)
n = int(1.1 * SR); t = np.arange(n) / SR; k = np.exp(-t / .30); rot = np.cumsum(24 - 9 * t) / SR
m.add(.02, (bp(R.normal(size=n), 700, 3800) * .5 + bp(R.normal(size=n), 2600, 8000) * .3 * k) * k * (.6 + .4 * np.sin(2 * np.pi * rot)), 1.)
m.add(.02, np.sin(2 * np.pi * np.cumsum(520 * np.exp(-t / .55)) / SR) * k ** 1.4, .22)
for j in range(16): at = .03 + R.exponential(.14); m.add(min(at, 1.0), bubble(R.uniform(600, 2000), R.uniform(.008, .02)), .35 * np.exp(-at * 2.5))
write('fang_fire', room(m.x, .7, .2))
# ---------------------------------------------------------------- 水蛟ノ息吹
C = 1.3; m = Mix(C + .1); N = len(m.x); t = np.arange(N) / SR; g = np.clip(t / C, 0, 1); on = (t < C)
m.x += (bp(R.normal(size=N), 300, 1500) * .5 * (1 - .4 * g) + bp(R.normal(size=N), 1500, 6000) * .5 * g) * g ** 1.4 * on * .8              # 吸いこむ風と水
ph = 2 * np.pi * np.cumsum(85 + 260 * g ** 2.2) / SR; m.x += np.sin(ph) * g ** 2 * .22 * on
for j in range(70): u = R.random() ** .7; m.add(u * (C - .1), bubble(R.uniform(300, 800) * (1 + 2 * u), R.uniform(.008, .024), R.uniform(.4, 1)), .30 * (.4 + .6 * u))
for j in range(60): u = .55 + .45 * R.random(); m.add(u * (C - .06), bubble(R.uniform(140, 420), R.uniform(.012, .03), .5), .26 * u)            # 体の中で沸き立つ
write('breath_in', room(m.x, .5, .15), .8, 1.2)
m = Mix(1.9); N = len(m.x); t = np.arange(N) / SR; e = np.minimum(1, t / .012) * (.55 * np.exp(-t / .16) + .45 * np.exp(-t / .55))
m.x += bp(R.normal(size=N), 1800, 9500) * e * 1.0 + bp(R.normal(size=N), 500, 2200) * np.minimum(1, t / .01) * np.exp(-t / .22) * .5
m.add(0, plunge(70, .10), .9); m.add(.0, plunge(210, .04), .4)                                                                                 # 弁が開く「ドッ」
ph = 2 * np.pi * np.cumsum(1450 + 260 * np.minimum(1, t / .1) - 420 * np.clip((t - .5) / .9, 0, 1)) / SR
m.x += (np.sin(ph) + .5 * np.sin(1.334 * ph)) * np.minimum(1, t / .05) * np.exp(-t / .45) * .10                                                 # 汽笛のかすかな響き
write('steam', room(m.x, .8, .18), .88, 1.3)
for k in range(3):
    m = Mix(.42); N = len(m.x); t = np.arange(N) / SR; f = (1500, 1750, 1350)[k]
    m.x += bp(R.normal(size=N), f, 7500) * np.minimum(1, t / .018) * np.exp(-np.maximum(0, t - .03) / .065) + bp(R.normal(size=N), 300, 1200) * np.minimum(1, t / .008) * np.exp(-t / .035) * .5
    write('puff_%d' % (k + 1), room(m.x, .25, .08), .7, 1.1)
