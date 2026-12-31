"""鎖蛇（蛇腹刀）の動き（肘・膝つき）。python3 kusari.py で書き出す。時刻と刀身の向き（blade）は KusariPlan の振りと合わせる。
  art_kusarihebi         刀 → 鞭: 抜く 2、薙ぎ 5〜9（左→右）、返し 12.5〜16.5（右→左）、振りかぶり 18〜24、叩きつけ 24〜26.6、刃が戻る 31.5〜41.5、構え直す 48
  art_kusarihebi_close   鞭 → 刀: 右へ引いて 3、薙ぎ 4〜8（右→左）、刃が戻る 9〜17.4、鞘 21
  whip_*                 鞭のままの通常攻撃（light_2・light_3・弾き・構えは、ふつうの刀の動きをそのまま使う）
"""
import copy
import rig
from light_combo import L1, tail
from moves import REST as REST0, GRIP as GRIP0, HEAVY, STOP_R, STOP_L, step
from arts import OUT
REST = dict(REST0, slide=0); GRIP = dict(GRIP0, slide=0)
CORE = {
  # 左の腰だめに引きつける。親指でつまみを押し、掛け金が順に跳ね上がる
  4: dict(hip=(-.02, -.18, -.06), yaw=30, lean=20, twist=16, saya=0, lsaya=1, sho=(1, .4, -.8), hand=(-.16, 1.06, .44), pole=(.7, -.4, .3), blade=(-.88, -.06, -.46), edge=(-.46, 0, .88), rfoot=(.14, 0, .30), lfoot=(-.15, 0, -.30)),
  5: dict(hip=(-.02, -.20, -.04), yaw=34, lean=22, twist=18, hand=(-.18, 1.05, .44), blade=(-.88, -.10, -.47), edge=(-.47, 0, .88)),
  # 右足で踏みこみ、腰から大きく薙ぐ
  7: dict(hip=(0, -.20, .10), yaw=8, lean=15, twist=2, sho=(0, 0, 0), hand=(.12, 1.16, .68), pole=(.8, -.6, 0), blade=(-.30, -.05, .95), edge=(.95, 0, .30), lsaya=0, left=(-.40, 1.02, .22), lpole=(-.8, -.5, -.3), rfoot=(.14, .05, .50), lfoot=(-.16, 0, -.34)),
  9: dict(STOP_R, hip=(.05, -.22, .18), yaw=-20, lean=11, twist=-16, hand=(.60, 1.18, .40), blade=(.99, .02, .14), edge=(.14, 0, -.99), left=(-.34, 1.06, .62), lpole=(-.8, -.6, 0), rfoot=(.14, 0, .58), lfoot=(-.16, 0, -.36)),
  # 手首を返して、右の後ろへ引く
  11: dict(reach=.6, az=78, el=6, hip=(.06, -.18, .12), yaw=-32, lean=5, twist=-22, hand=(.62, 1.34, .10), pole=(.8, -.5, -.5), blade=(.92, .18, -.36), edge=(-.36, .10, -.92), left=(-.22, 1.10, .72)),
  12: dict(reach=.3, hip=(.06, -.18, .10), yaw=-34, lean=5, twist=-23, hand=(.60, 1.36, .06), blade=(.92, .16, -.37), edge=(-.37, .10, -.92), lfoot=(-.16, .02, -.20)),
  # 左足を踏みこんで、右から左へ返す
  14: dict(reach=0, hip=(.02, -.20, .16), yaw=-6, lean=13, twist=-2, hand=(.28, 1.20, .68), pole=(.8, -.6, -.1), blade=(.50, .06, .86), edge=(-.86, 0, .50), left=(-.42, 1.02, .28), lpole=(-.8, -.5, -.3), lfoot=(-.15, .06, .36), rfoot=(.15, 0, .30)),
  16: dict(STOP_L, hip=(-.03, -.23, .20), yaw=24, lean=16, twist=16, hand=(-.12, 1.12, .62), blade=(-.97, .02, .24), edge=(-.24, 0, -.97), left=(-.46, 1.0, -.08), lpole=(-.5, .1, -.9), lfoot=(-.15, 0, .56), rfoot=(.15, 0, .02)),
  17: dict(STOP_L, hip=(-.03, -.23, .20), yaw=27, lean=16, twist=18, hand=(-.14, 1.14, .60), blade=(-.99, .05, .08), edge=(-.08, 0, -.99)),
  # 左の肩から頭の後ろへ、両手で大きく振りかぶる
  19: dict(reach=0, hip=(-.01, -.12, .10), yaw=20, lean=4, twist=10, hand=(-.18, 1.52, .38), pole=(.8, -.2, .5), blade=(-.86, .50, -.10), edge=(-.50, -.86, 0), left=(-.32, 1.36, .30), grip=.3, lpole=(-.9, -.4, .1)),
  21: dict(hip=(0, -.02, .04), yaw=6, lean=-6, twist=2, hand=(.02, 1.80, .24), pole=(1, 0, .2), blade=(-.30, .94, -.22), edge=(-.10, .20, .97), grip=1, lpole=(-1, .1, .3), rfoot=(.14, .10, .14)),
  23: dict(hip=(0, .02, 0), yaw=0, lean=-13, twist=0, hand=(.05, 1.88, .08), blade=(0, .62, -.78), edge=(0, .78, .62), rfoot=(.13, .16, .28), lfoot=(-.15, 0, .16)),
  24: dict(hip=(0, .02, .03), lean=-13, hand=(.05, 1.88, .08), blade=(0, .58, -.81), edge=(0, .81, .58)),
  # 右足で踏みこみ、全身で正面へ叩きつける
  25: dict(hip=(0, -.06, .14), lean=6, hand=(.05, 1.74, .42), pole=(.9, -.4, 0), blade=(0, .92, .39), edge=(0, -.39, .92), rfoot=(.13, .05, .56), lfoot=(-.15, 0, -.06)),
  26: dict(hip=(0, -.22, .22), lean=26, hand=(.04, 1.14, .66), pole=(.8, -.6, 0), blade=(0, .02, 1), edge=(0, -1, .02), lpole=(-.8, -.6, 0), rfoot=(.13, 0, .66), lfoot=(-.15, 0, -.18)),
  27: dict(hip=(0, -.28, .23), lean=33, hand=(.03, .98, .64), blade=(0, -.24, .97), edge=(0, -.97, -.24)),
  31: dict(hip=(0, -.27, .22), lean=31, hand=(.03, 1.0, .62), blade=(0, -.22, .97), edge=(0, -.97, -.22), grip=1),
}
READY = dict(reach=0, saya=0, lsaya=0, slide=0, sho=(0, 0, 0), grip=0, hand=(.36, .98, .34), pole=(.8, -.5, -.4), blade=(.18, -.10, .98), edge=(0, -.99, -.10), left=(-.34, .84, .10), lpole=(-.6, -.4, -.6))
END_ = dict(REST, grip=0)
def ease_out(k, hold, mid, end):
    """振り終えた姿勢を hold まで保ち、足を引き寄せて、鞭を右手に下げた自然体へ"""
    f = {}
    for t in sorted(k): f.update(k[t])
    k[hold] = dict(f); k[mid] = dict(READY, hip=(.01, -.08, .08), yaw=-4, lean=6, twist=-3, rfoot=(.12, .05, .26), lfoot=(-.13, 0, -.12)); k[end] = END_
TP = {0: dict(GRIP, hip=(0, -.10, -.02), yaw=16, lean=16, twist=8, rfoot=(.13, 0, .20), lfoot=(-.14, 0, -.20)),
      1: dict(GRIP, slide=1.5, hip=(0, -.13, -.03), yaw=20),
      2: dict(saya=0, sho=(1, .4, -.8), hip=(-.01, -.15, -.04), yaw=20, lean=17, twist=10, hand=(-.02, 1.04, .54), pole=(.8, -.4, .1), blade=(-.92, .05, -.38), edge=(-.38, .2, .90)), **CORE}
TP_D = {0: dict(hip=(0, -.08, 0), yaw=2, lean=8, twist=2, saya=0, slide=0, lsaya=1, sho=(0, 0, 0), hand=(.22, 1.12, .56), pole=(.8, -.5, 0), blade=(-.50, .55, .66), edge=(.60, .70, -.30), left=(-.33, .84, .10), lpole=(-.8, -.2, -.7), rfoot=(.13, 0, .18), lfoot=(-.14, 0, -.18)),
        2: dict(hip=(-.01, -.13, -.03), yaw=16, lean=15, twist=9, hand=(-.02, 1.06, .56), blade=(-.94, .10, .10), edge=(-.10, .2, .95), sho=(.6, .2, -.4)), **CORE}
def held(k, last, end):
    """一人称用: 振り終えた構え（last）のまま end まで。目の前で、刃が 1 枚ずつ戻ってくるのを見せる"""
    f = {}; o = {t: d for t, d in k.items() if t <= last}
    for t in sorted(o): f.update(o[t])
    o[end] = f; return o
FRONT = dict(hand=(.30, 1.10, .56), pole=(.9, -.5, 0), blade=(-.26, .30, .92), edge=(-.08, -.95, .30), grip=0)      # 一人称: 切っ先を少し起こして、戻ってくる刃がよく見える構え
def raised(k, last, t, end): return held({**{q: d for q, d in k.items() if q <= last}, t: dict(FRONT)}, t, end)
TP_F = raised(TP, 27, 33, 43)
ease_out(TP, 37, 43, 48); ease_out(TP_D, 37, 43, 48)
def arms(d): return {k: v for k, v in d.items() if k in ('hand', 'pole', 'blade', 'edge', 'left', 'lpole', 'grip', 'reach', 'az', 'el', 'sho')}
# ---------------------------------------------------------------- 鞭 → 刀
CLOSE = {
  0: dict(READY, hip=(.01, -.08, .02), yaw=-8, lean=6, twist=-6, hand=(.44, 1.16, .34), blade=(.80, .10, .59), edge=(.59, 0, -.80), rfoot=(.13, 0, .14), lfoot=(-.14, 0, -.10)),
  3: dict(CORE[11], reach=.4, saya=0, lsaya=0, slide=0, sho=(0, 0, 0), rfoot=(.14, 0, .20), lfoot=(-.15, .03, -.10)),
  4: dict(CORE[12], rfoot=(.14, 0, .20), lfoot=(-.15, .05, .04)),
  6: dict(CORE[14], lfoot=(-.15, .04, .40), rfoot=(.15, 0, .16)),
  8: dict(CORE[16], lfoot=(-.15, 0, .52), rfoot=(.15, 0, .02)),
  9: CORE[17],
  # 引き寄せながら縮める。刃が音を立てて噛み合い、一本の刀に戻る
  12: dict(reach=0, hip=(-.01, -.18, .14), yaw=18, lean=12, twist=11, hand=(-.02, 1.22, .56), pole=(.8, -.5, .1), blade=(-.86, .34, .38), edge=(-.38, 0, -.92), left=(-.42, .98, .10), lpole=(-.8, -.3, -.5)),
  15: dict(hip=(.01, -.13, .10), yaw=6, lean=8, twist=2, hand=(.22, 1.28, .52), pole=(.9, -.5, -.1), blade=(-.30, .84, .45), edge=(-.10, -.50, .86), lfoot=(-.14, 0, .40)),
  16: dict(hand=(.23, 1.27, .53), blade=(-.36, .82, .44), edge=(-.10, -.50, .86)),
  18: dict(hip=(.01, -.13, .08), yaw=8, lean=12, twist=4, hand=(.13, 1.12, .61), pole=(.9, -.4, .1), blade=(-.90, .34, .24), edge=(.34, .93, -.05), lsaya=1, lfoot=(-.14, .05, .24)),
  19: dict(OUT, slide=6.5, hip=(0, -.12, .06), yaw=13, lean=14, twist=8),
  21: dict(GRIP, hip=(0, -.10, .04), yaw=15, lean=14, twist=8, lfoot=(-.13, 0, .06), rfoot=(.13, 0, .06)),
  24: REST,
}
# ---------------------------------------------------------------- 左クリック 1 段目: 右の肩へ引き上げて、右上から左下へ
LIGHT = {0: dict(READY, hip=(.01, -.06, .02), yaw=-4, lean=4, twist=-4, hand=(.40, 1.12, .40), blade=(.55, .40, .73), edge=(.2, -.90, .35), rfoot=(.12, 0, .08), lfoot=(-.13, 0, -.12)),
         2: dict(hip=(.03, -.06, -.03), yaw=-12, lean=-2, twist=-10, hand=(.48, 1.48, .30), pole=(1, -.3, -.1), blade=(.80, .55, .20), edge=(.2, .1, -.97), left=(-.30, 1.10, .40), lpole=(-.8, -.6, 0)),
         **{t: dict(L1[t], sho=(0, 0, 0)) for t in (4, 5, 6, 7, 8, 9, 12)}}
tail(LIGHT, 17, 23, 29, hand=(-.02, .92, .46), blade=(-.55, -.05, .83), edge=(-.1, -.98, -.1), left=(-.42, .84, .02), rfoot=(.12, .06, .22))
LIGHT[29] = END_
# ---------------------------------------------------------------- 右クリック: 左の脇に引いて溜め、横一文字に薙ぐ
WAKI = dict(saya=0, slide=0, lsaya=1, sho=(1, .4, -.8), pole=(.7, -.3, .3), lpole=(-.8, -.2, -.7), left=(-.33, .84, .10), grip=0)
HV = {0: dict(READY, hip=(0, -.08, 0), yaw=4, lean=8, twist=2, hand=(.24, 1.08, .50), blade=(-.40, .10, .91), edge=(-.91, 0, -.40), rfoot=(.13, 0, .20), lfoot=(-.14, 0, -.20)),
      4: dict(WAKI, hip=(-.02, -.20, -.05), yaw=32, lean=24, twist=14, hand=(-.18, 1.02, .44), blade=(-.86, -.10, -.50), edge=(-.50, 0, .86), rfoot=(.14, 0, .34), lfoot=(-.16, 0, -.32)),
      11: dict(WAKI, hip=(-.03, -.25, -.08), yaw=38, lean=28, twist=18, hand=(-.22, 1.00, .38), blade=(-.74, -.12, -.66), edge=(-.66, 0, .74), look=2),
      12: dict(HEAVY[12], hand=(-.10, 1.02, .52), blade=(-.86, -.08, -.50), edge=(-.50, 0, .86)),
      **{t: dict(HEAVY[t], slide=0) for t in (13, 14, 15, 16, 17, 26)}}
HV[13] = dict(HV[13], lsaya=0, left=(-.42, 1.0, .22), lpole=(-.8, -.4, -.4)); ease_out(HV, 29, 35, 41)
# ---------------------------------------------------------------- 左長押し: 頭の上で振り回す（手首だけが回る）
def around(az, el=.14):
    import math
    a = math.radians(az); return dict(blade=(math.sin(a), el, math.cos(a)), edge=(math.cos(a), 0, -math.sin(a)))
AZ = {4: -10, 5: 60, 6: 120, 7: 180, 8: 240, 9: 300, 10: 360, 11: 420, 12: 460, 13: 478}
FL = {0: dict(READY, hip=(0, -.08, 0), yaw=4, lean=6, twist=2, hand=(.20, 1.24, .52), blade=(-.70, .15, .70), edge=(.70, 0, .70), rfoot=(.13, 0, .16), lfoot=(-.14, 0, -.18)),
      2: dict(hip=(0, -.12, .02), yaw=12, lean=8, twist=8, hand=(.06, 1.52, .46), pole=(.9, -.3, .2), blade=(-.98, .15, .10), edge=(.10, 0, .98), left=(-.40, 1.0, .20), lpole=(-.8, -.4, -.4)),
      **{t: dict(around(az), hip=(.03 * (1 if t % 6 < 3 else -1), -.08, .06), yaw=-6, lean=2, twist=-4, hand=(.22, 1.86, .18), pole=(1, -.1, .1), left=(-.40, 1.04, .26)) for t, az in AZ.items()},
      16: dict(STOP_R, hip=(.04, -.18, .14), yaw=-18, lean=8, twist=-14, hand=(.60, 1.20, .40), left=(-.34, 1.04, .56), lpole=(-.8, -.6, 0), rfoot=(.14, 0, .36), lfoot=(-.15, 0, -.26))}
# 一人称では、振り終わりに刀を正面へ戻して、刃が戻ってくるのを見せる
FL_F = raised(FL, 13, 17, 26)
ease_out(FL, 23, 29, 35)
# ---------------------------------------------------------------- 右長押し: 沈んで溜め、突っ込みながら薙ぎ、返し、叩きつける
DS = {0: HV[0],
      4: dict(WAKI, hip=(-.02, -.28, -.08), yaw=34, lean=34, twist=14, hand=(-.18, .98, .44), blade=(-.86, -.14, -.50), edge=(-.50, 0, .86), rfoot=(.15, 0, .36), lfoot=(-.17, 0, -.40), look=2),
      9: dict(WAKI, hip=(-.03, -.33, -.12), yaw=39, lean=40, twist=17, hand=(-.22, .96, .38), blade=(-.76, -.14, -.64), edge=(-.64, 0, .76), rfoot=(.15, 0, .36), lfoot=(-.17, 0, -.42), look=0),
      10: dict(CORE[5], hip=(.02, -.18, .06), lean=28, rfoot=(.14, .16, .42), lfoot=(-.15, .03, -.50)),
      12: dict(CORE[7], hip=(0, -.18, .12), rfoot=(.14, .06, .56), lfoot=(-.16, .05, -.42)), 13: dict(CORE[9], hip=(.05, -.22, .18), left=(-.34, 1.06, .62)),
      15: CORE[12], 17: CORE[14], 18: CORE[16], 19: CORE[17], 20: CORE[19], 21: CORE[21], 22: CORE[23], 23: CORE[24], 24: CORE[25], 25: CORE[26], 26: CORE[27], 30: CORE[31]}
DS_F = raised(DS, 26, 30, 40)
ease_out(DS, 37, 42, 48)
def first_person(k, end, sheathe=None):
    """一人称の腕: 体は動かさず、手を目の前まで上げる。end で終わる（その先は、いつもの一人称の構えが引き継ぐ）"""
    o = {t: copy.deepcopy(d) for t, d in k.items() if t <= end}
    for t, d in o.items():
        d['hip'] = (0, 0, 0)
        for n in ('yaw', 'lean', 'twist'): d[n] = 0
        d['rfoot'] = (.111, 0, 0); d['lfoot'] = (-.111, 0, 0)
        d['sho'] = (0, 0, 0); d['grip'] = 0; d['lsaya'] = 0; d['saya'] = 0; d['slide'] = 0
        d['left'] = (-.36, .98, .30)
        # 腕を伸ばしきる所は、画面の外へ出ないように
        far = d.get('reach', 0) > .5 or (d.get('hand', (0,))[0] > .55)
        d['reach'] = 0
        if 'hand' in d:
            x, y, z = d['hand']; d['hand'] = (x * .8 + .12, min(1.70, y + .24), max(.40, z + .06))
            if far: d['hand'] = (.60, 1.42, .46) if d['blade'][0] > 0 else (-.13, 1.37, .61)
        if sheathe and t >= sheathe: d.update(hand=(.02, 1.02, .50), blade=(-.86, .02, -.40), edge=(.1, .98, .1))
        if sheathe and t == end: d.update(REST, grip=0)
    return o
if __name__ == '__main__':
    d = '（肘・膝つき。tools/player_anim/kusari.py）'
    TP0 = dict(TP_F); TP0[0] = dict(TP[0], hand=(-.02, .90, .40), blade=(-.90, .10, -.30), edge=(-.2, .2, .9))
    W = [('art_kusarihebi', TP, '鎖蛇・大蛇薙ぎ（薙ぎながら伸び、返しの薙ぎ、叩きつけ。そのまま鞭で構える）'), ('art_kusarihebi_drawn', TP_D, '鎖蛇・大蛇薙ぎ（抜いた状態から）'), ('art_kusarihebi_fp', first_person(TP0, 43), '鎖蛇・大蛇薙ぎ（一人称の腕）'),
         ('art_kusarihebi_close', CLOSE, '鎖蛇・鞭を薙ぎながら縮めて、刀に戻して納める'), ('art_kusarihebi_close_fp', first_person(CLOSE, 24, 19), '鎖蛇・刀に戻す（一人称の腕）'),
         ('whip_light_1', LIGHT, '鎖蛇の鞭: 右上から左下へ'), ('whip_heavy', HV, '鎖蛇の鞭: 溜めて横一文字'),
         ('whip_flurry', FL, '鎖蛇の鞭: 頭の上で振り回す'), ('whip_flurry_fp', first_person(FL_F, 26), '鎖蛇の鞭: 振り回す（一人称の腕）'),
         ('whip_dash_storm', DS, '鎖蛇の鞭: 突っ込みながら薙ぎ、返し、叩きつけ'), ('whip_dash_storm_fp', first_person(DS_F, 40), '鎖蛇の鞭: 突進（一人称の腕）')]
    for n, k, t in W:
        print(n); k = copy.deepcopy(k); step(k, 'saya', 'lsaya', 'sho', 'slide', 'reach'); r = rig.animate(k, steady=True)
        if n.endswith('_fp'):                               # 腕と刀だけ
            for t_ in r: r[t_] = {q: v for q, v in r[t_].items() if q[0] in ('rightArm', 'leftArm', 'rightItem')}
        rig.write(n, t + d, r, max(k), max(k))
