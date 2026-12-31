"""神格「鎖蛇・海神穿ち」の音を作る。python3 watatsumi_sound.py で assets/.../sounds/watatsumi/ に書き出す（ffmpeg が要る）。
  charge 5.05 秒: 水の粒が集まる → 螺旋が締まる → 回転が上がり、最高速でうなる → 4.1 秒から引いていき、「ブーン」に引き継ぐ → 4.5 秒で鎖の先が光る（combat/WatatsumiPlan の GATHER - 6 〜 LIGHT）→ 4.6 秒で放つ
  roar   8.0 秒: 放った瞬間の爆ぜる水、渦の轟き、三つの蛇の咆哮、3.0 秒で果てに届いて弾ける（ARRIVE）、大波が引いていく
"""
import os, numpy as np
import mizuchi_sound as M
from mizuchi_sound import SR, Mix, bubble, splash, plunge, bp, filt, room
R = np.random.default_rng(29)
M.OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/assets/katanacraft/sounds/watatsumi/'); os.makedirs(M.OUT, exist_ok=True)
F = 4.5; m = Mix(F + .55); N = len(m.x); t = np.arange(N) / SR; on = np.clip((F - t) / .45, 0, 1) ** .8; g = np.clip(t / F, 0, 1); hi = np.clip((t - 1.9) / 2.3, 0, 1)
for j in range(330):            # 集まる粒: だんだん増え、高くなる
    u = R.random() ** .8; m.add(u * 3.4, bubble(R.uniform(320, 900) * (1 + 1.6 * u), R.uniform(.007, .026), R.uniform(.3, .9)), R.uniform(.10, .30) * (.5 + .5 * u))
turn = np.cumsum(.6 + 9.5 * hi ** 1.6) / SR; sw = .55 + .45 * np.sin(2 * np.pi * turn * 2)       # 二本の帯が、1 回転で 2 度うなる
m.x += (bp(R.normal(size=N), 160, 900) * .42 * g ** 1.2 + bp(R.normal(size=N), 900, 4800) * .50 * hi ** 1.3 + bp(R.normal(size=N), 3000, 9000) * .20 * hi ** 3) * sw * on
ph = 2 * np.pi * np.cumsum(46 + 24 * g + 130 * hi ** 2.2) / SR; m.x += (np.sin(ph) + .5 * np.sin(2 * ph) + .25 * np.sin(3 * ph)) * (.12 * g + .30 * hi ** 1.5) * on
for f, a in ((392, .05), (587, .04), (784, .03)): m.x += np.sin(2 * np.pi * f * t + 1.5 * np.sin(2 * np.pi * 4 * t)) * a * np.clip((t - 1) / 1.5, 0, 1) * (1 - hi) * on            # 澄んだ響き
M.write('charge', room(m.x, 1.1, .25), .9, 1.6)          # 鎖の先が光る時は、magatsu/time_stop の「ブーン」に引き継ぐ
L = 8.0; m = Mix(L); N = len(m.x); t = np.arange(N) / SR
m.add(0, plunge(44, .30), 1.5); m.add(.01, plunge(96, .16), .8); m.add(0, splash(1.6, 350, 7000, .22), 1.0)
env = np.interp(t, [0, .08, .5, 3.0, 4.6, 6.6, L], [0, .7, 1, 1, .75, .22, 0]); turn = np.cumsum(np.interp(t, [0, 3, L], [8, 6.5, 3])) / SR; sw = .62 + .38 * np.sin(2 * np.pi * turn)
m.x += (bp(R.normal(size=N), 60, 320) * 1.1 + bp(R.normal(size=N), 320, 1800) * .55 * sw + bp(R.normal(size=N), 1800, 7000) * .26 * sw ** 2) * env * .8          # 渦の轟き
def roar(f0, d, seed):          # 蛇の咆哮: 喉を鳴らす低い唸りから、かすれた叫びへ。水ごしに響く
    r = np.random.default_rng(seed); n = int(d * SR); q = np.arange(n) / SR; u = q / d
    f = f0 * (1 + .55 * np.sin(np.pi * np.minimum(1, u * 1.25)) - .30 * u) * (1 + .02 * filt(r.normal(size=n), 18, 'low') * 20)
    ph = np.cumsum(f) / SR; saw = 2 * (ph % 1) - 1; sub = 2 * (ph * .5 % 1) - 1; grow = .6 + .4 * np.sin(2 * np.pi * np.cumsum(27 + 10 * u) / SR)
    x = (saw * .7 + sub * .6) * grow + r.normal(size=n) * .30; y = bp(x, 260, 700) * 1.1 + bp(x, 900, 1700) * .7 + bp(x, 2200, 3400) * .35 + filt(x, 220, 'low') * .5
    return np.tanh(y * 2.2) * np.minimum(1, q / .07) * np.clip((1 - u) / .45, 0, 1) ** 1.2
m.add(.16, roar(92, 1.9, 3), .70); m.add(.50, roar(70, 2.1, 4), .70); m.add(.95, roar(80, 1.9, 5), .62)
B = 3.0; m.add(B, plunge(34, .55), 2.2); m.add(B + .10, plunge(52, .40), 1.2); Q = int(4.6 * SR); q = np.arange(Q) / SR; m.add(B + .20, filt(R.normal(size=Q), 140, 'low') * np.exp(-q / 1.6) * 3.4, 1.); m.add(B + .12, (bp(R.normal(size=Q), 220, 1400) * .9 + bp(R.normal(size=Q), 1400, 6500) * .45 * np.minimum(1, q / .5)) * np.minimum(1, q / .25) * np.exp(-q / 1.25), 1.1)      # 地鳴りと、天へ噴き上がる水柱
m.add(B, splash(3.4, 260, 6500, .75), 1.3); m.add(B + .03, plunge(120, .12), .5)        # 果てで弾ける
for j in range(300): at = B + .25 + R.exponential(1.1); m.add(min(at, 7.6), bubble(R.uniform(500, 2200), R.uniform(.008, .026), R.uniform(.2, .6)), .20 * np.exp(-(at - B) * .6))         # 雨になって降る
M.write('roar', room(m.x, 1.6, .3), .95, 1.9)
