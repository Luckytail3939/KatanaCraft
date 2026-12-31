"""三人称の動き（player_animation/*.json）を、なめらかにつなぎ直す。
もとのキー（tools/player_anim/keys/ に置いた手作りの姿勢）は、時刻も姿勢もそのまま。間のつなぎ方だけを変える:
もとは姿勢ごとに動きが一度止まっていた（INOUTSINE）ので、姿勢を通り過ぎても勢いが続く曲線（行き過ぎない3次補間 PCHIP）にして 1 tick ごとに書き出す。
動きを直す時は keys/ の方を直して、python3 smooth.py を実行する。
通常斬撃（light_*）・納刀（sheathe）は light_combo.py、横薙ぎ・連撃・突進は moves.py、固有技は arts.py、弾き・受け・崩しは guard.py、紫電の技・奥義は ougi_shiden.py、冥糸は ougi_meishi.py（肘・膝つき）で作るので、ここでは触らない。
（art_*_fp は、一人称で見せる固有技の腕。こちらはここで作る）
"""
import glob, json, math, os
import numpy as np
from scipy.interpolate import CubicHermiteSpline, PchipInterpolator
D = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(D, '../../src/main/resources/assets/katanacraft/player_animation/')
EASE = {'OUTQUAD': lambda x: 1 - (1 - x) ** 2, 'OUTSINE': lambda x: math.sin(x * math.pi / 2), 'INQUAD': lambda x: x * x,
        'INOUTSINE': lambda x: (1 - math.cos(math.pi * x)) / 2, 'LINEAR': lambda x: x}
def value(keys, t):                    # もとの動きの値
    for (a, va, _), (b, vb, e) in zip(keys, keys[1:]):
        if a <= t <= b: return va + (vb - va) * EASE[e]((t - a) / (b - a))
    return keys[0][1] if t < keys[0][0] else keys[-1][1]
def smooth(d):
    em = d['emote']; ch = {}
    assert em['easeBeforeKeyframe'] and em['degrees']
    for m in em['moves']:
        assert not m.get('turn')
        for p, v in m.items():
            if isinstance(v, dict):
                for a, x in v.items(): ch.setdefault((p, a), {})[m['tick']] = (x, m['easing'].upper())
    moves, dev = [], 0
    for (p, a), ks in ch.items():
        keys = [(t, *ks[t]) for t in sorted(ks)]
        pts = {t: v for t, v, _ in keys}
        for (ta, va, _), (tb, vb, e) in zip(keys, keys[1:]):
            # 「速く入って減速」などの緩急は、途中の点を足して残す
            if e in ('OUTQUAD', 'OUTSINE', 'INQUAD') and tb - ta >= 2: pts[(ta + tb) / 2] = va + (vb - va) * EASE[e](0.5)
        ts = sorted(pts); f = None
        if len(ts) > 1:
            ys = [pts[t] for t in ts]; k = PchipInterpolator(ts, ys).derivative()(ts)
            # 動き始めと動き終わりは、もとがゆっくり入る・止まる動きなら速さ 0 から（いきなり動き出さない）
            if keys[1][2] in ('INOUTSINE', 'INQUAD'): k[0] = 0
            elif keys[1][2] == 'LINEAR': k[0] = (ys[1] - ys[0]) / (ts[1] - ts[0])
            if keys[-1][2] in ('INOUTSINE', 'OUTQUAD', 'OUTSINE'): k[-1] = 0
            elif keys[-1][2] == 'LINEAR': k[-1] = (ys[-1] - ys[-2]) / (ts[-1] - ts[-2])
            f = CubicHermiteSpline(ts, ys, k)
        rng = range(keys[0][0], keys[-1][0] + 1)
        vals = {t: (round(float(f(t)), 3) if f else keys[0][1]) for t in rng}
        for t, v, _ in keys: assert abs(vals[t] - v) < 0.002
        if a not in 'xyz': dev = max([dev] + [abs(vals[t] - value(keys, t)) for t in rng])
        for t in rng:
            if t not in ks and vals.get(t - 1) == vals[t] == vals.get(t + 1): continue      # 動かない所は省く
            # 最初のキーより前からのつなぎは、もとのまま
            moves.append({'tick': t, 'easing': keys[0][2] if t == keys[0][0] else 'LINEAR', 'turn': 0, p: {a: vals[t]}})
    moves.sort(key=lambda m: m['tick'])
    return dict(d, emote=dict(em, moves=moves)), dev
if __name__ == '__main__':
    for f in sorted(glob.glob(os.path.join(D, 'keys/*.json'))):
        if os.path.basename(f).startswith(('light_', 'sheathe', 'heavy', 'flurry', 'dash_storm')) or os.path.basename(f) in ('art_uchigatana.json', 'art_shiden.json', 'art_meishi.json', 'ult_tokitachi.json', 'raikyo_flurry.json', 'jorogumo_cast.json', 'magatsu_raise.json', 'guard_broken.json'): continue
        out, dev = smooth(json.load(open(f, encoding='utf-8')))
        json.dump(out, open(OUT + os.path.basename(f), 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
        print(os.path.basename(f), 'もとの動きとの差 最大 %.1f 度' % dev, os.path.getsize(OUT + os.path.basename(f)) // 1024, 'KB')
