"""横薙ぎ・抜刀連撃・踏み込み乱舞（肘・膝つき）。python3 moves.py で書き出す。
時刻は当たり（KatanaMoves）・斬撃の弧（ClientSlashFx）・抜き納めの切り替え（ClientDrawState）と合わせる。
saya=1: 右手が鞘の中の刀を握る / lsaya=1: 左手を鯉口に添える / sho: 右肩を前へ巻きこむ量（px）
"""
import rig
from light_combo import REST as REST0, tail
# 薙ぎ払いの終わり: 腕を伸ばしきり、真横より 30 度手前で、ぴたりと止める（R = 左から右へ、L = 右から左へ薙いだ時）
STOP_R = dict(reach=1, az=60, el=-3, pole=(.3, -1, -.3), blade=(.91, .07, .41), edge=(.41, 0, -.91))
STOP_L = dict(reach=1, az=-32, el=-4, pole=(.5, -1, 0), blade=(-.87, .02, .50), edge=(-.50, 0, -.87))
REST = dict(REST0, reach=0, saya=0, lsaya=0, sho=(0, 0, 0))
GRIP = dict(reach=0, saya=1, lsaya=1, sho=(1.5, 1, -1.5), pole=(.7, -.3, .2), lpole=(-.8, -.2, -.7), hand=(-.17, .86, .34), blade=(-.35, -.3, -.88), edge=(0, 1, -.2), left=(-.33, .84, .10))
# ---------------------------------------------------------------- 横薙ぎ: 抜くのは 11、弧 13.0〜15.5（左→右）、当たり 14
HEAVY = {
  0: dict(GRIP, hip=(0, -.10, -.02), yaw=16, lean=14, twist=8, rfoot=(.13, 0, .20), lfoot=(-.14, 0, -.20)),
  # 深く沈んで溜める（少しずつ、さらに沈む）
  4: dict(hip=(-.02, -.20, -.05), yaw=32, lean=24, twist=14, rfoot=(.14, 0, .34), lfoot=(-.16, 0, -.32)),
  10: dict(hip=(-.03, -.24, -.08), yaw=38, lean=29, twist=18, rfoot=(.14, 0, .34), lfoot=(-.16, 0, -.32), look=2),
  11: dict(GRIP, hip=(-.03, -.25, -.08), yaw=38, lean=29, twist=18),
  # 右足で踏み込みながら、鯉口から一気に抜き放つ
  12: dict(hip=(0, -.23, .04), yaw=34, twist=16, saya=0, hand=(-.02, 1.00, .56), blade=(-.62, -.16, -.76), edge=(-.1, .95, -.2), rfoot=(.14, .08, .50)),
  13: dict(hip=(0, -.21, .16), yaw=18, lean=20, twist=8, sho=(0, 0, 0), hand=(.02, 1.07, .66), pole=(.7, -.7, 0), blade=(-.96, .0, .28), edge=(.25, .1, .96), lsaya=1, rfoot=(.13, 0, .62), lfoot=(-.16, 0, -.34)),
  14: dict(yaw=0, lean=14, twist=-4, hand=(.22, 1.12, .68), blade=(-.12, .05, .99), edge=(.99, .02, .12)),
  15: dict(hip=(.04, -.20, .20), yaw=-12, lean=10, twist=-10, reach=.8, az=36, el=-3, hand=(.50, 1.16, .56), pole=(.6, -.8, -.2), blade=(.62, .06, .78), edge=(.78, 0, -.62)),
  # 腕を伸ばしきった所で、ぴたりと止まる（残心）。左手はずっと腰の鞘を握ったまま
  16: dict(STOP_R, hip=(.05, -.21, .21), yaw=-19, lean=9, twist=-15, hand=(.60, 1.18, .40)),
  17: dict(STOP_R, hip=(.05, -.215, .21), yaw=-19, lean=9, twist=-15),
  26: dict(STOP_R, hip=(.05, -.205, .205), yaw=-19, lean=8.5, twist=-15, rfoot=(.13, 0, .62), lfoot=(-.16, 0, -.34), hand=(.60, 1.18, .40)),
}
TH = max(HEAVY)
tail(HEAVY, 31, 38, 45, reach=0, pole=(.8, -.6, -.3), hip=(.02, -.10, .10), yaw=-10, lean=5, twist=-6, hand=(.46, .92, .34), blade=(.45, -.15, .88), edge=(-.1, -.98, -.1), rfoot=(.12, .07, .30), lfoot=(-.13, 0, -.16))
HEAVY[45] = REST
# ---------------------------------------------------------------- 抜刀連撃: 抜くのは 2、燕返しの弧 4.6〜6.6、当たり 5・6・7、鞘に収まるのは 15
FLURRY = {
  0: dict(GRIP, hip=(0, -.10, -.02), yaw=18, lean=18, twist=10, rfoot=(.13, 0, .20), lfoot=(-.14, 0, -.20)),
  1: dict(GRIP, hip=(0, -.12, -.02)),
  2: dict(saya=0, lsaya=1, sho=(0, 0, 0), hip=(.02, -.08, 0), yaw=8, lean=12, twist=6, hand=(.10, 1.06, .54), blade=(-.88, .05, -.45), edge=(.1, .9, .3)),
  3: dict(hand=(.34, 1.48, .40), pole=(.9, -.4, 0), blade=(-.35, .90, -.05), edge=(.4, .3, .85), yaw=-6, lean=0, lsaya=.3),
  # 縦に抜き上げて、そのまま真っ向から（一の太刀）
  4: dict(hip=(.03, -.02, .0), yaw=-14, lean=-8, twist=-10, hand=(.34, 1.77, .16), pole=(1, -.2, 0), blade=(.10, .60, -.79), edge=(0, .80, .60), left=(-.32, 1.16, .40), lpole=(-.8, -.6, 0), lsaya=0, rfoot=(.13, .08, .30)),
  5: dict(hip=(0, -.10, .10), yaw=2, lean=10, twist=2, hand=(.20, 1.48, .56), pole=(.8, -.6, -.1), blade=(.10, .60, .79), edge=(-.2, -.78, .59), rfoot=(.13, .02, .50)),
  6: dict(hip=(-.02, -.20, .18), yaw=22, lean=25, twist=14, hand=(-.14, .88, .52), blade=(-.45, -.55, .70), edge=(-.5, -.5, -.70), left=(-.44, 1.00, -.06), lpole=(-.5, .1, -.9), rfoot=(.13, 0, .56), lfoot=(-.15, .03, -.26)),
  # 返す刀（燕返し）: 左下から右上へ
  7: dict(hip=(-.03, -.21, .20), yaw=28, lean=24, twist=18, hand=(-.26, .90, .42), blade=(-.86, -.35, .36), edge=(.1, .62, .78)),
  8: dict(yaw=6, lean=12, twist=2, hand=(.12, 1.20, .64), blade=(-.05, .22, .97), edge=(.75, .65, -.1), left=(-.42, 1.0, .32), lpole=(-.8, -.5, -.3)),
  9: dict(hip=(.03, -.10, .18), yaw=-14, lean=-2, twist=-12, hand=(.44, 1.54, .44), pole=(1, -.4, 0), blade=(.64, .66, .40), edge=(.3, .32, -.90), left=(-.24, 1.08, .60), lpole=(-.8, -.6, 0)),
  10: dict(yaw=-20, twist=-16, hand=(.50, 1.64, .26), blade=(.72, .69, -.08), edge=(.1, .02, -.99), rfoot=(.13, 0, .56), lfoot=(-.15, 0, -.22)),
  # 血を払うように頭の横から回し、左腰へ納める
  12: dict(hip=(.02, -.09, .14), yaw=-6, lean=6, twist=-4, hand=(.30, 1.30, .58), pole=(.9, -.4, .1), blade=(-.35, .80, .48), edge=(.75, .55, -.35), left=(-.33, .92, .24), lpole=(-.8, -.2, -.7)),
  13: dict(yaw=6, lean=11, twist=4, hand=(.12, 1.10, .62), blade=(-.92, .25, -.10), edge=(.25, .96, .05), lsaya=.7, rfoot=(.13, .04, .42)),
  14: dict(hip=(0, -.11, .08), yaw=13, lean=15, twist=8, hand=(-.02, .99, .56), blade=(-.70, -.12, -.70), edge=(0, .98, -.15), sho=(1, .6, -1), lsaya=1),
  15: dict(GRIP, hip=(0, -.12, .05), yaw=17, lean=17, twist=10, rfoot=(.13, 0, .30)),
  16: dict(GRIP, hip=(0, -.11, .04), yaw=16, lean=15, twist=9),
  20: REST,
}
# ---------------------------------------------------------------- 踏み込み乱舞: 抜くのは 9、突進 10、燕返しの弧 11.6〜13.6、横一閃 15.8〜（左→右）、返し 18.8〜（右→左）、鞘 29
DASH = {
  0: dict(GRIP, hip=(0, -.12, -.02), yaw=16, lean=18, twist=8, rfoot=(.13, 0, .24), lfoot=(-.14, 0, -.22)),
  # 地面すれすれまで沈む。後ろ足に力を溜める
  4: dict(hip=(-.02, -.30, -.08), yaw=34, lean=36, twist=14, rfoot=(.15, 0, .36), lfoot=(-.17, 0, -.40), look=2),
  8: dict(GRIP, hip=(-.03, -.34, -.14), yaw=39, lean=42, twist=17, rfoot=(.15, 0, .36), lfoot=(-.17, 0, -.42), look=0),
  9: dict(GRIP, hip=(-.02, -.33, -.10), yaw=36, lean=42, twist=16, lfoot=(-.17, 0, -.42)),
  # 飛び出しながら抜いて、振りかぶる
  10: dict(hip=(.02, -.16, .10), yaw=16, lean=28, twist=8, saya=0, sho=(0, 0, 0), hand=(.14, 1.12, .66), pole=(.8, -.5, .1), blade=(-.86, .12, -.50), edge=(.15, .95, .2), lsaya=.5, left=(-.34, .92, .20), rfoot=(.13, .20, .44), lfoot=(-.15, .04, -.52)),
  11: dict(hip=(.03, -.04, .14), yaw=-8, lean=6, twist=-6, hand=(.34, 1.66, .34), pole=(1, -.3, 0), blade=(.02, .74, -.67), edge=(.1, .66, .74), lsaya=0, left=(-.34, 1.14, .46), lpole=(-.8, -.6, 0), rfoot=(.13, .16, .62), lfoot=(-.15, .16, -.42)),
  # 燕返し: 斬り下ろし → 左へ振り抜く
  12: dict(hip=(.01, -.12, .18), yaw=2, lean=14, twist=2, hand=(.20, 1.42, .68), pole=(.8, -.6, -.1), blade=(.08, .50, .86), edge=(-.25, -.83, .50), rfoot=(.13, .03, .66), lfoot=(-.15, .06, -.42)),
  13: dict(hip=(-.02, -.25, .22), yaw=24, lean=28, twist=14, hand=(-.14, .84, .58), blade=(-.50, -.48, .72), edge=(-.5, -.5, -.68), left=(-.44, .98, -.02), lpole=(-.5, .1, -.9), rfoot=(.13, 0, .66), lfoot=(-.15, 0, -.36)),
  14: dict(hip=(-.04, -.25, .20), yaw=34, lean=26, twist=19, hand=(-.28, .86, .40), pole=(.6, -.2, .5), blade=(-.93, -.28, .10), edge=(-.2, .85, .45)),
  15: dict(hip=(-.04, -.22, .16), yaw=36, lean=21, twist=20, hand=(-.27, .95, .40), blade=(-.98, -.04, -.18), edge=(-.18, .1, .98), left=(-.45, 1.0, -.08), lfoot=(-.15, .12, .10)),
  # 横一閃（左足を踏みこみ、左から右へ）
  16: dict(hip=(-.01, -.20, .18), yaw=24, lean=16, twist=12, hand=(-.12, 1.04, .60), pole=(.7, -.6, .2), blade=(-.80, .02, .60), edge=(.60, 0, .80), lfoot=(-.14, .06, .50)),
  17: dict(hip=(.02, -.20, .22), yaw=2, lean=12, twist=-2, hand=(.24, 1.10, .70), pole=(.8, -.6, -.1), blade=(.10, .05, .99), edge=(.99, 0, -.10), left=(-.42, 1.0, .34), lpole=(-.8, -.5, -.3), lfoot=(-.14, 0, .62), rfoot=(.14, 0, .10)),
  18: dict(STOP_R, hip=(.05, -.21, .20), yaw=-17, lean=11, twist=-13, hand=(.52, 1.12, .44), left=(-.34, 1.02, .70), lpole=(-.8, -.6, 0), rfoot=(.15, 0, -.10)),
  # 手首を返して、返しの横一閃（右足を踏みこみ、右から左へ）
  19: dict(reach=.3, hip=(.05, -.19, .20), yaw=-26, lean=10, twist=-17, hand=(.56, 1.18, .30), blade=(.96, .20, -.16), edge=(.1, .55, .83), left=(-.36, 1.0, .64), rfoot=(.15, .12, .20)),
  20: dict(reach=0, hip=(0, -.20, .24), yaw=-2, lean=15, twist=0, hand=(.26, 1.14, .70), pole=(.8, -.6, -.1), blade=(.30, .06, .95), edge=(-.95, 0, .30), left=(-.42, 1.0, .34), lpole=(-.8, -.5, -.3), rfoot=(.14, .03, .66)),
  21: dict(reach=.8, az=-16, el=-4, hip=(-.03, -.25, .24), yaw=20, lean=20, twist=13, hand=(-.06, 1.06, .66), pole=(.5, -1, 0), blade=(-.60, .02, .80), edge=(-.80, 0, -.60), left=(-.46, 1.0, -.14), lpole=(-.5, .1, -.9), rfoot=(.14, 0, .74), lfoot=(-.15, 0, -.10)),
  22: dict(STOP_L, hip=(-.03, -.26, .24), yaw=26, lean=20, twist=17, hand=(-.12, 1.06, .62)),
  25: dict(STOP_L, hip=(-.03, -.25, .235), yaw=26, lean=19.5, twist=17, hand=(-.12, 1.06, .62), left=(-.44, .98, -.08), rfoot=(.14, 0, .74), lfoot=(-.15, 0, -.10)),
  # 切っ先を返して鯉口へ → 納刀
  27: dict(reach=0, hip=(-.01, -.16, .14), yaw=18, lean=16, twist=11, hand=(.02, 1.08, .62), pole=(.8, -.3, .2), blade=(-.90, .28, .10), edge=(.28, .94, -.1), left=(-.34, .88, .12), lpole=(-.8, -.2, -.7), lsaya=.6, rfoot=(.13, .06, .50)),
  28: dict(hip=(0, -.14, .10), yaw=16, lean=16, twist=10, hand=(-.02, .99, .56), blade=(-.70, -.10, -.70), edge=(0, .98, -.15), sho=(1, .6, -1), lsaya=1),
  29: dict(GRIP, hip=(0, -.13, .07), yaw=17, lean=17, twist=10, rfoot=(.13, 0, .34), lfoot=(-.14, 0, -.14)),
  30: dict(GRIP, hip=(0, -.12, .05), yaw=16, lean=15, twist=9),
  34: REST,
}
def step(keys, *names):
    """鞘を握る・添えるなどの切り替えは、書いたキーまで前の値を保つ（長い間をかけて混ざらないように）"""
    v = {}
    keys[min(keys)].setdefault('reach', 0)
    for t in sorted(keys):
        for n in names: v[n] = keys[t][n] = keys[t].get(n, v.get(n))
for K in (HEAVY, FLURRY, DASH): step(K, 'saya', 'lsaya', 'sho', 'reach')
if __name__ == '__main__':
    d = '（肘・膝つき。tools/player_anim/moves.py）'
    for n, k, t in (('heavy', HEAVY, '深く沈んで溜め、踏み込みながら横一文字に抜き打つ'), ('flurry', FLURRY, '縦に抜き打ち、返す刀で斬り上げて、納める（燕返し）'),
                    ('dash_storm', DASH, '地面すれすれまで沈んで飛び出し、燕返し → 横一閃 → 返しの横一閃 → 納刀')):
        print(n); rig.write(n, t + d, rig.animate(k, steady=k is not FLURRY), max(k), max(k))
