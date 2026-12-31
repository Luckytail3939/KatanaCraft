"""固有技（肘・膝つき）。python3 arts.py で書き出す。
  一閃（打刀 art_uchigatana）/ 紫電一閃（紫電 art_shiden）/ 魂縫い（冥糸 art_meishi）。_drawn は、刀を抜いている状態から始めた時の動き。
時刻は、技の処理（各 Item の artTick）・斬撃の弧（ClientSlashFx）・抜き納めの切り替え（getArtDrawTick / getArtSheatheTick）と合わせる。
slide: 鞘から抜けている長さ（px。saya=1 の時）。左手は、技の間ほとんど腰の鞘を握っている（lsaya=1）
"""
import rig
from moves import REST as REST0, GRIP as GRIP0, STOP_R, step
REST = dict(REST0, slide=0)
GRIP = dict(GRIP0, slide=0)
OUT = dict(reach=0, saya=1, lsaya=1, sho=(1.5, 1, -1.5), pole=(.8, -.3, .1))      # 鞘から抜けかけ・納めかけ
# ---------------------------------------------------------------- 一閃: 抜くのは 13、蹴るのは 14、駆け抜けるのは 14〜19、弧 14.6〜16.6（左→右）、鞘 31
U_LOW = {
  # 右足を大きく出し、上体を地面と平行に近くまで倒して、下半身をひねる
  9: dict(GRIP, hip=(-.02, -.31, -.08), yaw=36, lean=38, twist=15, rfoot=(.15, 0, .40), lfoot=(-.17, 0, -.44), look=2),
  12: dict(GRIP, hip=(-.03, -.37, -.15), yaw=42, lean=45, twist=18, rfoot=(.15, 0, .40), lfoot=(-.17, 0, -.46), look=0),
  # 鯉口を切り、蹴り出しながら抜き打つ
  13: dict(GRIP, hip=(-.02, -.36, -.10), yaw=40, lean=46, twist=17, slide=3, rfoot=(.15, 0, .40), lfoot=(-.17, 0, -.46)),
  14: dict(hip=(0, -.28, .10), yaw=30, lean=40, twist=12, saya=0, sho=(.4, 0, -.4), hand=(-.02, .98, .72), pole=(.8, -.5, .1), blade=(-.80, -.05, -.60), edge=(-.2, .95, .2), rfoot=(.14, .12, .62), lfoot=(-.16, .02, -.58)),
  15: dict(hip=(.01, -.26, .16), yaw=10, lean=34, twist=2, sho=(0, 0, 0), hand=(.12, 1.04, .86), pole=(.8, -.6, 0), blade=(-.50, .02, .86), edge=(.86, .1, .50), rfoot=(.14, .10, .78), lfoot=(-.16, .12, -.50)),
  16: dict(reach=.8, az=36, el=-3, hip=(.03, -.26, .18), yaw=-10, lean=28, twist=-9, hand=(.50, 1.08, .62), pole=(.6, -.8, -.2), blade=(.62, .06, .78), edge=(.78, 0, -.62)),
  # 腕を伸ばしきった所で、ぴたりと止める
  17: dict(STOP_R, hip=(.05, -.27, .18), yaw=-18, lean=24, twist=-14, hand=(.60, 1.12, .44), rfoot=(.14, .06, .78), lfoot=(-.16, .14, -.44)),
  # 踏みとどまって滑る。刀は振り抜いたまま（残心）
  19: dict(STOP_R, hip=(.05, -.34, .16), yaw=-18, lean=24, twist=-14, rfoot=(.14, 0, .72), lfoot=(-.17, 0, -.42)),
  23: dict(STOP_R, hip=(.05, -.33, .155), yaw=-18, lean=23, twist=-14, hand=(.60, 1.12, .44), rfoot=(.14, 0, .72), lfoot=(-.17, 0, -.42)),
  # 血振り: 右下へ鋭く払う
  25: dict(reach=0, hip=(.03, -.24, .13), yaw=-14, lean=12, twist=-10, hand=(.50, .98, .42), pole=(.8, -.6, -.2), blade=(.58, -.38, .72), edge=(.3, -.87, -.38), rfoot=(.14, 0, .68)),
  # 切っ先を鯉口へ → ゆっくり納める
  27: dict(hip=(.01, -.20, .12), yaw=6, lean=13, twist=3, hand=(.16, 1.12, .62), pole=(.9, -.4, .1), blade=(-.86, .38, .34), edge=(.38, .92, -.05), rfoot=(.13, .05, .48)),
  28: dict(OUT, hip=(0, -.17, .10), yaw=13, lean=15, twist=8, slide=6.5, rfoot=(.13, 0, .38)),
  30: dict(OUT, hip=(0, -.16, .08), yaw=17, lean=17, twist=10, slide=2),
  31: dict(GRIP, hip=(0, -.15, .07), yaw=17, lean=17, twist=10, rfoot=(.13, 0, .34), lfoot=(-.15, 0, -.30)),
  34: REST,
}
UCHI = {0: dict(GRIP, hip=(0, -.10, -.02), yaw=16, lean=16, twist=8, rfoot=(.13, 0, .22), lfoot=(-.14, 0, -.22)),
        5: dict(GRIP, hip=(-.01, -.20, -.05), yaw=27, lean=27, twist=12, rfoot=(.14, 0, .36), lfoot=(-.16, 0, -.36)), **U_LOW}
UCHI_D = {
  0: dict(hip=(0, -.08, 0), yaw=2, lean=8, twist=2, hand=(.26, 1.14, .56), pole=(.8, -.5, 0), blade=(-.45, .72, .52), edge=(.65, .68, -.3), lsaya=1, saya=0, slide=11, sho=(0, 0, 0), left=(-.33, .84, .10), lpole=(-.8, -.2, -.7), rfoot=(.13, 0, .18), lfoot=(-.14, 0, -.18)),
  2: dict(hip=(0, -.12, -.01), yaw=8, lean=14, twist=5, hand=(.10, 1.08, .62), pole=(.8, -.4, .1), blade=(-.92, .22, -.20), edge=(.2, .97, .05)),
  3: dict(OUT, slide=6.5, hip=(0, -.14, -.02), yaw=14, lean=18, twist=8),
  5: dict(OUT, slide=2, hip=(-.01, -.20, -.04), yaw=25, lean=26, twist=12, rfoot=(.14, .02, .32)),
  6: dict(GRIP, hip=(-.01, -.23, -.05), yaw=29, lean=30, twist=13, rfoot=(.14, 0, .38), lfoot=(-.16, 0, -.38)), **U_LOW}
# ---------------------------------------------------------------- 紫電一閃: 0 で後ろへ跳び（着地は 9 ごろ）、抜くのは 5、弧 5.6〜8.1（左→右）、光波 7、鞘 18
S_CUT = {
  6: dict(hip=(.01, -.10, .06), yaw=16, lean=18, twist=6, saya=0, sho=(0, 0, 0), hand=(.04, 1.10, .68), pole=(.8, -.6, .1), blade=(-.62, .02, .78), edge=(.78, .1, .62), rfoot=(.14, .16, .34), lfoot=(-.15, .12, -.34)),
  7: dict(reach=.6, az=34, el=-2, hip=(.03, -.12, .08), yaw=-8, lean=14, twist=-7, hand=(.42, 1.16, .60), pole=(.6, -.8, -.1), blade=(.62, .06, .78), edge=(.78, 0, -.62), rfoot=(.14, .10, .46), lfoot=(-.16, .05, -.42)),
  # 振り抜きながら着地し、低く滑って止まる
  8: dict(STOP_R, hip=(.05, -.17, .10), yaw=-18, lean=13, twist=-14, hand=(.60, 1.14, .42), rfoot=(.14, .03, .50), lfoot=(-.17, 0, -.46)),
  9: dict(STOP_R, hip=(.05, -.25, .11), yaw=-18, lean=17, twist=-14, rfoot=(.14, 0, .50), lfoot=(-.17, 0, -.48)),
  10: dict(hip=(.05, -.28, .11), lean=20),
  13: dict(STOP_R, hip=(.05, -.27, .11), yaw=-18, lean=19.5, twist=-14, hand=(.60, 1.14, .42), rfoot=(.14, 0, .50), lfoot=(-.17, 0, -.48)),
  # 切っ先を返して鯉口へ → 納刀
  14: dict(reach=0, hip=(.03, -.20, .11), yaw=-12, lean=13, twist=-8, hand=(.44, 1.18, .50), pole=(.9, -.5, 0), blade=(.42, .62, .66), edge=(.72, .22, -.66)),
  15: dict(hip=(.01, -.17, .10), yaw=6, lean=13, twist=3, hand=(.16, 1.12, .62), pole=(.9, -.4, .1), blade=(-.86, .38, .34), edge=(.38, .92, -.05), rfoot=(.13, .04, .40)),
  16: dict(OUT, slide=6.5, hip=(0, -.15, .08), yaw=14, lean=15, twist=8, rfoot=(.13, 0, .32)),
  18: dict(GRIP, hip=(0, -.14, .06), yaw=17, lean=17, twist=10, rfoot=(.13, 0, .30), lfoot=(-.14, 0, -.24)),
  22: REST,
}
S_AIR = {
  0: dict(hip=(0, -.16, -.04), yaw=14, lean=20, twist=8, rfoot=(.13, 0, .26), lfoot=(-.14, 0, -.16)),
  # 前足で地面を蹴り、膝を縮めて後ろへ跳ぶ。その間に腰をひねって溜める
  1: dict(hip=(0, -.05, -.06), yaw=20, lean=12, twist=10, rfoot=(.13, .04, .36), lfoot=(-.14, .10, -.06)),
  3: dict(hip=(-.02, -.04, -.03), yaw=32, lean=22, twist=15, rfoot=(.14, .24, .34), lfoot=(-.15, .26, -.20)),
  4: dict(hip=(-.02, -.06, -.01), yaw=36, lean=27, twist=17, rfoot=(.14, .23, .32), lfoot=(-.15, .22, -.26)),
  5: dict(hip=(-.01, -.08, .02), yaw=32, lean=25, twist=14, rfoot=(.14, .20, .32), lfoot=(-.15, .18, -.30)),
}
def merge(a, b): return {t: dict(a.get(t, {}), **b.get(t, {})) for t in sorted(set(a) | set(b))}
SHIDEN = merge(S_AIR, {**{t: GRIP for t in (0, 1, 3, 4)}, 5: dict(saya=0, sho=(.8, .4, -.8), hand=(-.06, 1.00, .56), pole=(.8, -.5, .1), blade=(-.90, -.05, -.42), edge=(-.25, .90, .40)), **S_CUT})
WAKI = dict(saya=0, slide=0, lsaya=1, sho=(1, .4, -.8), pole=(.7, -.3, .3), lpole=(-.8, -.2, -.7), left=(-.33, .84, .10))
SHIDEN_D = merge(S_AIR, {
  0: dict(WAKI, sho=(0, 0, 0), hand=(.04, 1.02, .56), blade=(-.86, .22, .46), edge=(.40, -.25, .88)),
  1: dict(hand=(-.08, 1.00, .52), blade=(-.98, .10, .15), edge=(.15, 0, .98)),
  # 抜いている時は、刀を左脇に引きつけて溜める（脇構え）
  3: dict(WAKI, hand=(-.20, 1.00, .42), blade=(-.86, -.02, -.51), edge=(-.51, 0, .86)),
  4: dict(WAKI, hand=(-.21, .98, .40), blade=(-.80, -.05, -.60), edge=(-.60, 0, .80)),
  5: dict(hand=(-.14, 1.03, .54), blade=(-.98, 0, -.05), edge=(-.05, 0, .98), sho=(.5, 0, -.4)), **S_CUT})
# ---------------------------------------------------------------- 魂縫い: 抜くのは 2、突いて糸を撃つのは 6、鞘 23
M_THRUST = {
  # 右肩を深く引いて切っ先を敵へ向け、左手で狙いをつける
  4: dict(hip=(.03, -.17, -.12), yaw=-36, lean=8, twist=-16, saya=0, lsaya=0, sho=(0, 0, 0), hand=(.36, 1.20, -.10), pole=(.8, .1, -.6), blade=(-.10, .03, .99), edge=(.35, -.93, .06), left=(-.14, 1.28, .56), lpole=(-.8, -.6, 0), rfoot=(.16, 0, -.36), lfoot=(-.14, .03, .30)),
  5: dict(hip=(.02, -.19, .04), yaw=-14, lean=13, twist=-6, hand=(.30, 1.20, .30), pole=(.8, -.4, -.4), blade=(-.05, .03, 1), edge=(.2, -.98, .03), left=(-.34, 1.08, .40), lfoot=(-.14, .05, .50)),
  # 腰から突き出す。左足で踏みこみ、右足は伸ばして蹴る
  6: dict(hip=(0, -.22, .20), yaw=26, lean=18, twist=13, hand=(.10, 1.28, 1.04), pole=(.8, -.6, 0), blade=(0, .06, 1), edge=(0, -1, .06), left=(-.36, .92, .16), lpole=(-.8, -.2, -.7), lsaya=1, rfoot=(.15, 0, -.35), lfoot=(-.14, 0, .58)),
  7: dict(hip=(0, -.24, .23), yaw=31, lean=20, twist=16, hand=(.07, 1.28, 1.12), blade=(0, .05, 1), edge=(0, -1, .05)),
  # 糸が張るのを受けて、切っ先を向けたまま踏ん張る
  10: dict(hip=(0, -.23, .19), yaw=28, lean=16, twist=14, hand=(.09, 1.28, 1.02), blade=(0, .09, 1), edge=(0, -1, .09)),
  15: dict(hip=(0, -.21, .18), yaw=26, lean=15, twist=13, hand=(.10, 1.27, .98), blade=(0, .07, 1), edge=(0, -1, .07), pole=(.8, -.6, 0), rfoot=(.15, 0, -.35), lfoot=(-.14, 0, .58)),
  # 刀を引き、切っ先を返して鯉口へ → 納刀
  17: dict(hip=(.01, -.18, .14), yaw=10, lean=12, twist=4, hand=(.30, 1.20, .56), pole=(.9, -.5, 0), blade=(.10, .60, .79), edge=(.60, -.60, .40)),
  18: dict(hand=(.26, 1.20, .60), blade=(-.36, .76, .54), edge=(.90, .40, .05), rfoot=(.14, .05, -.30)),
  19: dict(hip=(.01, -.16, .12), yaw=8, lean=13, twist=4, hand=(.15, 1.12, .62), pole=(.9, -.4, .1), blade=(-.90, .34, .20), edge=(.34, .94, -.05), rfoot=(.13, 0, -.20)),
  20: dict(OUT, slide=6.5, hip=(0, -.15, .10), yaw=13, lean=15, twist=8, lfoot=(-.14, 0, .58)),
  22: dict(OUT, slide=2, hip=(0, -.14, .07), yaw=16, lean=16, twist=9, lfoot=(-.14, .03, .30)),
  23: dict(GRIP, hip=(0, -.12, .05), yaw=16, lean=15, twist=9, rfoot=(.13, 0, -.14), lfoot=(-.14, 0, .20)),
  26: REST,
}
MEISHI = {
  0: dict(GRIP, hip=(0, -.10, -.02), yaw=16, lean=15, twist=8, rfoot=(.13, 0, -.12), lfoot=(-.14, 0, .16)),
  1: dict(GRIP, slide=1.5, hip=(0, -.12, -.03), yaw=14),
  2: dict(saya=0, sho=(0, 0, 0), hip=(.01, -.13, -.05), yaw=0, lean=12, twist=0, hand=(.10, 1.10, .60), pole=(.8, -.4, .1), blade=(-.92, .12, -.37), edge=(.1, .99, .05)),
  3: dict(yaw=-20, lean=9, twist=-9, hand=(.34, 1.26, .30), pole=(.9, -.1, -.3), blade=(-.62, .42, .66), edge=(.75, .50, .40), lsaya=.6, left=(-.24, 1.16, .46), rfoot=(.15, .04, -.26)), **M_THRUST}
MEISHI_D = {
  0: dict(hip=(.01, -.08, -.01), yaw=-6, lean=8, twist=-4, saya=0, slide=0, lsaya=1, sho=(0, 0, 0), hand=(.32, 1.10, .46), pole=(.8, -.5, -.2), blade=(-.10, .42, .90), edge=(.10, -.90, .42), left=(-.33, .84, .10), lpole=(-.8, -.2, -.7), rfoot=(.13, 0, -.12), lfoot=(-.14, 0, .16)),
  2: dict(hip=(.02, -.13, -.06), yaw=-22, twist=-10, hand=(.38, 1.18, .18), pole=(.8, -.1, -.5), blade=(-.10, .20, .97), edge=(.25, -.95, .20), lsaya=.4, left=(-.26, 1.12, .44), rfoot=(.15, .04, -.26)), **M_THRUST}
if __name__ == '__main__':
    d = '（肘・膝つき。tools/player_anim/arts.py）'
    for n, k, t in (('art_uchigatana', UCHI, '打刀・一閃（低く構えて溜め、一蹴りで駆け抜けて抜き打つ）'), ('art_uchigatana_drawn', UCHI_D, '打刀・一閃（抜いた状態から。先に納める）'),
                    ('art_shiden', SHIDEN, '紫電一閃（後ろへ跳びながら抜き打つ）'), ('art_shiden_drawn', SHIDEN_D, '紫電一閃（抜いた状態から。脇構えに引いて斬る）'),
                    ('art_meishi', MEISHI, '冥糸・魂縫い（抜いて引き絞り、突き出して切っ先から糸を撃つ）'), ('art_meishi_drawn', MEISHI_D, '冥糸・魂縫い（抜いた状態から）')):
        print(n); step(k, 'saya', 'lsaya', 'sho', 'slide', 'reach'); rig.write(n, t + d, rig.animate(k, steady=True), max(k), max(k))
