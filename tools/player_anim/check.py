"""tick の間の動きの乱れを調べる: 角度を直線でつないだ時の向きと、最短で回した時の向きの差（度）"""
import sys, numpy as np, rig
from scipy.spatial.transform import Rotation as R, Slerp
for n in sys.argv[1:]:
    at = rig.load(n); e = max(t for t in range(200) if at(t) != at(t - 1)) if at(0) else 0; low = 0
    for t in range(e):
        for p in ('rightArm', 'leftArm', 'rightItem', 'rightLeg', 'leftLeg', 'head'):
            f = lambda x: R.from_matrix(rig.FK(at(x)).rot(p)); a, b, m = f(t), f(t + 1), f(t + .5)
            d = np.degrees((Slerp([0, 1], R.concatenate([a, b]))(.5).inv() * m).magnitude()); w = np.degrees((a.inv() * b).magnitude())
            if d > 14: print(f'{n} t{t}-{t+1} {p} ずれ{d:.0f} 回転量{w:.0f}')
        for x in (t, t + .25, t + .5, t + .75):
            fk = rig.FK(at(x)); low = min([low] + [fk.limb(l, (a, 12, b), True)[1] for l in rig.LEG for a in (-2, 2) for b in (-2, 2)])
    print(n, '終わり', e, '足の一番低い所 %.2f' % low)
