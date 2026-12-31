"""冥糸の技・奥義の体の動き（肘・膝つき）。python3 ougi_meishi.py [名前...] で書き出す。
時刻は、それぞれの筋書き（MeishiTechs / YomigaeriManager / MagatsuPlan）と合わせる。
"""
import math, sys
import rig, ougi_shiden as S
from ougi_shiden import clip, at, spun, REST, GRIP, OUT, FREE, ONE, TWO, UP2, FRONT, LOW, CLIPS
from moves import STOP_R
CLIPS.clear()
END = dict(REST, thru=0, face=0)
PALM = dict(lsaya=0, lpole=(-.9, .2, 0))
# ================================================================ 1. 蜘蛛陣
clip('kumojin_cast', '冥糸・蜘蛛陣: 柄に手を掛けたまま身を沈め、左手を地に突いて巣を張る（手が着くのは 4）', {
  0: dict(LOW, hip=(0, -.08, 0), yaw=8, lean=10, twist=5, rfoot=(.15, 0, .20), lfoot=(-.15, 0, -.18), look=2),
  2: dict(GRIP, lsaya=0, hip=(0, -.10, .02), yaw=-4, lean=12, twist=-2, left=(-.30, 1.50, .44), lpole=(-.9, -.3, .1), rfoot=(.17, 0, .28), lfoot=(-.17, 0, -.28), look=0),
  4: dict(GRIP, **{**PALM, 'left': (-.24, .15, .54)}, hip=(0, -.44, .04), yaw=-14, lean=54, twist=-7, rfoot=(.18, 0, .30), lfoot=(-.18, 0, -.36), look=4),
  5: dict(hip=(0, -.47, .04), lean=58, left=(-.24, .10, .54)),
  12: dict(GRIP, **{**PALM, 'left': (-.24, .11, .54)}, hip=(0, -.45, .04), yaw=-13, lean=56, twist=-7, rfoot=(.18, 0, .30), lfoot=(-.18, 0, -.36), look=6),
  17: dict(GRIP, lsaya=1, hip=(0, -.18, .02), yaw=12, lean=18, twist=7, rfoot=(.16, 0, .24), lfoot=(-.16, 0, -.26), look=2),
  24: END})
WIDE = dict(rfoot=(.18, 0, .28), lfoot=(-.18, 0, -.28))      # 蜘蛛のように低く、脚を開いた構え
clip('kumojin_counter', '蜘蛛陣の反撃: 巣の震えに向き直り、低い構えから三太刀を浴びせて袈裟に断つ（当たり 0・2・4・6）', {
  0: dict(ONE, **WIDE, hip=(-.02, -.24, .02), yaw=30, lean=24, twist=17, hand=(-.20, .96, .44), pole=(.7, -.3, .3), blade=(-.93, -.12, -.34), edge=(-.34, 0, .93), look=2),
  1: dict(yaw=2, lean=17, twist=0, hand=(.24, 1.10, .72), pole=(.8, -.6, 0), blade=(.10, .05, .99), edge=(.99, 0, -.10), rfoot=(.18, 0, .42)),
  2: dict(hip=(.03, -.20, .08), yaw=-24, lean=8, twist=-16, hand=(.55, 1.26, .34), pole=(.9, -.4, -.2), blade=(.92, .34, .12), edge=(-.25, .90, -.30)),
  3: dict(yaw=2, lean=16, twist=0, hand=(.12, 1.20, .66), pole=(.8, -.6, -.1), blade=(.10, .20, .97), edge=(-.70, -.70, .1)),
  4: dict(hip=(-.02, -.25, .10), yaw=29, lean=24, twist=18, hand=(-.20, .88, .48), pole=(.6, -.2, .5), blade=(-.80, -.42, .43), edge=(-.1, .75, .65), lfoot=(-.18, .03, -.24)),
  5: dict(hip=(.01, -.16, .10), yaw=4, lean=12, twist=0, hand=(.14, 1.24, .66), pole=(.8, -.6, -.1), blade=(.05, .24, .97), edge=(.72, .69, 0)),
  6: dict(hip=(.02, -.07, .08), yaw=-20, lean=-6, twist=-14, hand=(.36, 1.76, .18), pole=(1, -.2, .1), blade=(.25, .75, -.60), edge=(.1, .60, .80), rfoot=(.17, .08, .48), lfoot=(-.18, 0, -.24)),
  # 締めの袈裟
  7: dict(hip=(.0, -.20, .17), yaw=4, lean=22, twist=2, hand=(.12, 1.22, .78), pole=(.8, -.6, -.1), blade=(.06, .15, .98), edge=(-.35, -.92, .15), rfoot=(.17, 0, .60), lfoot=(-.18, 0, -.32)),
  8: dict(hip=(-.02, -.31, .18), yaw=31, lean=34, twist=19, hand=(-.20, .76, .56), pole=(.6, -.3, .4), blade=(-.55, -.55, .63), edge=(-.45, -.45, -.77)),
  12: dict(hip=(-.02, -.29, .17), yaw=29, lean=31, twist=18, hand=(-.21, .78, .54), blade=(-.58, -.52, .63), edge=(-.45, -.45, -.77), rfoot=(.17, 0, .60), lfoot=(-.18, 0, -.32)),
  **at(16, FRONT), 18: dict(FRONT[2], rfoot=(.15, .04, .40)), 22: dict(FRONT[6], rfoot=(.14, 0, .24), lfoot=(-.15, 0, -.24)), 27: END})
clip('kumojin_counter_b', '蜘蛛陣の反撃: 斬り上げから左右に薙ぎ、引き絞った突きで貫く（当たり 0・2・4・6）', {
  0: dict(ONE, **WIDE, hip=(-.02, -.28, .03), yaw=28, lean=30, twist=17, hand=(-.18, .80, .50), pole=(.7, -.3, .3), blade=(-.72, -.55, .42), edge=(.25, .40, .88), look=2),
  1: dict(hip=(0, -.18, .06), yaw=4, lean=14, twist=1, hand=(.16, 1.24, .70), pole=(.8, -.6, -.1), blade=(.05, .24, .97), edge=(.72, .69, 0), rfoot=(.18, 0, .40)),
  2: dict(hip=(.03, -.14, .08), yaw=-22, lean=2, twist=-15, hand=(.53, 1.50, .32), pole=(1, -.4, 0), blade=(.86, .50, .05), edge=(-.10, .10, .99)),
  3: dict(hip=(.01, -.18, .08), yaw=2, lean=13, twist=0, hand=(.22, 1.18, .70), pole=(.8, -.6, 0), blade=(.12, .08, .99), edge=(-.99, 0, .12)),
  4: dict(hip=(-.02, -.23, .08), yaw=30, lean=20, twist=18, hand=(-.24, 1.02, .44), pole=(.6, -.2, .5), blade=(-.98, -.04, .12), edge=(.05, .60, .80), lfoot=(-.18, .03, -.26)),
  5: dict(hip=(.0, -.21, .04), yaw=0, lean=14, twist=-2, hand=(.30, 1.12, .60), pole=(.8, -.5, -.2), blade=(.10, .05, .99), edge=(.90, -.42, -.1)),
  6: dict(hip=(.02, -.22, -.08), yaw=-34, lean=10, twist=-16, hand=(.42, 1.10, -.08), pole=(.8, 0, -.6), blade=(-.04, .05, .99), edge=(.35, -.93, .05), rfoot=(.17, .08, .24), lfoot=(-.18, 0, -.30)),
  # 締めの突き
  7: dict(hip=(0, -.25, .22), yaw=28, lean=21, twist=14, hand=(.10, 1.22, 1.06), pole=(.8, -.6, 0), blade=(0, .02, 1), edge=(0, -1, .02), rfoot=(.17, 0, .64), lfoot=(-.18, 0, -.34)),
  8: dict(hip=(0, -.27, .24), yaw=31, lean=22, twist=15, hand=(.09, 1.21, 1.10)),
  12: dict(hip=(0, -.25, .21), yaw=27, lean=19, twist=13, hand=(.10, 1.21, 1.02), blade=(0, .03, 1), edge=(0, -1, .03), rfoot=(.17, 0, .62), lfoot=(-.18, 0, -.34)),
  **at(16, FRONT), 18: dict(FRONT[2], rfoot=(.15, .04, .40)), 22: dict(FRONT[6], rfoot=(.14, 0, .24), lfoot=(-.15, 0, -.24)), 27: END})
clip('kumojin_cut', '蜘蛛陣: 飛び道具を、振り向きざまの一太刀で斬り上げる（当たり 1）', {
  0: dict(ONE, **WIDE, hip=(-.01, -.16, 0), yaw=22, lean=18, twist=13, hand=(-.14, .92, .52), pole=(.7, -.4, .2), blade=(-.75, -.45, .48), edge=(.25, .50, .83), look=4),
  1: dict(hip=(.01, -.10, .04), yaw=0, lean=6, twist=-1, hand=(.18, 1.38, .66), pole=(.9, -.5, 0), blade=(.10, .50, .86), edge=(.60, .66, -.45)),
  2: dict(hip=(.02, -.08, .05), yaw=-20, lean=-2, twist=-15, hand=(.48, 1.68, .28), pole=(1, -.4, 0), blade=(.62, .76, -.12), edge=(0, -.15, -.98), rfoot=(.17, 0, .30), look=8),
  4: dict(yaw=-22, twist=-16, hand=(.50, 1.70, .22), blade=(.62, .74, -.24), edge=(-.1, -.25, -.96)),
  11: dict(hip=(.02, -.10, .05), yaw=-20, lean=0, twist=-14, hand=(.49, 1.66, .24), blade=(.62, .75, -.20), edge=(-.1, -.2, -.97), rfoot=(.17, 0, .30), lfoot=(-.18, 0, -.28), look=6),
  **at(16, FRONT), 27: END})

# ================================================================ 2. 黄泉刃（横薙ぎの時刻。抜くのは 11、弧 13〜15.5、黒い斬撃 14。抜いたまま終わる）
DEEP = dict(rfoot=(.15, 0, .36), lfoot=(-.17, 0, -.40))
clip('yomiyaiba', '冥糸・黄泉刃: 背を見せるほど体をひねって死の気を溜め、大きく踏み込んで真一文字に抜き打つ', {
  0: dict(LOW, hip=(0, -.12, -.02), yaw=20, lean=18, twist=10, rfoot=(.14, 0, .26), lfoot=(-.15, 0, -.24), look=2),
  4: dict(LOW, **DEEP, hip=(-.02, -.28, -.08), yaw=44, lean=31, twist=19, look=-2),
  6: dict(LOW, hip=(-.03, -.31, -.10), yaw=49, lean=34, twist=21), 7: dict(LOW, yaw=48, lean=35.2), 8: dict(LOW, yaw=50.5, lean=34.6), 9: dict(LOW, yaw=49.5, lean=36.4),
  10: dict(LOW, **DEEP, hip=(-.03, -.35, -.13), yaw=53, lean=37, twist=22, look=-4),
  11: dict(LOW, **DEEP, slide=3, hip=(-.02, -.34, -.08), yaw=52, lean=37, twist=21),
  12: dict(ONE, hip=(0, -.31, .06), yaw=42, lean=32, twist=16, hand=(-.08, .98, .60), pole=(.8, -.5, .2), blade=(-.76, -.10, -.64), edge=(-.1, .95, -.2), rfoot=(.15, .08, .56), lfoot=(-.17, 0, -.42), look=0),
  13: dict(hip=(.01, -.30, .20), yaw=18, lean=26, twist=6, hand=(.00, 1.04, .76), pole=(.8, -.6, .1), blade=(-.95, .0, .30), edge=(.30, .1, .95), rfoot=(.15, 0, .74), lfoot=(-.17, 0, -.36)),
  14: dict(hip=(.02, -.30, .23), yaw=-5, lean=20, twist=-6, hand=(.28, 1.08, .80), pole=(.8, -.6, 0), blade=(.02, .04, 1), edge=(1, 0, -.02)),
  15: dict(reach=.8, az=36, el=-3, hip=(.04, -.30, .24), yaw=-13, lean=17, twist=-11, hand=(.56, 1.12, .56), pole=(.6, -.8, -.2), blade=(.62, .06, .78), edge=(.78, 0, -.62)),
  # 腕を伸ばしきった所で、ぴたりと止める
  16: dict(STOP_R, hip=(.05, -.31, .24), yaw=-20, lean=15, twist=-16, hand=(.60, 1.13, .42)),
  # 残心: うつむき、斬った敵が死ぬのを背で待つ
  22: dict(STOP_R, hip=(.05, -.325, .24), yaw=-20, lean=16.5, twist=-16, look=-12),
  32: dict(STOP_R, hip=(.05, -.315, .235), yaw=-20, lean=17, twist=-16, hand=(.60, 1.13, .42), rfoot=(.15, 0, .74), lfoot=(-.17, 0, -.36), look=-14),
  # ゆっくり立ち上がり、刀を下げる
  42: dict(ONE, hip=(.02, -.12, .10), yaw=-12, lean=7, twist=-7, hand=(.48, .92, .30), pole=(.8, -.6, -.3), blade=(.45, -.20, .87), edge=(-.1, -.97, -.2), rfoot=(.13, .05, .32), lfoot=(-.14, 0, -.20), look=0),
  50: END})

# ================================================================ 3. 黄泉蜘蛛: 地の底から掬い上げるように左手を上げて、子蜘蛛を呼ぶ
clip('yomigumo_cast', '冥糸・黄泉蜘蛛: 身を沈めて左手を地に這わせ、糸を引くように掬い上げて子蜘蛛を呼ぶ', {
  0: dict(LOW, hip=(0, -.10, 0), yaw=8, lean=14, twist=5, rfoot=(.15, 0, .20), lfoot=(-.15, 0, -.20), look=2),
  3: dict(GRIP, lsaya=0, hip=(0, -.34, .03), yaw=4, lean=42, twist=3, left=(-.04, .44, .56), lpole=(-.9, .1, .1), rfoot=(.18, 0, .26), lfoot=(-.18, 0, -.30), look=0),
  6: dict(GRIP, lsaya=0, hip=(0, -.35, .03), yaw=-14, lean=40, twist=-8, left=(-.44, .40, .52), lpole=(-.9, .1, 0), look=-4),
  12: dict(GRIP, lsaya=0, hip=(0, -.10, .02), yaw=-20, lean=4, twist=-12, left=(-.40, 1.40, .62), lpole=(-.9, -.4, 0), look=8),
  17: dict(GRIP, lsaya=0, hip=(0, -.07, .02), yaw=-18, lean=0, twist=-11, left=(-.40, 1.50, .56), lpole=(-.9, -.4, 0), rfoot=(.17, 0, .22), lfoot=(-.17, 0, -.24), look=10),
  21: dict(GRIP, lsaya=1, hip=(0, -.10, .02), yaw=8, lean=12, twist=5, rfoot=(.14, 0, .16), lfoot=(-.14, 0, -.16), look=2),
  27: END})

# ================================================================ 鎖蛇・水蛟ノ匣（ムービー。client/mizuchi/MizuchiSpring の時刻: 手が着く 22、水の蛇が昇る 53〜、匣が完成する 102、脇へ動かす 112、終わり 142）
# 口寄せのように: 親指を噛み、印を結び、跳び上がるように伸びてから、片膝をついて深く屈み、左の掌を地に叩きつける。匣が完成するまで手は地に付けたまま
KNEEL = dict(hip=(.02, -.60, .10), yaw=-15, roll=0, lean=37, twist=-10, left=(-.12, .06, .65), lpole=(-.9, .1, .1), rfoot=(.22, 0, .40), lfoot=(-.18, .08, -.28))
SHEATHED = dict(FREE, blade=(.2, -.2, .96), edge=(0, -.98, -.2), pole=(.8, -.4, -.4))       # 刀は鞘の中（右手も空いている）
for nm in ('mizuchi_cast', 'mizuchi_cast_drawn'):
    dr = nm.endswith('drawn')
    R = dict(FREE, hand=(.42, .86, .16), pole=(.8, -.5, -.4), blade=(.22, -.34, .91), edge=(0, -.93, -.35)) if dr else dict(SHEATHED, hand=(.38, .80, .06))
    BACK = dict(R, hand=(.52, .62, -.10), pole=(.8, .3, -.6), blade=(.30, .02, -.95), edge=(0, -.99, 0)) if dr else dict(R, hand=(.30, .45, .46), pole=(.9, .2, -.2))     # 屈む時: 刀は後ろへ引く／右手は膝に置く
    seal = lambda x, y, z, up: dict(R, left=(x, y, z), lpole=(-.9, -.4, -.1)) if dr else dict(R, left=(x - .03, y, z), lpole=(-.9, -.4, -.1), hand=(x + .07, y + up, z + .02), pole=(.9, -.4, -.1))
    K = {
      0: dict(R, hip=(0, -.03, 0), yaw=0, lean=3, twist=0, left=(-.38, .82, .08), lpole=(-.7, -.4, -.5), rfoot=(.13, 0, .06), lfoot=(-.13, 0, -.06), look=2),
      # 親指を噛む
      4: dict(R, hip=(0, -.06, 0), yaw=-4, lean=5, twist=-3, left=(-.06, 1.56, .30), lpole=(-.9, -.5, 0), rfoot=(.17, 0, .10), lfoot=(-.17, 0, -.10), look=-6),
      6: dict(R, hip=(0, -.06, 0), yaw=-2, lean=4, twist=-2, left=(-.10, 1.53, .33), lpole=(-.9, -.5, 0), look=0),
      # 印を結ぶ
      9: dict(seal(-.02, 1.22, .42, .02), hip=(0, -.10, 0), yaw=0, lean=8, twist=0, look=-4), 11: dict(seal(-.02, 1.30, .38, -.08), hip=(0, -.09, 0), lean=7),
      13: dict(seal(0, 1.18, .42, .08), hip=(0, -.11, 0), lean=9), 15: dict(seal(-.02, 1.32, .38, 0), hip=(0, -.12, .01), lean=10, look=-8),
      # 伸び上がって、手を振りかぶる
      18: dict(R, hip=(0, .10, .03), yaw=14, lean=-8, twist=8, left=(-.34, 1.98, .06), lpole=(-.9, -.2, -.3), rfoot=(.17, .14, .16), lfoot=(-.17, .12, -.14), look=6),
      20: dict(BACK, hip=(.01, -.24, .08), yaw=0, lean=20, twist=0, left=(-.26, 1.06, .62), lpole=(-.9, -.2, .1), rfoot=(.21, .06, .34), lfoot=(-.18, .07, -.22), look=2),
      # 片膝をついて、掌を地に叩きつける
      22: dict(BACK, **KNEEL, look=10),
      23: dict(BACK, **{**KNEEL, 'hip': (.02, -.62, .10), 'lean': 40}, look=12),
      27: dict(BACK, **KNEEL, look=8),
      34: dict(BACK, **{**KNEEL, 'lean': 36.4}, look=8)}
    for t in range(38, 101, 1):          # 地から水を引き上げる力に、押さえた腕と肩が震える。だんだん顔を上げて、匣を見る
        g = min(1, (t - 37) / 10) * (.35 + .65 * (t - 38) / 62); w = lambda f, q=0: g * math.sin(t * f + q); u = max(0, min(1, (t - 54) / 22)); u = u * u * (3 - 2 * u)
        K[t] = dict(BACK, **{**KNEEL, 'hip': (.02, -.60 + .005 * w(2.3), .10), 'lean': 36.5 + .7 * w(2.1, 1), 'twist': -10 + .6 * w(1.7), 'yaw': -15}, look=8 - 36 * u)
    K.update({
      # 完成する瞬間、もう一度深く押しこむ
      102: dict(BACK, **{**KNEEL, 'hip': (.02, -.625, .11), 'lean': 41}, look=-24),
      105: dict(BACK, **{**KNEEL, 'hip': (.02, -.60, .10), 'lean': 37}, look=-30), 110: dict(BACK, **KNEEL, look=-30),
      # 上体を起こしながら、前の足に乗って立ち上がる
      117: dict(BACK, hip=(.03, -.46, .20), yaw=-6, lean=16, twist=-4, left=(-.26, .66, .52), lpole=(-.9, -.2, 0), rfoot=(.20, 0, .40), lfoot=(-.18, .05, -.20), look=-18),
      124: dict(R, hip=(.03, -.18, .18), yaw=6, lean=5, twist=3, left=(-.24, 1.22, .62), lpole=(-.9, -.4, 0), rfoot=(.18, 0, .32), lfoot=(-.16, .03, -.02), look=-10),
      130: dict(R, hip=(.02, -.09, .12), yaw=12, lean=3, twist=7, left=(-.04, 1.34, .56), lpole=(-.8, -.6, 0), rfoot=(.17, 0, .24), lfoot=(-.15, 0, .02), look=0),
      141: dict(R, hip=(0, -.03, .08), yaw=0, lean=2, twist=0, left=(-.40, .80, .04), lpole=(-.6, -.3, -.7), rfoot=(.13, 0, .14), lfoot=(-.13, 0, .02), look=2) if dr else dict(END, blade=(.2, -.2, .96), edge=(0, -.98, -.2))})
    clip(nm, '鎖蛇・水蛟ノ匣: 親指を噛んで印を結び、片膝をついて左の掌を地に叩きつけ、水を呼んで一つの匣に固める' + ('（刀を抜いたまま、片手で印を結ぶ）' if dr else ''), K)

# ================================================================ 鎖蛇・水蛟ノ牙（combat/MizuchiFangManager: 溜め 0〜32、放つ 32、終わり 54）
# 左手を胸の前に構え、震えながら力を溜めて水を集め、掌底で突き出して、渦巻く水の牙を飛ばす。_fp は自分の一人称（手が見えるよう高い所に）
for nm in ('mizuchi_fang', 'mizuchi_fang_drawn', 'mizuchi_fang_fp', 'mizuchi_fang_drawn_fp'):
    dr, fp = 'drawn' in nm, nm.endswith('_fp'); up, out = (.24, .10) if fp else (0, 0)
    R = dict(FREE, hand=(.46, .84, .04), pole=(.8, -.3, -.6), blade=(.30, -.20, .93), edge=(0, -.97, -.2)) if dr else dict(GRIP)
    R = {k: v for k, v in R.items() if k not in ('left', 'lpole', 'lsaya')}
    H = lambda x, y, z: dict(left=(x - (.10 if fp else 0), y + up, z + out), lpole=(-.9, -.5, -.1))
    WIDE_ = dict(rfoot=(.20, 0, -.20), lfoot=(-.20, 0, .22))
    K = {
      0: dict(R, lsaya=0, hip=(0, -.04, 0), yaw=0, lean=4, twist=0, left=(-.38, .84, .10), lpole=(-.8, -.4, -.4), rfoot=(.15, 0, -.06), lfoot=(-.15, 0, .06), look=0),
      6: dict(R, lsaya=0, hip=(0, -.14, -.02), yaw=6, lean=8, twist=3, **H(-.05, 1.14, .46), **WIDE_, look=0)}
    for t in range(8, 30, 1):
        g = (t - 7) / 22; g2 = .25 + .75 * g; w = lambda f, q=0: g2 * math.sin(t * f + q)
        K[t] = dict(R, lsaya=0, hip=(.006 * w(2.4), -.15 - .13 * g + .007 * w(2.7, 1), -.03 - .07 * g), yaw=6 + 14 * g + .9 * w(1.9), lean=9 + 8 * g + 1.0 * w(2.2, 2), twist=3 + 8 * g,
                    **H(-.05 + .016 * w(2.9), 1.14 - .06 * g + .018 * w(2.5, 1), .45 - .10 * g + .012 * w(3.1, 2)), **WIDE_, look=-2 + 1.2 * w(2.0))
    K.update({
      31: dict(R, lsaya=0, hip=(0, -.30, -.12), yaw=22, lean=17, twist=12, **H(-.09, 1.06, .30), **WIDE_, look=-2),
      # 掌底で突き出す
      33: dict(R, lsaya=0, hip=(0, -.24, .16), yaw=-20, lean=15, twist=-12, **H(-.06, 1.20, .92), rfoot=(.20, 0, -.26), lfoot=(-.20, 0, .40), look=0),
      35: dict(R, lsaya=0, hip=(0, -.22, .11), yaw=-22, lean=9, twist=-13, **H(-.08, 1.24, .84), look=0),
      42: dict(R, lsaya=0, hip=(0, -.21, .12), yaw=-20, lean=10, twist=-12, **H(-.08, 1.21, .84), rfoot=(.20, 0, -.26), lfoot=(-.20, 0, .40), look=0),
      54: dict(R, lsaya=0, hip=(0, -.04, .02), yaw=0, lean=3, twist=0, left=(-.40, .80, .04), lpole=(-.6, -.3, -.7), rfoot=(.14, 0, .04), lfoot=(-.14, 0, .06), look=0) if dr else END})
    clip(nm, '鎖蛇・水蛟ノ牙: 左手を胸の前に構え、震えながら水を集めて、掌底で渦の牙を撃ち出す' + ('（刀を抜いたまま）' if dr else '') + ('（一人称）' if fp else ''), K)

# ================================================================ 鎖蛇・水蛟ノ息吹（combat/MizuchiBreathManager: 取り込む 0〜26、蒸気が噴く 26、終わり 46）
# 両腕を開いて胸を張り、深く吸いこみながら腕を腹の前へ集めて沈み、蒸気と一緒に拳を開いて胸を張る
for nm in ('mizuchi_breath', 'mizuchi_breath_drawn'):
    dr = nm.endswith('drawn')
    R = lambda x, y, z, blade=(.30, -.30, .90): dict(FREE, hand=(x, y, z), pole=(.8, -.4, -.5), blade=blade, edge=(0, -.95, -.3))
    L = lambda x, y, z: dict(left=(x, y, z), lpole=(-.8, -.4, -.5))
    FEET = dict(rfoot=(.22, 0, .04), lfoot=(-.22, 0, .02))
    K = {
      0: dict(R(.38, .82, .08), **L(-.38, .82, .08), hip=(0, -.03, 0), yaw=0, lean=3, twist=0, rfoot=(.14, 0, .03), lfoot=(-.14, 0, -.03), look=0),
      # 腕を開いて、胸いっぱいに吸う
      8: dict(R(.74, 1.24, -.06, (.75, .25, .60)), **L(-.74, 1.24, -.06), hip=(0, -.05, .02), yaw=0, lean=-11, twist=0, **FEET, look=-18),
      14: dict(R(.70, 1.18, .10, (.70, .15, .70)), **L(-.70, 1.18, .10), hip=(0, -.09, .01), yaw=0, lean=-7, twist=0, **FEET, look=-12)}
    for t in range(18, 25):             # 腹の前へ集めて沈む。体の中で沸き立って、震える
        g = (t - 17) / 7; w = lambda f, q=0: g * math.sin(t * f + q)
        K[t] = dict(R(.40 - .10 * g, 1.10 - .12 * g + .012 * w(2.7), .26 + .06 * g, (.25, -.20, .95)), **L(-.40 + .10 * g, 1.10 - .12 * g + .012 * w(2.4, 1), .26 + .06 * g),
                    hip=(.005 * w(2.9), -.16 - .12 * g, -.02), yaw=0, lean=8 + 12 * g + .8 * w(2.2), twist=.8 * w(1.9), **FEET, look=4 + 8 * g)
    K.update({
      # 蒸気が噴く: 拳を開いて、胸を張る
      27: dict(R(.62, .84, -.20, (.45, -.40, .80)), **L(-.62, .84, -.20), hip=(0, -.10, .05), yaw=0, lean=-10, twist=0, **FEET, look=-16),
      30: dict(R(.58, .84, -.14, (.45, -.45, .77)), **L(-.58, .84, -.14), hip=(0, -.12, .04), yaw=0, lean=-5, twist=0, **FEET, look=-6),
      37: dict(R(.54, .84, -.08, (.40, -.45, .80)), **L(-.54, .84, -.08), hip=(0, -.12, .02), yaw=0, lean=1, twist=0, **FEET, look=0),
      46: dict(R(.42, .80, .06), **L(-.40, .80, .04), hip=(0, -.03, 0), yaw=0, lean=2, twist=0, rfoot=(.13, 0, .03), lfoot=(-.13, 0, -.02), look=0) if dr else dict(END, blade=(.2, -.2, .96), edge=(0, -.98, -.2))})
    clip(nm, '鎖蛇・水蛟ノ息吹: 両腕を開いて水を深く吸いこみ、腹の前へ集めて沸かし、蒸気とともに胸を張る' + ('（刀を抜いたまま）' if dr else ''), K)

# ================================================================ 鎖蛇・水蛟ノ慈雨（combat/MizuchiRainManager: 集める 0〜22、水の蛇が昇る 22、終わり 44）
# 左手で足もとの水を掬い上げ、頭の上に掲げて玉にする。身を沈めて溜め、伸び上がって空へ放ち、降りだした雨を見上げる
for nm in ('mizuchi_rain', 'mizuchi_rain_drawn'):
    dr = nm.endswith('drawn')
    R = dict(FREE, hand=(.46, .82, .02), pole=(.8, -.3, -.6), blade=(.35, -.35, .87), edge=(0, -.93, -.35)) if dr else dict(GRIP)
    R = {k: v for k, v in R.items() if k not in ('left', 'lpole', 'lsaya')}
    UPL = lambda x, y, z: dict(left=(x, y, z), lpole=(-1, .1, -.1))
    FEET = dict(rfoot=(.18, 0, .12), lfoot=(-.18, 0, -.10))
    K = {
      0: dict(R, lsaya=0, hip=(0, -.04, 0), yaw=4, lean=5, twist=2, left=(-.40, .80, .08), lpole=(-.8, -.4, -.4), rfoot=(.14, 0, .06), lfoot=(-.14, 0, -.06), look=0),
      # 掬う
      5: dict(R, lsaya=0, hip=(0, -.30, .02), yaw=-6, lean=30, twist=-4, left=(-.34, .46, .50), lpole=(-.9, .1, .1), **FEET, look=6),
      9: dict(R, lsaya=0, hip=(0, -.16, .03), yaw=-10, lean=8, twist=-6, left=(-.50, 1.26, .56), lpole=(-.9, -.3, 0), **FEET, look=-10),
      13: dict(R, lsaya=0, hip=(0, -.05, .01), yaw=-6, lean=-5, twist=-4, **UPL(-.42, 1.80, .06), **FEET, look=-34)}
    for t in range(15, 20):         # 集まる水の重みに、震えて耐える
        g = (t - 14) / 5; w = lambda f, q=0: g * math.sin(t * f + q)
        K[t] = dict(R, lsaya=0, hip=(.005 * w(2.6), -.06 - .07 * g + .006 * w(2.9, 1), .01), yaw=-6 + .8 * w(1.9), lean=-5 + .6 * w(2.2), twist=-4, **UPL(-.42 + .010 * w(2.8), 1.78 - .05 * g + .010 * w(2.4, 1), .06), **FEET, look=-34)
    K.update({
      20: dict(R, lsaya=0, hip=(0, -.20, 0), yaw=-2, lean=2, twist=-2, **UPL(-.46, 1.60, .10), **FEET, look=-28),
      # 空へ放つ
      22: dict(R, lsaya=0, hip=(0, .02, .02), yaw=-12, lean=-9, twist=-8, **UPL(-.36, 1.94, .0), rfoot=(.16, .05, .10), lfoot=(-.17, .05, -.10), look=-46),
      24: dict(R, lsaya=0, hip=(0, -.03, .02), yaw=-12, lean=-10, twist=-8, **UPL(-.37, 1.88, -.03), rfoot=(.17, 0, .12), lfoot=(-.17, 0, -.10), look=-48),
      32: dict(R, lsaya=0, hip=(0, -.05, .02), yaw=-9, lean=-8, twist=-6, **UPL(-.42, 1.82, .0), rfoot=(.17, 0, .12), lfoot=(-.17, 0, -.10), look=-44),
      38: dict(R, lsaya=0, hip=(0, -.05, .01), yaw=-2, lean=0, twist=-1, left=(-.46, 1.30, .36), lpole=(-.9, -.3, -.1), rfoot=(.15, 0, .08), lfoot=(-.15, 0, -.08), look=-20),
      44: dict(R, lsaya=0, hip=(0, -.03, 0), yaw=0, lean=2, twist=0, left=(-.40, .80, .04), lpole=(-.6, -.3, -.7), rfoot=(.13, 0, .04), lfoot=(-.13, 0, -.02), look=0) if dr else END})
    clip(nm, '鎖蛇・水蛟ノ慈雨: 左手で水を掬い上げ、頭上に掲げて玉にし、伸び上がって水の蛇を空へ放つ' + ('（刀を抜いたまま）' if dr else ''), K)

# ================================================================ 鎖蛇・水蛟ノ揺籃（combat/MizuchiCradleManager: 包まれる 0〜10、癒える 10〜70（慈雨の中では 50）。出る時は mizuchi_cradle_out）
# 水を抱き寄せるように腕を閉じ、膝を抱えて丸くなり、玉の中でゆらゆら浮かぶ
for nm in ('mizuchi_cradle', 'mizuchi_cradle_drawn'):
    dr = nm.endswith('drawn')
    R = dict(FREE, blade=(.25, -.55, .80), edge=(0, -.82, -.57)) if dr else dict(SHEATHED)
    ARM = lambda x, y, z: dict(hand=(x, y, z), pole=(.8, -.5, -.3), left=(-x, y - .02, z), lpole=(-.8, -.5, -.3))
    CURL = lambda b, r=0: dict(R, **ARM(.17, .92 + b, .42), hip=(0, .30 + b, -.24), yaw=0, roll=r, lean=62, twist=0, rfoot=(.11, .74 + b, .24), lfoot=(-.11, .70 + b, .20), look=34)
    K = {
      0: dict(R, **ARM(.40, .82, .10), hip=(0, -.03, 0), yaw=0, roll=0, lean=2, twist=0, rfoot=(.13, 0, .05), lfoot=(-.13, 0, -.05), look=0),
      3: dict(R, **ARM(.60, 1.16, .26), hip=(0, -.12, 0), lean=-3, rfoot=(.15, 0, .07), lfoot=(-.15, 0, -.07), look=-8),
      6: dict(R, **ARM(.42, 1.30, .50), hip=(0, .08, 0), lean=12, rfoot=(.13, .12, .02), lfoot=(-.13, .10, -.10), look=6),
      11: CURL(.02)}
    for t in range(16, 79, 5): K[t] = CURL(.045 * math.sin(t * .16), 4.5 * math.sin(t * .11))
    clip(nm, '鎖蛇・水蛟ノ揺籃: 水を抱き寄せ、膝を抱えて丸くなり、玉の中に浮かぶ' + ('（刀を抜いたまま）' if dr else ''), K)
    clip(nm.replace('cradle', 'cradle_out'), '鎖蛇・水蛟ノ揺籃: 体を開いて水を散らし、地に降り立つ' + ('（刀を抜いたまま）' if dr else ''), {
      0: CURL(0),
      4: dict(R, **ARM(.66, 1.38, .06), hip=(0, .16, 0), yaw=0, roll=0, lean=-6, twist=0, rfoot=(.15, .20, .06), lfoot=(-.15, .16, -.10), look=-10),
      8: dict(R, **ARM(.56, 1.00, .16), hip=(0, -.20, .01), yaw=0, roll=0, lean=14, twist=0, rfoot=(.17, 0, .14), lfoot=(-.17, 0, -.12), look=2),
      17: dict(R, **ARM(.40, .82, .06), hip=(0, -.03, 0), yaw=0, roll=0, lean=2, twist=0, rfoot=(.13, 0, .05), lfoot=(-.13, 0, -.05), look=0) if dr else dict(END, blade=(.2, -.2, .96), edge=(0, -.98, -.2))})

# ================================================================ 冥糸・魂喰（combat/TamaguiManager: 糸が出る 5、刺さる 13、吸う 20・28・…・60、引き抜く 68、終わり 84）
# 左手から糸を放ち、脈に合わせて手繰る。最後は腰を落として、体ごと引き抜き、奪った魂を胸へ納める
FT = dict(rfoot=(.18, 0, .26), lfoot=(-.18, 0, -.24))
CAST = lambda z, y=1.34, x=-.12: dict(GRIP, lsaya=0, left=(x, y, z), lpole=(-.9, -.4, 0), **FT)
K = {
  0: dict(LOW, hip=(0, -.08, 0), yaw=4, lean=8, twist=2, rfoot=(.15, 0, .16), lfoot=(-.15, 0, -.16), look=2),
  3: dict(GRIP, lsaya=0, hip=(0, -.20, -.02), yaw=26, lean=18, twist=16, left=(.10, 1.06, .34), lpole=(-.8, -.3, .4), **FT, look=0),
  6: dict(CAST(.70), hip=(0, -.16, .06), yaw=-16, lean=10, twist=-10, look=-2),
  13: dict(CAST(.68), hip=(0, -.15, .05), yaw=-15, lean=8, twist=-9, look=-2)}
for k in range(6):          # 脈ごとに、ぐっと手繰る
    t = 20 + 8 * k; g = k / 5
    K[t - 1] = dict(CAST(.68), hip=(0, -.15 - .03 * g, .05), yaw=-15, lean=8 + 2 * g, twist=-9, look=-2)
    K[t + 1] = dict(CAST(.50, 1.31, -.17), hip=(0, -.19 - .03 * g, 0), yaw=-6, lean=4, twist=-3, look=0)
    K[t + 5] = dict(CAST(.65), hip=(0, -.16 - .03 * g, .04), yaw=-13, lean=8 + 2 * g, twist=-8, look=-2)
K.update({
  66: dict(CAST(.72), hip=(0, -.27, .10), yaw=-20, lean=18, twist=-13, look=-4),
  69: dict(GRIP, lsaya=0, hip=(0, -.24, -.12), yaw=-34, lean=-7, twist=-20, left=(-.50, 1.22, -.06), lpole=(-.8, -.2, -.6), rfoot=(.18, 0, .28), lfoot=(-.18, 0, -.32), look=0),
  72: dict(GRIP, lsaya=0, hip=(0, -.22, -.12), yaw=-33, lean=-9, twist=-20, left=(-.50, 1.20, -.08), lpole=(-.8, -.2, -.6), rfoot=(.18, 0, .28), lfoot=(-.18, 0, -.32), look=-4),
  # 奪った魂を、胸へ納める
  76: dict(GRIP, lsaya=0, hip=(0, -.08, -.02), yaw=-4, lean=-6, twist=-2, left=(-.02, 1.26, .27), lpole=(-.9, -.4, -.1), rfoot=(.16, 0, .20), lfoot=(-.16, 0, -.18), look=-22),
  80: dict(GRIP, lsaya=0, hip=(0, -.05, 0), yaw=0, lean=-2, twist=0, left=(-.03, 1.25, .27), lpole=(-.9, -.4, -.1), rfoot=(.15, 0, .14), lfoot=(-.15, 0, -.12), look=-10),
  88: END})
clip('tamagui', '冥糸・魂喰: 左手から魂の糸を放ち、脈に合わせて手繰り、最後に体ごと引き抜いて胸へ納める', K)

# ================================================================ 4. 月輪八脚（脚が生えるのは 0〜6、月の輪 8〜38、締め 40、鞘 48）
STANCE = dict(rfoot=(.24, 0, .20), lfoot=(-.24, 0, -.20))
clip('getsurin_cast', '冥糸・月輪八脚: 身を縮めて背から脚を生やし、胸を開く。脚の舞に合わせて刀を振るい、大きく薙ぎ払って締める', {
  0: dict(FREE, hip=(0, -.08, 0), yaw=0, lean=10, twist=0, hand=(.42, .94, .30), pole=(.8, -.5, -.3), blade=(.35, -.35, .87), edge=(0, -.93, -.35), left=(-.42, .94, .30), lpole=(-.8, -.5, -.3), rfoot=(.18, 0, .14), lfoot=(-.18, 0, -.14), look=0),
  4: dict(FREE, **STANCE, hip=(0, -.31, .02), lean=46, hand=(.10, .96, .50), pole=(1, -.1, .1), blade=(-.82, .30, .48), edge=(.45, .85, .2), left=(-.10, .90, .40), lpole=(-1, -.1, .1), look=-16),
  6: dict(hip=(0, -.33, .02), lean=49, hand=(.11, .94, .50), blade=(-.84, .26, .47), edge=(.42, .88, .2), left=(-.11, .88, .40), look=-20),
  # 背の脚が開くのに合わせて、胸を反らす
  8: dict(hip=(0, -.10, -.02), yaw=0, lean=-10, twist=0, hand=(.70, 1.20, .10), pole=(.4, -.3, -1), blade=(.66, .62, .42), edge=(.3, -.75, .60), left=(-.72, 1.20, .06), lpole=(-.4, -.3, -1), look=16),
  11: dict(hip=(0, -.12, -.02), lean=-12, hand=(.70, 1.24, .06), left=(-.72, 1.24, .02), look=18),
  # 一の舞: 袈裟
  14: dict(hip=(.02, -.18, 0), yaw=-26, lean=4, twist=-15, hand=(.48, 1.56, .02), pole=(1, -.2, -.2), blade=(.30, .60, -.74), edge=(.1, .75, .65), left=(-.26, 1.24, .60), lpole=(-.8, -.6, 0), look=4),
  16: dict(hip=(0, -.24, .08), yaw=6, lean=20, twist=3, hand=(.12, 1.18, .74), pole=(.8, -.6, -.1), blade=(.15, .12, .98), edge=(-.70, -.70, .1), left=(-.50, 1.10, .20), lpole=(-.7, -.4, -.4)),
  17: dict(hip=(-.02, -.29, .08), yaw=30, lean=28, twist=18, hand=(-.20, .84, .52), pole=(.6, -.3, .4), blade=(-.75, -.45, .48), edge=(-.45, -.60, -.66), left=(-.60, 1.12, -.12), lpole=(-.5, 0, -.9)),
  21: dict(hip=(-.02, -.28, .06), yaw=33, lean=27, twist=19, hand=(-.24, .86, .46), blade=(-.88, -.36, .30), edge=(.1, .50, .86), left=(-.62, 1.14, -.14)),
  # 二の舞: 斬り上げ
  23: dict(hip=(.0, -.18, .08), yaw=4, lean=10, twist=0, hand=(.18, 1.28, .70), pole=(.8, -.6, -.1), blade=(.05, .28, .96), edge=(.72, .69, 0), left=(-.52, 1.02, .16), lpole=(-.7, -.4, -.4)),
  24: dict(hip=(.03, -.11, .06), yaw=-22, lean=-3, twist=-16, hand=(.52, 1.62, .30), pole=(1, -.4, 0), blade=(.74, .66, -.10), edge=(0, -.15, -.99), left=(-.38, 1.06, .46), lpole=(-.8, -.6, 0)),
  28: dict(hip=(.03, -.13, .05), yaw=-27, lean=-1, twist=-18, hand=(.56, 1.46, .22), blade=(.92, .34, -.18), edge=(-.25, .60, .75), left=(-.26, 1.22, .62)),
  # 三の舞: 返しの薙ぎ
  30: dict(hip=(.0, -.22, .08), yaw=2, lean=14, twist=0, hand=(.22, 1.12, .74), pole=(.8, -.6, 0), blade=(.10, .05, .99), edge=(-.99, 0, .10), left=(-.50, 1.06, .20)),
  31: dict(ONE, hip=(-.02, -.27, .06), yaw=30, lean=22, twist=18, hand=(-.24, 1.00, .48), pole=(.6, -.3, .5), blade=(-.96, -.02, .28), edge=(-.28, .1, -.95)),
  # 溜めて、締めの大薙ぎ
  35: dict(ONE, hip=(-.03, -.36, -.02), yaw=46, lean=33, twist=21, hand=(-.26, .96, .34), pole=(.7, -.3, .4), blade=(-.84, -.06, -.54), edge=(-.54, 0, .84), look=-4),
  38: dict(ONE, **STANCE, hip=(-.03, -.38, -.04), yaw=50, lean=35, twist=22, hand=(-.26, .95, .30), blade=(-.78, -.08, -.62), edge=(-.62, 0, .78), look=-6),
  39: dict(hip=(0, -.33, .08), yaw=26, lean=28, twist=10, hand=(.00, 1.04, .72), pole=(.8, -.6, .1), blade=(-.88, 0, .47), edge=(.47, 0, .88), rfoot=(.20, .05, .44), look=0),
  40: dict(hip=(.02, -.30, .16), yaw=-10, lean=20, twist=-8, hand=(.36, 1.10, .74), pole=(.8, -.6, -.1), blade=(.35, .05, .94), edge=(.94, 0, -.35), rfoot=(.20, 0, .60), lfoot=(-.20, 0, -.34)),
  41: dict(STOP_R, yaw=-19, lean=15, twist=-15, hand=(.60, 1.13, .42)),
  43: dict(STOP_R, hip=(.03, -.30, .16), yaw=-19, lean=15, twist=-15, hand=(.60, 1.13, .42), rfoot=(.20, 0, .60), lfoot=(-.20, 0, -.34)),
  44: dict(FRONT[0], hip=(.02, -.24, .12)), 45: dict(FRONT[2], hip=(0, -.20, .10), rfoot=(.17, .04, .44)), 46: dict(OUT, slide=6.5, hip=(0, -.18, .08), yaw=13, lean=15, twist=8),
  48: dict(GRIP, hip=(0, -.16, .06), yaw=16, lean=16, twist=9, rfoot=(.16, 0, .30), lfoot=(-.17, 0, -.28)), 56: END})

# ================================================================ 5. 奥義・黄泉還り（ムービーの時刻 − 4。門: 前 1.14・上 1.15・右 .32。突き 35、手首まで 50、引き抜き 68、斬り上げ 86）
T0 = 4
BACK = dict(rfoot=(.17, 0, -.32), lfoot=(-.15, 0, .26))
STEP = dict(rfoot=(.16, 0, .74), lfoot=(-.16, 0, -.18))
YOMI = {
  4: dict(FREE, hip=(0, -.02, 0), yaw=0, lean=2, twist=0, hand=(.40, .82, .16), pole=(.7, -.4, -.5), blade=(.10, -.15, .98), edge=(0, -.98, -.15), left=(-.38, .80, .06), lpole=(-.7, -.4, -.5), rfoot=(.13, 0, -.06), lfoot=(-.13, 0, .06), look=0),
  # 刀を腰の横へ引き、左手を前へかざす → 穴が開く
  11: dict(hip=(0, -.10, -.06), yaw=-18, lean=6, twist=-10, hand=(.44, .92, .02), pole=(.8, 0, -.7), blade=(.06, .04, .99), edge=(.05, -.99, .04), left=(-.16, 1.10, .50), lpole=(-.8, -.6, 0), rfoot=(.16, .04, -.24), lfoot=(-.14, 0, .20)),
  18: dict(**BACK, hip=(.01, -.16, -.10), yaw=-32, lean=7, twist=-16, hand=(.42, .98, -.16), pole=(.8, .1, -.7), blade=(.0, .10, .99), edge=(.05, -.99, .10), left=(-.02, 1.32, .66), lpole=(-.8, -.6, 0), look=2),
  28: dict(hip=(.01, -.17, -.11), lean=8, hand=(.42, .98, -.17), left=(-.01, 1.33, .66)),
  # さらに引いて溜める
  34: dict(**BACK, hip=(.02, -.24, -.18), yaw=-38, lean=12, twist=-19, hand=(.41, 1.02, -.26), blade=(-.02, .08, .99), edge=(.05, -.99, .08), left=(-.02, 1.28, .60), lpole=(-.8, -.6, 0), look=0),
  # 踏み込みながら、刀を穴へ突き入れる
  37: dict(hip=(.01, -.18, .06), yaw=-14, lean=14, twist=-7, hand=(.38, 1.10, .34), pole=(.8, -.4, -.4), blade=(-.01, .03, 1), edge=(.05, -.99, .03), left=(-.26, 1.14, .52), rfoot=(.17, .08, .28), lfoot=(-.15, 0, .12)),
  40: dict(hip=(0, -.20, .32), yaw=16, lean=16, twist=8, hand=(.33, 1.14, .98), pole=(.8, -.6, 0), blade=(0, .01, 1), edge=(0, -1, .01), left=(-.44, 1.00, .30), lpole=(-.8, -.3, -.4), **STEP),
  44: dict(hip=(0, -.20, .42), yaw=17, lean=17, twist=9, hand=(.32, 1.15, 1.12), left=(-.30, 1.08, .62), lpole=(-.8, -.6, 0)),
  # 左手も添えて、手首まで押しこむ
  50: dict(hip=(0, -.23, .52), yaw=6, lean=23, twist=2, hand=(.32, 1.15, 1.20), left=(.06, 1.14, .98), lpole=(-.8, -.6, 0), **STEP),
}
for i, t in enumerate(range(52, 67, 1)):          # 穴の中で、刀に引かれて震える
    g = min(1, (t - 50) / 4, (69 - t) / 3); w = lambda f, p=0: g * math.sin(t * f + p)
    YOMI[t] = dict(hip=(0, -.23 + .006 * w(2.6), .53 + .010 * w(1.7, 1)), yaw=6 + .8 * w(1.9), lean=23 + .9 * w(2.3), hand=(.32 + .005 * w(3.1), 1.15 + .007 * w(2.7, 2), 1.20 + .008 * w(1.7, 1)), left=(.06, 1.14 + .007 * w(2.7, 2), .98))
YOMI.update({
  67: dict(hip=(0, -.25, .54), yaw=7, lean=25, twist=3, hand=(.32, 1.15, 1.20), pole=(.8, -.6, 0), blade=(0, .01, 1), edge=(0, -1, .01), left=(.06, 1.14, .98), lpole=(-.8, -.6, 0), **STEP),
  # 引き抜く（重い）
  72: dict(hip=(0, -.25, .34), yaw=2, lean=9, twist=0, hand=(.33, 1.14, 1.04), blade=(0, .03, 1), edge=(0, -1, .03), left=(-.06, 1.10, .74), rfoot=(.16, 0, .74)),
  77: dict(hip=(.01, -.24, .06), yaw=-18, lean=4, twist=-9, hand=(.40, 1.06, .34), pole=(.8, -.3, -.5), blade=(0, .10, .99), edge=(.05, -.99, .10), left=(-.36, 1.02, .46), rfoot=(.17, .06, .30), lfoot=(-.17, 0, -.22)),
  81: dict(hip=(.02, -.26, -.06), yaw=-34, lean=8, twist=-17, hand=(.44, .98, -.16), pole=(.8, .1, -.7), blade=(.02, .06, .99), edge=(.05, -.99, .06), left=(-.24, 1.14, .54), rfoot=(.18, 0, -.20), lfoot=(-.17, 0, .18)),
  # 刃を返し、沈んで溜める
  85: dict(hip=(.02, -.33, -.06), yaw=-36, lean=20, twist=-18, hand=(.42, .82, -.10), pole=(.8, .1, -.6), blade=(.02, -.10, .99), edge=(.1, .99, .10), left=(-.24, 1.04, .54), rfoot=(.18, 0, -.20), lfoot=(-.17, 0, .18)),
  # 穴を斬り上げる
  87: dict(hip=(.01, -.20, .06), yaw=-8, lean=12, twist=-4, hand=(.30, 1.06, .56), pole=(.8, -.5, -.1), blade=(.02, .22, .97), edge=(0, .97, -.22), left=(-.46, 1.02, .24), lpole=(-.8, -.2, -.5), rfoot=(.17, .07, .22)),
  89: dict(hip=(0, -.05, .13), yaw=10, lean=-3, twist=5, hand=(.24, 1.74, .46), pole=(1, -.3, 0), blade=(.02, .95, .30), edge=(0, .30, -.95), left=(-.56, .94, .0), lpole=(-.6, 0, -.9), rfoot=(.16, 0, .36), lfoot=(-.16, .02, -.08)),
  91: dict(hip=(0, -.01, .13), yaw=8, lean=-11, twist=4, hand=(.24, 1.92, .12), pole=(1, -.1, 0), blade=(.04, .88, -.46), edge=(0, -.46, -.88), left=(-.58, .92, -.10), look=16),
  95: dict(hip=(0, -.01, .12), yaw=6, lean=-12, twist=3, hand=(.24, 1.93, .06), blade=(.04, .84, -.54), edge=(0, -.54, -.84), look=20),
  # 大太刀を掲げる
  103: dict(hip=(0, -.03, .09), yaw=-4, lean=-7, twist=-3, hand=(.27, 1.94, .06), blade=(.03, .995, .06), edge=(0, .06, -.995), left=(-.54, .92, .04), lpole=(-.6, -.1, -.9), look=12),
  124: dict(hip=(0, -.03, .08), yaw=-6, lean=-6, twist=-4, hand=(.27, 1.94, .07), pole=(1, -.1, 0), blade=(.03, .995, .08), edge=(0, .08, -.995), left=(-.54, .92, .05), lpole=(-.6, -.1, -.9), rfoot=(.16, 0, .30), lfoot=(-.16, 0, -.10), look=10)})
clip('yomigaeri_insert', '奥義「冥糸・黄泉還り」: 刀を腰へ引き、左手をかざすと穴が開く。踏み込んで刀を手首まで突き入れ、引き抜いて斬り上げ、大太刀を掲げる', {t - T0: k for t, k in YOMI.items()}, hold=12)

# ================================================================ 6. 神格・禍津大蜘蛛（刀身が黒く染まる 6〜36、掲げきる 34、以後は技の終わりまで保つ）
SIDE = dict(hand=(.36, 1.24, .46), pole=(.9, -.5, 0), blade=(-.98, .10, .16), edge=(.1, .99, 0))      # 刀を胸の前に、横に寝かせる
clip('magatsu_raise', '神格「冥糸・禍津大蜘蛛」: 胸の前に寝かせた刀身を左手でなぞって黒く染め、ゆっくり天へ掲げる', {
  0: dict(FREE, hip=(0, -.03, 0), yaw=0, lean=5, twist=0, hand=(.42, .92, .30), pole=(.8, -.5, -.3), blade=(.20, -.20, .96), edge=(0, -.98, -.2), left=(-.38, .84, .12), lpole=(-.8, -.4, -.4), rfoot=(.15, 0, .06), lfoot=(-.15, 0, -.06), look=0),
  6: dict(SIDE, hip=(0, -.05, 0), yaw=-6, lean=6, twist=-4, left=(.16, 1.20, .50), lpole=(-.8, -.6, .1), look=-12),
  # 鍔もとから切っ先へ、指でなぞる
  8: dict(SIDE, left=(.12, 1.21, .50), look=-14),
  17: dict(SIDE, hip=(0, -.06, 0), yaw=3, lean=6, twist=2, left=(-.62, 1.28, .46), lpole=(-.8, -.6, 0), look=-10),
  19: dict(SIDE, hip=(0, -.06, 0), yaw=3, left=(-.78, 1.26, .34), lpole=(-.7, -.6, -.2), look=-6),
  # 掲げる
  26: dict(hip=(0, -.04, 0), yaw=-2, lean=1, twist=-2, hand=(.38, 1.60, .38), pole=(1, -.3, 0), blade=(-.45, .82, .36), edge=(.10, .45, -.90), left=(-.66, 1.02, .14), lpole=(-.6, -.2, -.8), look=4),
  34: dict(hip=(0, -.02, 0), yaw=-6, lean=-5, twist=-4, hand=(.34, 1.90, .03), pole=(1, -.1, 0), blade=(0, .935, .355), edge=(0, .355, -.935), left=(-.56, .92, .10), lpole=(-.6, -.1, -.9), rfoot=(.18, 0, .06), lfoot=(-.18, 0, -.08), look=18)}, hold=24)

# ================================================================ 神格「鎖蛇・海神穿ち」（combat/WatatsumiPlan: 掲げる 16、鎖が伸びる 20〜30、水が巻きつく 34〜、最高速 112、振り下ろす 118（鎖の先が光る）、放つ 120、刀が砕ける 248、終わり 287）
SKY = dict(FREE, hand=(.28, 1.85, .04), pole=(1, -.1, -.2), blade=(0, 1, .02), edge=(0, .02, -1), left=(-.50, .86, .10), lpole=(-.7, -.1, -.8), rfoot=(.20, 0, .10), lfoot=(-.20, 0, -.16))
AIM = dict(FREE, hand=(.20, 1.36, .66), pole=(1, -.4, 0), blade=(-.02, .02, 1), edge=(0, -1, .02), left=(-.58, 1.02, -.12), lpole=(-.8, 0, -.6), rfoot=(.18, 0, .46), lfoot=(-.20, 0, -.34))
K = {
  0: dict(FREE, hip=(0, -.03, 0), yaw=0, lean=4, twist=0, hand=(.42, .90, .28), pole=(.8, -.5, -.3), blade=(.15, -.30, .94), edge=(0, -.95, -.3), left=(-.38, .84, .10), lpole=(-.8, -.4, -.4), rfoot=(.15, 0, .06), lfoot=(-.15, 0, -.06), look=0),
  # 膝をためて、刀を低く引く
  6: dict(FREE, hip=(0, -.15, .02), yaw=14, lean=14, twist=8, hand=(.52, .84, -.04), pole=(.8, .2, -.6), blade=(.30, -.35, -.88), edge=(0, -.93, .37), left=(-.26, 1.10, .40), lpole=(-.8, -.5, 0), rfoot=(.19, 0, .12), lfoot=(-.19, 0, -.14), look=8),
  # 天へ掲げる
  12: dict(SKY, hip=(0, -.02, .02), yaw=2, lean=-2, twist=0, hand=(.36, 1.64, .44), blade=(.05, .74, .67), edge=(0, .67, -.74), look=-10),
  16: dict(SKY, hip=(0, .0, .02), yaw=-6, lean=-7, twist=-4, look=-30),
  24: dict(SKY, hip=(0, -.03, .02), yaw=-5, lean=-5, twist=-3, look=-34)}
for t in range(30, 107, 1):       # 渦が速くなるほど、腕と体が震え、腰を落として踏ん張る。空を見上げてから、だんだん前をにらむ
    g = max(0, min(1, (t - 34) / 70)) ** 1.6; w = lambda f, q=0: g * math.sin(t * f + q); u = max(0, min(1, (t - 74) / 26)); u = u * u * (3 - 2 * u)
    K[t] = dict(SKY, hip=(.006 * w(2.2), -.04 - .10 * g + .008 * w(2.7, 1), .02), yaw=-5 - 3 * g + 1.0 * w(1.9), lean=-5 + 2 * g + .8 * w(2.3, 2), twist=-3 + .8 * w(2.0), hand=(.28 + .012 * w(2.9), 1.84 - .05 * g + .010 * w(2.4, 1), .04 + .012 * w(2.6, 2)), left=(-.50 - .06 * g, .86 + .10 * g + .010 * w(2.5), .10 - .06 * g), rfoot=(.20 + .03 * g, 0, .10 + .06 * g), lfoot=(-.20 - .03 * g, 0, -.16 - .08 * g), look=-34 + 38 * u)
K.update({
  # 最高速: 身を反らせて、ためる
  112: dict(SKY, hip=(0, -.10, -.06), yaw=12, lean=-15, twist=8, hand=(.34, 1.80, -.14), blade=(.04, .96, -.28), edge=(0, -.28, -.96), left=(-.32, 1.42, .52), lpole=(-.9, -.3, 0), rfoot=(.20, .06, .24), lfoot=(-.22, 0, -.24), look=2),
  115: dict(SKY, hip=(0, -.10, .06), yaw=2, lean=2, twist=0, hand=(.28, 1.70, .44), blade=(.02, .70, .71), edge=(0, -.71, .70), left=(-.50, 1.20, .26), lpole=(-.9, -.1, -.4), rfoot=(.18, .04, .42), lfoot=(-.21, 0, -.30), look=2),
  # 前へ倒す
  118: dict(AIM, hip=(0, -.24, .16), yaw=-10, lean=17, twist=-7, look=-4),
  # 放った反動で、少し押しもどされる
  120: dict(AIM, hip=(0, -.23, .10), yaw=-6, lean=12, twist=-4, hand=(.20, 1.40, .60), look=-4)})
for t in range(122, 209, 1):      # 噴き出す渦の反動に耐える
    g = 1 - .55 * max(0, min(1, (t - 122) / 70)); w = lambda f, q=0: g * math.sin(t * f + q)
    K[t] = dict(AIM, hip=(.008 * w(2.3), -.24 + .010 * w(2.9, 1), .15 + .012 * w(1.9)), yaw=-9 + 1.2 * w(2.1), lean=16 + 1.2 * w(2.6, 2), twist=-6 + 1.0 * w(1.7), hand=(.20 + .012 * w(2.8), 1.36 + .016 * w(2.4, 1), .64 + .014 * w(2.2, 2)), left=(-.58, 1.02 + .02 * w(2.0), -.12), look=-4)
SHOW = dict(FREE, hip=(0, -.04, .06), yaw=-4, lean=3, twist=-2, hand=(.24, 1.16, .52), pole=(.9, -.4, 0), blade=(-.30, .52, .80), edge=(0, -.84, .54), left=(-.42, .86, .06), lpole=(-.8, -.4, -.4), rfoot=(.17, 0, .24), lfoot=(-.17, 0, -.10), look=6)
K.update({
  221: dict(AIM, hip=(0, -.18, .12), yaw=-5, lean=10, twist=-3, hand=(.30, 1.24, .58), blade=(.02, -.10, .99), edge=(0, -.99, -.10), left=(-.50, .96, -.04), rfoot=(.18, 0, .40), lfoot=(-.20, 0, -.26), look=0),
  # 役目を終えた刀を、目の前に立てて見る → 砕ける → 柄だけになった手もとを見おろす
  238: dict(SHOW), 247: dict(SHOW),
  251: dict(SHOW, hip=(0, -.06, .03), lean=-1, hand=(.26, 1.20, .47), left=(-.46, .92, .10), look=2),
  265: dict(SHOW, lean=5, hand=(.24, 1.10, .46), blade=(-.24, .30, .92), edge=(0, -.95, .31), look=16),
  287: dict(FREE, hip=(0, -.03, .04), yaw=0, lean=4, twist=0, hand=(.38, .96, .32), pole=(.8, -.5, -.3), blade=(.10, -.10, .99), edge=(0, -.99, -.10), left=(-.40, .84, .08), lpole=(-.8, -.4, -.4), rfoot=(.16, 0, .16), lfoot=(-.16, 0, -.06), look=14)})
clip('watatsumi_cast', '神格「鎖蛇・海神穿ち」: 刀を天へ掲げ、水の螺旋が巻きつく重みに震えて耐え、最高速の渦を前へ振り下ろして、反動を受けとめる。最後に、砕ける刀を見送る', K, hold=6)

if __name__ == '__main__':
    d = '（肘・膝つき。tools/player_anim/ougi_meishi.py）'
    for n, (t, k, end, loop) in CLIPS.items():
        if len(sys.argv) > 1 and n not in sys.argv[1:]: continue
        print(n); rig.write_long(n, t + d, rig.animate(k, steady=True), end, end, loop)
