"""弾き・ガードで受けた時・ガードを崩された時の体の動き（肘・膝つき）。python3 guard.py [名前...] で書き出す。
どれも、攻撃が当たった瞬間が 0（構えの途中からではなく、当たった形から始まる）。続けて来ても、その場で 0 から始まり直す。
  parry / parry_b  弾き。続けて弾くと、左→右、右→左を交互に出す（KatanaAnimationHooks.onAction）。弧の向きは ClientSlashFx
  guard_draw       ガードを構える（納刀から。抜きながら 3 で構えに入る）→ そのまま構え続ける
  guard_hold       ガードを構え続ける（抜いている時は、前の動きからここへなめらかにつなぐ。弾き・受けの後も）
  guard_impact     峰に左手を添えて受け、押しこまれて、押し返す
  guard_broken     刀ごと腕を跳ね上げられ、のけぞって後ろへよろける → 前へ崩れてから立て直す（動けないのは guardBreakTicks = 10）
刀が鞘に戻る時刻は ClientDrawState.REACTION_DRAW / BROKEN_DRAW（終わりの時刻と合わせる）。
"""
import sys
import rig
from ougi_shiden import FREE, ONE, TWO, OUT, REST, CLIPS, clip
CLIPS.clear()
END = dict(REST, thru=0, face=0)
CHU = dict(TWO, hip=(0, -.09, .02), yaw=-4, lean=8, twist=-3, hand=(.10, 1.06, .52), pole=(.8, -.6, 0), lpole=(-.8, -.6, 0), blade=(-.04, .42, .91), edge=(0, -.91, .42), look=3)      # 中段
# ---------------------------------------------------------------- 弾き: 低く沈みながら、両手で刀を返して外へ払う。払いきった所でぴたりと止める
clip('parry', '弾き: 両手で刀を返し、左から右上へ鋭く払う', {
  0: dict(TWO, hip=(-.02, -.13, .02), yaw=14, lean=14, twist=9, hand=(-.02, 1.16, .58), pole=(.8, -.5, .1), lpole=(-.8, -.6, 0), blade=(-.62, .52, .58), edge=(.70, .02, .71), rfoot=(.15, 0, .26), lfoot=(-.16, 0, -.24), look=3),
  1: dict(hip=(.03, -.15, .07), yaw=-7, lean=9, twist=-5, hand=(.24, 1.33, .62), blade=(.12, .86, .50), edge=(.86, -.26, .24), rfoot=(.16, 0, .34)),
  2: dict(hip=(.05, -.17, .08), yaw=-20, lean=5, twist=-13, hand=(.38, 1.40, .50), pole=(1, -.4, 0), blade=(.62, .77, .14), edge=(.60, -.60, .53), rfoot=(.16, 0, .36), lfoot=(-.17, 0, -.28)),
  6: dict(hip=(.045, -.16, .075), yaw=-19, lean=5, twist=-12, hand=(.37, 1.39, .50), blade=(.60, .78, .16), edge=(.60, -.60, .53)),
  10: dict(CHU, rfoot=(.15, 0, .32), lfoot=(-.16, 0, -.24)),
  13: dict(CHU, hip=(0, -.07, .01), rfoot=(.13, 0, .20), lfoot=(-.14, 0, -.16)),
  19: END})
clip('parry_b', '弾き: 返す刀で、右から左上へ払う', {
  0: dict(TWO, hip=(.03, -.14, .03), yaw=-15, lean=12, twist=-10, hand=(.36, 1.18, .54), pole=(.9, -.5, 0), lpole=(-.8, -.6, 0), blade=(.58, .55, .60), edge=(-.70, 0, .71), rfoot=(.16, 0, .20), lfoot=(-.16, 0, -.22), look=3),
  1: dict(hip=(-.01, -.16, .08), yaw=4, lean=10, twist=2, hand=(.10, 1.27, .58), blade=(-.10, .86, .50), edge=(-.86, -.26, .24), lfoot=(-.17, .04, .10)),
  2: dict(hip=(-.04, -.18, .09), yaw=15, lean=8, twist=8, hand=(-.08, 1.24, .48), pole=(.9, -.3, .1), blade=(-.68, .72, .16), edge=(-.56, -.63, .53), rfoot=(.17, 0, .08), lfoot=(-.17, 0, .34)),
  6: dict(hip=(-.035, -.17, .085), yaw=14, lean=8, twist=7, hand=(-.07, 1.235, .48), blade=(-.66, .73, .18), edge=(-.56, -.63, .53)),
  10: dict(CHU, rfoot=(.15, 0, .08), lfoot=(-.16, 0, .26)),
  13: dict(CHU, hip=(0, -.07, .01), rfoot=(.13, 0, .06), lfoot=(-.14, .03, .06)),
  19: END})
# ---------------------------------------------------------------- 受け: 刀を横にかざし、左の掌を峰に添える
def brace(h, b): return tuple(h[i] + b[i] * .50 + (0, -.03, -.05)[i] for i in range(3))
def hold(hand, blade, edge=(.12, .10, .98)): return dict(hand=hand, blade=blade, edge=edge, left=brace(hand, blade))
BLOCK = dict(FREE, pole=(.8, -.8, 0), lpole=(-.8, -.8, .1))
STANCE = dict(BLOCK, **hold((.33, 1.28, .56), (-.95, .20, .10)), hip=(0, -.12, .01), yaw=-4, lean=10, twist=-3, rfoot=(.15, 0, .26), lfoot=(-.17, 0, -.30), look=3)
clip('guard_hold', '構え: 刀を横にかざし、峰に左手を添えて構え続ける', {0: dict(STANCE)}, hold=44)
clip('guard_draw', '構え: 鞘から抜きざまに刀を横にかざし、峰に左手を添えて構え続ける', {
  0: dict(OUT, slide=5, hip=(0, -.08, 0), yaw=10, lean=13, twist=6, rfoot=(.13, 0, .10), lfoot=(-.14, 0, -.14), look=3, blade=(-.35, -.3, -.88), edge=(0, 1, -.2), hand=(-.10, .98, .52)),
  1: dict(ONE, hip=(0, -.12, .03), yaw=5, lean=13, twist=3, hand=(.12, 1.12, .66), pole=(.8, -.6, 0), blade=(-.96, .04, -.28), edge=(.05, .90, .42)),
  2: dict(BLOCK, **hold((.31, 1.27, .64), (-.96, .16, .04)), hip=(0, -.14, .05), yaw=-3, lean=13, twist=-2, rfoot=(.15, .04, .24), lfoot=(-.16, 0, -.26)),
  4: dict(**hold((.34, 1.29, .57), (-.95, .21, .10)), hip=(0, -.125, .015), yaw=-4, lean=10.5, twist=-3, rfoot=(.15, 0, .26), lfoot=(-.17, 0, -.30)),
  7: dict(STANCE)}, hold=44)
clip('guard_impact', '受け: 峰に手を添えて受け止め、押しこまれて踏みこたえ、押し返す', {
  0: dict(BLOCK, **hold((.34, 1.30, .56), (-.95, .22, .10)), hip=(0, -.10, .02), yaw=-4, lean=9, twist=-3, rfoot=(.15, 0, .30), lfoot=(-.16, 0, -.24), look=3),
  1: dict(**hold((.36, 1.26, .42), (-.93, .30, -.04)), hip=(0, -.17, -.06), yaw=-9, lean=-3, twist=-6, look=0),
  2: dict(**hold((.37, 1.23, .37), (-.92, .32, -.08)), hip=(.01, -.21, -.10), yaw=-11, lean=-6, twist=-7, rfoot=(.15, 0, .26), lfoot=(-.17, 0, -.32)),
  4: dict(**hold((.36, 1.22, .38), (-.93, .30, -.04)), hip=(.01, -.22, -.10), yaw=-10, lean=-3, twist=-7, rfoot=(.15, 0, .24), lfoot=(-.17, 0, -.34)),
  # 押し返す
  7: dict(**hold((.33, 1.32, .60), (-.95, .20, .12)), hip=(0, -.13, .03), yaw=-3, lean=13, twist=-2, look=3),
  10: dict(**hold((.33, 1.28, .56), (-.95, .20, .10)), hip=(0, -.12, .01), yaw=-4, lean=10, twist=-3, rfoot=(.15, 0, .24), lfoot=(-.17, 0, -.34)),
  13: dict(CHU, grip=.5, hip=(0, -.08, 0), rfoot=(.13, 0, .18), lfoot=(-.14, 0, -.22)),
  19: END})
# ---------------------------------------------------------------- 崩し
clip('guard_broken', '崩し: 腕ごと跳ね上げられてのけぞり、よろけて前へ崩れ、立て直す', {
  0: dict(BLOCK, hand=(.38, 1.40, .46), blade=(-.60, .74, .30), edge=(.45, .02, .89), left=(-.30, 1.36, .54), hip=(0, -.10, -.02), yaw=-8, lean=-4, twist=-6, rfoot=(.15, 0, .28), lfoot=(-.16, 0, -.22), look=6),
  1: dict(hip=(.02, -.10, -.10), yaw=-20, lean=-18, twist=-13, hand=(.60, 1.60, .02), pole=(1, -.2, -.3), blade=(.32, .90, -.30), edge=(-.2, .35, .91), left=(-.66, 1.38, .28), lpole=(-.8, -.4, -.4), lfoot=(-.18, .07, -.34), look=16),
  3: dict(hip=(.04, -.14, -.20), yaw=-29, lean=-30, twist=-18, hand=(.56, 1.56, -.42), blade=(.66, .48, -.58), edge=(-.3, .87, .38), left=(-.74, 1.32, .08), rfoot=(.15, .02, .20), lfoot=(-.20, 0, -.52), look=22),
  # 踏みとどまれず、もう一歩よろける
  6: dict(hip=(.03, -.17, -.26), yaw=-24, lean=-22, twist=-14, hand=(.62, 1.38, -.36), blade=(.74, .10, -.66), edge=(-.1, .99, .04), left=(-.72, 1.18, .06), rfoot=(.17, .08, -.06), lfoot=(-.20, 0, -.54), look=14),
  8: dict(hip=(.02, -.20, -.26), yaw=-10, lean=-2, twist=-6, hand=(.62, 1.10, -.02), pole=(.9, -.4, -.4), blade=(.66, -.40, -.10), edge=(-.35, -.75, .55), left=(-.60, .98, .20), rfoot=(.18, 0, -.18), lfoot=(-.19, 0, -.54), look=4),
  # 前へ崩れ、切っ先が落ちる
  11: dict(hip=(0, -.27, -.18), yaw=6, lean=32, twist=5, hand=(.44, .74, .30), pole=(.8, -.3, -.6), blade=(.30, -.50, .81), edge=(0, -.85, -.52), left=(-.42, .72, .34), lpole=(-.8, -.3, -.5), rfoot=(.17, 0, .14), lfoot=(-.18, 0, -.46), look=-6),
  15: dict(hip=(0, -.24, -.13), yaw=5, lean=28, twist=4, hand=(.44, .78, .30), blade=(.24, -.46, .85), edge=(0, -.88, -.47), left=(-.40, .76, .32), rfoot=(.16, 0, .16), lfoot=(-.17, 0, -.40), look=0),
  # 立て直す
  19: dict(hip=(0, -.10, -.04), yaw=1, lean=11, twist=1, hand=(.40, .90, .38), pole=(.8, -.5, -.3), blade=(.08, .10, .99), edge=(0, -.99, .10), left=(-.38, .80, .16), rfoot=(.14, 0, .12), lfoot=(-.14, 0, -.20), look=4),
  25: END})
if __name__ == '__main__':
    for n, (d, k, end, loop) in CLIPS.items():
        if len(sys.argv) > 1 and n not in sys.argv[1:]: continue
        print(n); rig.write(n, d + '（肘・膝つき。tools/player_anim/guard.py）', rig.animate(k, steady=True), end, end, loop)
