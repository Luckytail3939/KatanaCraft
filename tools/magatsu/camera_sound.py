"""禍津大蜘蛛の終わり（食われたカメラが壊れて通信が途切れる）の音を作る。python3 camera_sound.py で assets/.../sounds/magatsu/ に書き出す（ffmpeg が要る）。
  signal_noise  呑まれる 30 tick 前から: 映像の乱れに合わせた、途切れ途切れの雑音
  camera_break  カメラが噛まれた瞬間から: 噛む 0 / 10 / 18 tick → 砂嵐 → 34 tick から電源が落ちる → 光の筋を波が駆け抜けて、消える
時刻は shaders/core/magatsu_lost.fsh の B1, B2, B3, DIE, LINE, RUN, DOT と合わせる（20 tick = 1 秒）。
"""
import os, subprocess
import numpy as np
from scipy.signal import butter, sosfilt
SR = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/assets/katanacraft/sounds/magatsu/')
R = np.random.default_rng(7)
def bp(x, lo, hi): return sosfilt(butter(2, [lo, hi], 'band', fs=SR, output='sos'), x)
def env(n, a, d): t = np.arange(n) / SR; return np.minimum(1, t / a) * np.exp(-t / d)
class Mix:
    def __init__(s, sec): s.x = np.zeros(int(sec * SR))
    def add(s, t, y, g=1.):
        i = int(t * SR); n = min(len(y), len(s.x) - i)
        if n > 0: s.x[i:i + n] += y[:n] * g
def crunch(power):
    """噛み砕く: 腹に響く一撃と、骨と殻が続けて割れる音"""
    n = int(.42 * SR); t = np.arange(n) / SR
    y = np.sin(2 * np.pi * (46 * t + 34 * (1 - np.exp(-t * 26)) / 26 * 3)) * env(n, .002, .10) * 1.1
    for k in range(int(9 + 7 * power)):
        m = int(R.uniform(.012, .045) * SR); f = R.uniform(350, 2600)
        z = bp(R.normal(size=m), f * .6, min(f * 1.9, 15000)) * env(m, .0006, R.uniform(.004, .014)); at = int(abs(R.normal(0, .075)) * SR)
        y[at:at + m] += z[:max(0, n - at)] * R.uniform(.7, 1.8)
    return y * power
def glass(power, sec=.9):
    """ガラスが割れて、細かい破片が鳴る"""
    n = int(sec * SR); y = np.zeros(n); y[:3000] += bp(R.normal(size=3000), 2500, 14000) * env(3000, .0004, .012) * 1.4
    for k in range(int(46 * power)):
        f = R.uniform(2300, 9800); d = R.uniform(.012, .11); m = int(d * 5 * SR); at = int(min(.55, R.exponential(.10)) * SR); m = min(m, n - at)
        t = np.arange(m) / SR; y[at:at + m] += (np.sin(2 * np.pi * f * t) + .5 * np.sin(2 * np.pi * f * 1.51 * t)) * np.exp(-t / d) * R.uniform(.03, .16)
    return y * power
def static(sec, crush=5):
    """砂嵐: 粗い雑音。crush が大きいほど、つぶれた音"""
    n = int(sec * SR); h = np.repeat(R.normal(size=n // crush + 1), crush)[:n]
    return bp(h, 500, 9500) * .5 + bp(R.normal(size=n), 90, 420) * .5
def gate(sec, rate, on):
    """途切れ途切れ（rate 回/秒、on の割合で鳴る）"""
    n = int(sec * SR); k = (R.random(int(sec * rate) + 2) < on).astype(float); g = np.repeat(k, int(SR / rate) + 1)[:n]
    return np.convolve(g, np.ones(90) / 90, 'same')
def buzz(sec, f):
    """壊れた信号の電子音（階段状につぶれた音）"""
    n = int(sec * SR); t = np.arange(n) / SR; return np.sign(np.sin(2 * np.pi * f * t)) * (.5 + .5 * np.sign(np.sin(2 * np.pi * f * .251 * t)))
def write(name, x, peak=.86, drive=1.5):
    x = np.tanh(x / np.abs(x).max() * drive * 1.4); x = sosfilt(butter(2, 32, 'high', fs=SR, output='sos'), x); x = x / np.abs(x).max() * peak
    f = int(.012 * SR); x[-f:] *= np.linspace(1, 0, f)
    subprocess.run(['ffmpeg', '-y', '-v', 'error', '-f', 'f32le', '-ar', str(SR), '-ac', '1', '-i', '-', '-c:a', 'libvorbis', '-q:a', '5', OUT + name + '.ogg'], input=x.astype('f4').tobytes(), check=True)
    return x
# ---------------------------------------------------------------- 乱れ始め（1.5 秒）
m = Mix(1.5); up = np.linspace(0, 1, len(m.x)) ** 1.6
m.add(0, static(1.5, 6) * gate(1.5, 17, .5) * up, .8); m.add(0, static(1.5, 3) * up ** 2, .35)
for k in range(11):
    t = 1.45 * (k + R.random()) / 11; m.add(t, buzz(R.uniform(.02, .07), R.choice([180, 420, 760, 1240])), .10 + .16 * t)
write('signal_noise', m.x, .7, 1.1)
# ---------------------------------------------------------------- 壊れる（3.1 秒）
m = Mix(3.1)
for t, p in ((0, .85), (.5, .9), (.9, 1.25)): m.add(t, crunch(p), 1.); m.add(t + .01, glass(p, 1.1), .62 * p)
for t, g in ((1.02, .55), (1.22, .42), (1.48, .30)): m.add(t, glass(1.1, 1.2), g)                 # 砕けた破片が、ばらばらと落ちていく
m.add(.12, static(.36) * gate(.36, 22, .45), .28); m.add(.60, static(.30) * gate(.30, 24, .55), .40)
for t in (.20, .27, .41, .66, .74): m.add(t, buzz(R.uniform(.025, .06), R.choice([220, 520, 980])), .16)
s = static(.95); s *= np.interp(np.arange(len(s)) / SR, [0, .12, .7, .95], [.2, 1, 1, .35]) * (.45 + .55 * gate(.95, 19, .72)); m.add(1.0, s, .72)
for k in range(9): m.add(1.05 + .07 * k + R.random() * .03, buzz(R.uniform(.02, .055), R.choice([140, 330, 660, 1180, 1760])), .17)
# 電源が落ちる: 高い音が一気に沈む
n = int(.55 * SR); t = np.arange(n) / SR; f = 36 + 1650 * np.exp(-t * 12)
m.add(1.70, np.sin(2 * np.pi * np.cumsum(f) / SR) * np.interp(t, [0, .02, .25, .55], [0, .6, .32, 0]), 1.); m.add(1.70, static(.35, 8) * np.linspace(1, 0, int(.35 * SR)) ** 1.5, .30)
# 光の筋の上を、波が駆け抜ける（magatsu_lost.fsh: LINE から 2 tick おきに 4 回）: 左から右へ走る「シュッ」という電気の音
for k in range(4):
    n = int(.13 * SR); t = np.arange(n) / SR; f = np.interp(t, [0, .05, .13], [900, 3400, 1500]); g = 1 - .16 * k; at = 1.885 + .1025 * k
    m.add(at, np.sin(2 * np.pi * np.cumsum(f) / SR) * np.interp(t, [0, .04, .13], [0, 1, 0]), .20 * g); m.add(at, bp(R.normal(size=n), 1800, 11000) * np.interp(t, [0, .045, .13], [0, 1, 0]), .42 * g)
n = 1500; m.add(2.50, bp(R.normal(size=n), 700, 6000) * env(n, .0005, .004), .5); m.add(2.50, np.sin(2 * np.pi * 62 * np.arange(n * 3) / SR) * env(n * 3, .002, .03), .30)
x = write('camera_break', m.x, .9)
if __name__ == '__main__':
    print('%.2f 秒' % (len(x) / SR), [round(float(np.sqrt((x[int(a * SR):int((a + .1) * SR)] ** 2).mean())), 3) for a in np.arange(0, 3.0, .1)])
