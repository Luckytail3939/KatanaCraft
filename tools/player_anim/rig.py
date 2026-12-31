"""肘・膝・腰が曲がるプレイヤーの動きを作る道具（bendy-lib の bend を使う）。
「手・足がどこにあるか」「刀身がどちらを向くか」を姿勢（キー）で書くと、関節の角度を逆算して player_animation の json に書き出す。
位置はブロック単位の (右, 上, 前)。足もとの中心が (0, 0, 0)。角度は度。
"""
import json, math, os
import numpy as np
from scipy.interpolate import PchipInterpolator
from scipy.spatial.transform import Rotation as Rot, RotationSpline

D = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(D, '../../src/main/resources/assets/katanacraft/player_animation/')
r_ = math.radians
def X(a): c, s = math.cos(a), math.sin(a); return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])
def Y(a): c, s = math.cos(a), math.sin(a); return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
def Z(a): c, s = math.cos(a), math.sin(a); return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])
S = np.diag([-1., -1., 1.]) * 0.9375
def N(p): return np.array([p[0], p[1], -p[2]], float)      # (右,上,前) → 描画の向き
def unit(v): v = np.array(v, float); return v / np.linalg.norm(v)

# ---- 部位（px）。腕は 4px、脚は 6px、胴は 6px の所で曲がる
ARM = {'rightArm': (-5., 2., 0.), 'leftArm': (5., 2., 0.)}
LEG = {'rightLeg': (-1.9, 12., .1), 'leftLeg': (1.9, 12., .1)}
ITEM = np.array([-1., 10., -2.])            # 右手の中の、刀の原点
TIP, POMMEL = np.array([.25, 21.6, .9]), np.array([.25, -3.2, .5])

# ================================================================== 順運動学（json の値 → 位置）。ゲームと同じ計算
class FK:
    def __init__(self, ch):
        g = lambda p, a, d=0.: ch.get((p, a), d)
        rot = lambda p: Z(r_(g(p, 'roll'))) @ Y(r_(g(p, 'yaw'))) @ X(r_(g(p, 'pitch')))
        self.g, self.rot = g, rot
        self.Rb = rot('body'); self.pb = np.array([g('body', 'x'), g('body', 'y') + .7, g('body', 'z')])
        self.waist = X(r_(g('body', 'bend')))
    def world(self, m):  return self.pb + self.Rb @ (S @ (np.asarray(m) / 16 + np.array([0, -1.501, 0])) - np.array([0, .7, 0]))
    def upper(self, m):  c = np.array([0, 6., 0]); return self.world(c + self.waist @ (np.asarray(m) - c))
    def pivot(self, p):
        d = {**ARM, **LEG, 'head': (0, 0, 0), 'torso': (0, 0, 0)}[p]
        return np.array([self.g(p, a, d[i]) for i, a in enumerate('xyz')])
    def limb(self, p, e, low):
        """部位の中の点 e（px）。low = 肘・膝より先"""
        e = np.asarray(e, float)
        if low:
            c = np.array([0, 4. if p in ARM else 6., 0]); e = c + X(r_(self.g(p, 'bend'))) @ (e - c)
        m = self.pivot(p) + self.rot(p) @ e
        return self.world(m) if p in LEG or p == 'torso' else self.upper(m)
    def item(self, q):
        R = X(-math.pi / 2) @ Y(math.pi) @ self.rot('rightItem')
        return self.limb('rightArm', ITEM + R @ np.asarray(q, float), True)

# ================================================================== 逆運動学
def solve_limb(target, pole, off, low, sign):
    """target: 付け根からの目標（付け根の座標・px）。off: 関節の位置、low: 関節から先端、sign: 曲がる向き → (回転, 曲げ角, 届かなかった量)"""
    f = lambda th: np.array(off) + X(sign * th) @ np.array(low)
    ths = np.linspace(r_(8), r_(150), 285)   # 伸ばしきらない（肘・膝の向きが決まらなくなる）
    ds = np.array([np.linalg.norm(f(t)) for t in ths]); d = np.linalg.norm(target)
    i0 = int(ds.argmax()); miss = max(0., d - ds[i0])
    if d >= ds[i0]: th = ths[i0]
    elif d <= ds[-1]: th = ths[-1]
    else: th = float(np.interp(-d, -ds[i0:], ths[i0:]))
    h = unit(f(th)); t = unit(target)
    base = Rot.align_vectors([t], [h])[0]
    v = base.apply(np.array(off, float)); a = math.atan2(np.cross(t, v) @ pole, (v - t * (v @ t)) @ pole)      # 肘・膝を pole の方へ向ける
    return (Rot.from_rotvec(t * a) * base).as_matrix(), math.degrees(sign * th), miss
def euler(R):
    return np.array([math.degrees(v) for v in (math.atan2(R[2, 1], R[2, 2]), -math.asin(max(-1, min(1, R[2, 0]))), math.atan2(R[1, 0], R[0, 0]))])
def near(e, prev):
    """同じ姿勢を表す角度のうち、前の tick に一番近いもの"""
    c = [e, np.array([e[0] + 180, 180 - e[1], e[2] + 180])]
    if prev is None: return min((x - 360 * np.round(x / 360) for x in c), key=lambda x: np.abs(x).sum())
    return min((x + 360 * np.round((prev - x) / 360) for x in c), key=lambda x: np.abs(x - prev).max() + .2 * np.abs(x - prev).sum())

# ---- 左腰の鞘（KatanaHipLayer と同じ計算）。胴の座標（px）での位置と、刀の向き
SAYA_R = Y(r_(8)) @ X(r_(68)) @ Y(math.pi)
def saya(q): return np.array([4.6, 11., -2.2]) + SAYA_R @ (.9 * (np.asarray(q, float) + np.array([0, .5 - 2.2, -.5])))

def solve(p, prev):
    """p: 1 tick 分の姿勢 → json の値"""
    ch, miss = {}, {}
    ch['body', 'x'], ch['body', 'y'], ch['body', 'z'] = p['hip'][0], p['hip'][1], -p['hip'][2]
    ch['body', 'yaw'] = p['yaw']; ch['body', 'pitch'] = 0.; ch['body', 'roll'] = p['roll']; ch['body', 'bend'] = p['lean']
    tw = p['twist']; ch['torso', 'yaw'] = -tw; ch['torso', 'pitch'] = 0.; ch['torso', 'roll'] = 0.
    for a, pv in ARM.items():
        q = Y(r_(-tw)) @ (np.array(pv) + (np.array(p['sho']) if a == 'rightArm' else 0))
        for i, k in enumerate('xyz'): ch[a, k] = q[i]
    fk = FK(ch)
    Rl = fk.Rb @ np.diag([-1., -1., 1.]); Ru = Rl @ fk.waist        # 脚・上半身の座標 → 描画の座標
    inv = lambda R, w, piv: R.T @ (w - piv) * 16 / .9375
    def put(part, R):
        e = near(euler(R), prev.get(part) if prev else None)
        for k, v in zip(('pitch', 'yaw', 'roll'), e): ch[part, k] = v
        return e
    st = {}
    # 右手 → 刀 → 左手
    B = p['blade']; ht = N(p['hand']); T = fk.rot('torso')       # B: 列 = 刀の x, y（刀身）, z（峰）の向き（描画の座標）
    if p['reach'] > 0:                                         # 腕を伸ばしきる（az: 正面から右へ何度、el: 上へ何度）
        az, el = r_(p['az']), r_(p['el']); L = np.linalg.norm(np.array([-1, 4, 0]) + X(-r_(8.5)) @ np.array([0, 6, -2])) * .9375 / 16
        ht = ht + (fk.upper(fk.pivot('rightArm')) + N((math.sin(az) * math.cos(el), math.sin(el), math.cos(az) * math.cos(el))) * L - ht) * p['reach']
    if p['saya'] > 0:                                          # 鞘の中の刀を握る
        w = p['saya']; ht = ht * (1 - w) + fk.upper(T @ saya((0, -p['slide'], 0))) * w
        a, c = Rot.from_matrix(B), Rot.from_matrix(Ru @ T @ SAYA_R); B = (Rot.from_rotvec((c * a.inv()).as_rotvec() * w) * a).as_matrix()
    if p['thru'] > 0:                                          # 刀身がいつも鯉口を通る（ゆっくり抜く・納める）
        w = p['thru']; y = unit(fk.upper(T @ saya((0, 2.2, 0))) - ht); z = B[:, 2]; z = unit(z - y * (z @ y))
        a, c = Rot.from_matrix(B), Rot.from_matrix(np.column_stack([np.cross(y, z), y, z])); B = (Rot.from_rotvec((c * a.inv()).as_rotvec() * w) * a).as_matrix()
    R, b, m = solve_limb(inv(Ru, ht, fk.upper(fk.pivot('rightArm'))), Ru.T @ unit(N(p['pole'])), (-1, 4, 0), (0, 6, -2), -1)
    st['rightArm'] = put('rightArm', R); ch['rightArm', 'bend'] = b; miss['右手'] = m
    st['rightItem'] = put('rightItem', (Ru @ R @ X(r_(b)) @ X(-math.pi / 2) @ Y(math.pi)).T @ B)
    fk = FK(ch); lt = N(p['left']); g = p['grip']
    if g > 0: lt = lt * (1 - g) + fk.item(POMMEL) * g
    if p['lsaya'] > 0: lt = lt * (1 - p['lsaya']) + fk.upper(T @ (saya((0, 4.5, 0)) + np.array([0, 0, -1.5]))) * p['lsaya']      # 鯉口に添える
    R, b, m = solve_limb(inv(Ru, lt, fk.upper(fk.pivot('leftArm'))), Ru.T @ unit(N(p['lpole'])), (1, 4, 0), (0, 5.5, 0), -1)
    st['leftArm'] = put('leftArm', R); ch['leftArm', 'bend'] = b; miss['左手'] = m
    for leg, k in (('rightLeg', 'rfoot'), ('leftLeg', 'lfoot')):
        side = .25 if leg == 'rightLeg' else -.25
        up = 0.                                              # つま先やかかとが地面に潜る分だけ、足首を上げる
        for _ in range(5):
            R, b, m = solve_limb(inv(Rl, N(p[k]) + np.array([0, up, 0]), fk.world(LEG[leg])), Rl.T @ unit(N((side, 0, 1))), (0, 6, 0), (0, 6, 0), 1)
            put(leg, R); ch[leg, 'bend'] = b
            low = min(FK(ch).limb(leg, (x, 12, z), True)[1] for x in (-2, 2) for z in (-2, 2))
            up += p[k][1] - low
        st[leg] = put(leg, R); miss[k] = m
    # 顔は前を向く
    st['head'] = put('head', Ru.T @ Y(r_(p['face'])) @ X(r_(-p['look'])) @ np.diag([-1., -1., 1.]))
    return ch, st, miss

def frame(blade, edge):
    """刀身の向きと刃の向き（右,上,前）→ 刀の向き"""
    y = unit(N(blade)); z = -N(edge); z = unit(z - y * (z @ y)); return np.column_stack([np.cross(y, z), y, z])

SCALAR = {'hip': 3, 'yaw': 1, 'roll': 1, 'lean': 1, 'twist': 1, 'hand': 3, 'pole': 3, 'left': 3, 'lpole': 3, 'grip': 1, 'reach': 1, 'az': 1, 'el': 1, 'saya': 1, 'slide': 1, 'thru': 1, 'face': 1, 'lsaya': 1, 'sho': 3, 'rfoot': 3, 'lfoot': 3, 'look': 1}
DEF = {'roll': 0, 'twist': 0, 'grip': 0, 'reach': 0, 'az': 60, 'el': -3, 'saya': 0, 'slide': 0, 'thru': 0, 'face': 0, 'lsaya': 0, 'sho': (0, 0, 0), 'look': 4, 'pole': (.6, -.7, -.4), 'lpole': (-.6, -.7, -.4)}
def rot_pchip(ts, rots):
    """向きを、行き過ぎない曲線でつなぐ（構えを保つ間に刀がふらつかない）"""
    q = rots.as_quat()
    for i in range(1, len(q)):
        if q[i] @ q[i - 1] < 0: q[i] = -q[i]
    f = PchipInterpolator(ts, q); return lambda t: Rot.from_quat(unit(f(t)))
def animate(keys, after=None, at=None, steady=False):
    """keys: {tick: {...}}（書かなかった項目は前後からつなぐ）→ tick ごとの値。after, at: 前の段の値と時刻（その角度から続ける）"""
    ts = sorted(keys); T = range(ts[0], ts[-1] + 1); tr = {}
    for k, n in SCALAR.items():
        pts = [(t, keys[t][k]) for t in ts if k in keys[t]] or [(ts[0], DEF[k])]
        a = np.array([np.atleast_1d(v) for _, v in pts], float)
        if len(pts) == 1: tr[k] = lambda t, a=a: a[0]
        else:
            f = PchipInterpolator([q[0] for q in pts], a); lo, hi = pts[0][0], pts[-1][0]
            tr[k] = lambda t, f=f, lo=lo, hi=hi: f(min(hi, max(lo, t)))
    bt = [t for t in ts if 'blade' in keys[t]]
    fr = Rot.from_matrix([frame(keys[t]['blade'], keys[t]['edge']) for t in bt]); spl = (lambda t: fr[0]) if len(bt) == 1 else rot_pchip(bt, fr) if steady else RotationSpline(bt, fr)
    res, prev = {}, None
    if after:
        e = after[at]; prev = {p: np.array([e[p, a] for a in ('pitch', 'yaw', 'roll')]) for p in ('rightArm', 'leftArm', 'rightItem', 'rightLeg', 'leftLeg', 'head')}
    for t in T:
        p = {k: (lambda v: v if SCALAR[k] > 1 else float(v[0]))(tr[k](t)) for k in SCALAR}
        p['blade'] = spl(min(bt[-1], max(bt[0], t))).as_matrix()
        ch, prev, miss = solve(p, prev); res[t] = ch
        for k, v in miss.items():
            if v > .7: print('   届いていない', t, k, '%.1fpx' % v)
    # 動きの後、元の姿勢へ戻る時に回らないよう、最後の値を ±180 の中に
    for key in list(res[ts[-1]]):
        if key[1] in ('pitch', 'yaw', 'roll'):
            off = 360 * round(res[ts[-1]][key] / 360)
            for t in T: res[t][key] -= off
    return res

def thin(ks, tol):
    """直線でつないでも変わらない所のキーを省く"""
    keep, i = [0], 0
    while i < len(ks) - 1:
        j = i + 1
        while j + 1 < len(ks) and all(abs(ks[i][1] + (ks[j + 1][1] - ks[i][1]) * (t - ks[i][0]) / (ks[j + 1][0] - ks[i][0]) - v) <= tol for t, v in ks[i + 1:j + 1]): j += 1
        keep.append(j); i = j
    return {ks[k][0] for k in keep}
def write(name, desc, res, end, stop, loop=None):
    """loop: 最後まで行ったら戻る時刻（構えを保つ動き。loop と end+1 の姿勢を同じにしておく）"""
    if loop is not None or end > 60: return write_long(name, desc, res, end, stop, loop)
    T = sorted(res); moves = []
    for key in res[T[0]]:
        vals = {t: round(float(res[t][key]), 4 if key[1] in 'xyz' else 2) + 0. for t in T}
        for t in T:
            if t not in (T[0], T[-1]) and vals[t - 1] == vals[t] == vals[t + 1]: continue
            if t == T[-1] and len(set(vals.values())) == 1: continue
            moves.append({'tick': t, 'easing': 'LINEAR', 'turn': 0, key[0]: {key[1]: vals[t]}})
    moves.sort(key=lambda m: m['tick'])
    out = {'version': 3, 'name': name, 'author': 'katanacraft', 'description': desc,
           'emote': {'isLoop': 'false', 'returnTick': 0, 'beginTick': 0, 'endTick': end, 'stopTick': stop, 'degrees': True,
                     'easeBeforeKeyframe': True, 'nsfw': False, 'moves': moves}}
    json.dump(out, open(OUT + name + '.json', 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))

def write_long(name, desc, res, end, stop, loop):
    T = [t for t in sorted(res) if t <= end]; moves = []
    for key in res[T[0]]:
        nd = 4 if key[1] in 'xyz' else 2
        ks = [(t, round(float(res[t][key]), nd) + 0.) for t in T]; keep = thin(ks, .0004 if nd == 4 else .06)
        if loop is not None: keep |= {loop, end}
        for t, v in ks:
            if t in keep: moves.append({'tick': t, 'easing': 'LINEAR', 'turn': 0, key[0]: {key[1]: v}})
    moves.sort(key=lambda m: m['tick'])
    out = {'version': 3, 'name': name, 'author': 'katanacraft', 'description': desc,
           'emote': {'isLoop': 'true' if loop is not None else 'false', 'returnTick': loop or 0, 'beginTick': 0, 'endTick': end, 'stopTick': end + 1 if loop is not None else stop,
                     'degrees': True, 'easeBeforeKeyframe': True, 'nsfw': False, 'moves': moves}}
    json.dump(out, open(OUT + name + '.json', 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))

def load(name):
    """書き出した json を読み、時刻 t（小数可）の値を返す関数にする（ゲームの再生と同じ、tick の間は直線）"""
    d = json.load(open(OUT + name + '.json', encoding='utf-8')); c = {}
    for m in d['emote']['moves']:
        for p, v in m.items():
            if isinstance(v, dict):
                for a, x in v.items(): c.setdefault((p, a), []).append((m['tick'], x))
    e = d['emote']
    if e['isLoop'] == 'true':
        r, n = e['returnTick'], e['endTick']
        for v in c.values(): v.append((n + 1, float(np.interp(r, [q[0] for q in v], [q[1] for q in v]))))
        w = lambda t: t if t <= n + 1 else r + (t - r) % (n + 1 - r)
    else: w = lambda t: t
    return lambda t: {k: float(np.interp(w(t), [q[0] for q in v], [q[1] for q in v])) for k, v in c.items()}
