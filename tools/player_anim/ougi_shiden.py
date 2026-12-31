"""紫電の技・奥義の体の動き（肘・膝つき）。python3 ougi_shiden.py [名前...] で書き出す。
時刻は、それぞれの筋書き（UltimateManager / ChikuraiManager / RaikyoManager / GokuPlan / RaieiPlan / JorogumoManager / ShinkokuPlan）と合わせる。
hold(...) を付けた動きは、最後の構えを保ったまま（かすかに息をしながら）次の動きを待つ。
"""
import math, sys
import rig
from moves import step, STOP_R
from arts import REST, GRIP, OUT
ST = ('saya', 'lsaya', 'sho', 'slide', 'thru', 'grip', 'face', 'reach')
FREE = dict(reach=0, saya=0, slide=0, thru=0, lsaya=0, sho=(0, 0, 0), grip=0, face=0)          # 鞘にも柄にも触れていない
ONE = dict(FREE, lsaya=1, left=(-.33, .84, .10), lpole=(-.8, -.2, -.7))               # 右手だけで刀を持ち、左手は鞘
TWO = dict(FREE, grip=1, left=(-.05, 1.2, .4), lpole=(-.8, -.6, 0))                    # 両手持ち
UP2 = dict(pole=(1, .1, .3), lpole=(-1, .1, .3))
CLIPS = {}
STOP_X = {k: v for k, v in STOP_R.items() if k != 'reach'}      # 腕の向きだけ（reach は別に書く）
def clip(name, desc, keys, hold=None):
    """hold: 最後の構えを保つ1周の長さ（tick）。息の分だけ腰と手が上下する"""
    keys[0] = {**dict(FREE), **keys[0]}; step(keys, *ST); end = max(keys); loop = None
    if hold:
        k = {}
        for t in sorted(keys): k.update(keys[t])
        a = dict(k); h = a['hip']; g = a['hand']
        b = dict(a, hip=(h[0], h[1] - .012, h[2]), lean=a['lean'] + .8, hand=(g[0], g[1] - .010, g[2]))
        loop = end; keys[end + hold // 2] = b; keys[end + hold] = a; end = end + hold - 1
    CLIPS[name] = (desc, keys, end, loop)

# ================================================================ 1. 奥義・刻断ち（抜刀 45、振りかぶり 66、斬る 86、納刀 186）
CUT2 = {   # 両手で真っ向から断つ（0 = 振りかぶりきった所、2 = 刀身が水平）
  0: dict(TWO, **UP2, hip=(0, .01, .06), yaw=0, lean=-13, twist=0, hand=(.05, 1.88, .04), blade=(0, .05, -1), edge=(0, 1, .05), rfoot=(.12, .09, .26), lfoot=(-.15, .05, -.14)),
  1: dict(hip=(0, -.03, .10), lean=4, hand=(.05, 1.80, .38), blade=(0, .97, .25), edge=(0, -.25, .97), rfoot=(.12, .05, .46)),
  2: dict(hip=(0, -.15, .18), lean=20, hand=(.04, 1.32, .60), pole=(.8, -.6, 0), lpole=(-.8, -.6, 0), blade=(0, .30, .95), edge=(0, -.95, .30), rfoot=(.12, 0, .54), lfoot=(-.15, 0, -.30)),
  3: dict(hip=(0, -.28, .20), lean=33, hand=(.03, .84, .56), blade=(0, -.42, .91), edge=(0, -.91, -.42)),
  4: dict(hip=(0, -.31, .20), lean=36, hand=(.03, .77, .52), blade=(0, -.52, .85), edge=(0, -.85, -.52)),
}
def at(t0, d, step_=1): return {t0 + t * step_: dict(k) for t, k in d.items()}
DRAW_SLOW = {   # ゆっくり抜く（0 = 鯉口を切る、16 = 切っ先が抜ける）。刀身はずっと鯉口を通る
  0: dict(GRIP, slide=1.2, hip=(0, -.15, 0), yaw=17, lean=15, twist=10),
  6: dict(OUT, slide=6, yaw=10, lean=13, twist=5),
  9: dict(ONE, thru=1, yaw=4, lean=11, twist=1, hand=(.14, 1.12, .62), pole=(.8, -.3, .1), blade=(-.7, -.4, -.5), edge=(-.2, .9, -.1)),
  13: dict(hip=(0, -.12, .02), yaw=-6, lean=8, twist=-6, hand=(.44, 1.26, .56), pole=(.8, -.5, 0), blade=(-.85, -.45, -.2), edge=(-.3, .9, 0)),
  16: dict(yaw=-10, lean=6, twist=-9, hand=(.60, 1.33, .42), pole=(.8, -.6, -.2), blade=(-.95, -.25, -.1), edge=(-.2, .95, .1)),
}
clip('ult_tokitachi', '奥義・刻断ち: 深く構え、鯉口を切ってゆっくり抜き、両手で振りかぶって断つ。静かに納める', {
  0: dict(REST, thru=0, face=0),
  8: dict(REST, thru=0, face=0, lsaya=1, hip=(0, -.03, 0), yaw=5, lean=5, twist=3, left=(-.33, .84, .10), lpole=(-.8, -.2, -.7), rfoot=(.13, 0, .10), lfoot=(-.13, 0, -.12)),
  16: dict(GRIP, thru=0, hip=(0, -.09, 0), yaw=13, lean=12, twist=8, rfoot=(.13, 0, .16), lfoot=(-.14, 0, -.18)),
  30: dict(GRIP, hip=(0, -.14, 0), yaw=16, lean=15, twist=10, look=2),
  43: dict(GRIP, hip=(0, -.16, -.01), yaw=18, lean=17, twist=11, look=2),
  **at(45, DRAW_SLOW),
  64: dict(ONE, hip=(0, -.08, .02), yaw=-4, lean=4, twist=-4, hand=(.44, 1.36, .56), pole=(.9, -.5, 0), blade=(-.62, .62, .48), edge=(-.45, -.70, .55), look=4),
  68: dict(TWO, hip=(0, -.05, .02), yaw=0, lean=1, twist=0, hand=(.10, 1.36, .54), pole=(.9, -.4, .1), blade=(-.05, .99, .10), edge=(0, -.10, .99), lpole=(-.9, -.4, .1)),
  # 天へ伸び上がるように、ゆっくり振りかぶる
  76: dict(TWO, **UP2, hip=(0, .0, .03), lean=-6, hand=(.06, 1.86, .16), blade=(0, .60, -.80), edge=(0, .80, .60), rfoot=(.12, .03, .20), lfoot=(-.15, .02, -.14)),
  83: dict(TWO, **UP2, hip=(0, .01, .05), lean=-13, hand=(.05, 1.88, .04), blade=(0, .08, -1), edge=(0, 1, .08), rfoot=(.12, .09, .26), lfoot=(-.15, .05, -.14)),
  **at(84, CUT2),
  # 残心（空間が裂けていくのを見届ける）
  112: dict(hip=(0, -.27, .19), lean=31, hand=(.03, .82, .52), blade=(0, -.44, .90), edge=(0, -.90, -.44)),
  140: dict(hip=(0, -.25, .18), lean=29, hand=(.03, .84, .52), blade=(0, -.42, .91), edge=(0, -.91, -.42), rfoot=(.12, 0, .54), lfoot=(-.15, 0, -.30)),
  # 立ち上がり、血振り
  148: dict(TWO, hip=(0, -.09, .12), yaw=-2, lean=8, hand=(.08, 1.02, .52), blade=(.05, .25, .97), edge=(0, -.97, .25), rfoot=(.12, 0, .40)),
  151: dict(ONE, hip=(0, -.08, .10), yaw=-8, lean=5, twist=-5, hand=(.40, 1.24, .46), pole=(.8, -.6, -.2), blade=(.35, .70, .62), edge=(.45, -.70, .55), rfoot=(.12, 0, .34)),
  153: dict(yaw=-14, twist=-9, hand=(.54, .98, .36), blade=(.55, -.45, .70), edge=(.35, -.75, -.55)),
  157: dict(yaw=-13, twist=-9, hand=(.54, 1.00, .36), blade=(.55, -.42, .72), edge=(.35, -.77, -.53)),
  # 切っ先を鯉口へ送り、ゆっくり納める
  162: dict(ONE, thru=1, hip=(0, -.10, .08), yaw=-10, lean=7, twist=-9, hand=(.60, 1.32, .42), pole=(.8, -.6, -.2), blade=(-.95, -.25, -.1), edge=(-.2, .95, .1)),
  166: dict(thru=1, yaw=-5, lean=9, twist=-5, hand=(.44, 1.26, .55), pole=(.8, -.5, 0), blade=(-.85, -.45, -.2), edge=(-.3, .9, 0), rfoot=(.12, 0, .30)),
  171: dict(thru=1, hip=(0, -.11, .06), yaw=5, lean=12, twist=2, hand=(.14, 1.12, .62), pole=(.8, -.3, .1), blade=(-.7, -.4, -.5), edge=(-.2, .9, -.1)),
  174: dict(OUT, thru=0, slide=6, hip=(0, -.12, .05), yaw=11, lean=14, twist=6),
  183: dict(OUT, slide=1.6, hip=(0, -.12, .04), yaw=15, lean=15, twist=9, rfoot=(.12, 0, .24), lfoot=(-.14, 0, -.24)),
  186: dict(GRIP, hip=(0, -.13, .04), yaw=16, lean=16, twist=10),       # 鍔が鳴る
  190: dict(GRIP, hip=(0, -.12, .03), yaw=15, lean=14, twist=9, rfoot=(.12, 0, .20), lfoot=(-.14, 0, -.18)),
  198: dict(REST, thru=0, face=0)})

# ================================================================ 2. 迅雷降臨: 力が落ちてくるのを受け止め、体を開いて弾けさせる
clip('jinrai_cast', '紫電・迅雷降臨: 雷を身に受けて沈みこみ、胸を開いて弾けさせる', {
  0: dict(REST, thru=0, face=0),
  2: dict(hip=(0, -.24, .02), yaw=0, lean=30, hand=(.27, .96, .36), pole=(.9, -.1, -.3), blade=(.2, -.5, .84), edge=(0, -.84, -.5), left=(-.27, .96, .36), lpole=(-.9, -.1, -.3), rfoot=(.20, 0, .10), lfoot=(-.20, 0, -.10), look=-14),
  4: dict(hip=(0, -.27, .02), lean=33, hand=(.25, .95, .36), left=(-.25, .95, .36)),
  6: dict(hip=(0, -.02, -.02), lean=-13, hand=(.72, .98, -.06), pole=(.4, -.1, -1), blade=(.55, -.50, .66), edge=(.3, -.7, -.6), left=(-.72, .98, -.06), lpole=(-.4, -.1, -1), rfoot=(.22, 0, .14), lfoot=(-.22, 0, -.12), look=20),
  11: dict(hip=(0, -.05, -.01), lean=-9, hand=(.68, .94, -.02), left=(-.68, .94, -.02), look=14, rfoot=(.22, 0, .14), lfoot=(-.22, 0, -.12)),
  18: dict(REST, thru=0, face=0)})

# ================================================================ 3. 蓄雷: 刀を立てて雷を集める（満ちるのは 26、受けられるのは 52 まで）、鞘 60
FRONT = {   # 右から正面へ、切っ先を返して納める（0 = 刀を振った後、6 = 鞘の中）
  0: dict(ONE, hip=(.02, -.12, .06), yaw=-4, lean=9, twist=-3, hand=(.36, 1.22, .54), pole=(.9, -.5, 0), blade=(.10, .82, .56), edge=(.80, .25, -.50)),
  2: dict(ONE, hip=(0, -.13, .05), yaw=7, lean=12, twist=3, hand=(.15, 1.12, .62), pole=(.9, -.4, .1), blade=(-.88, .36, .28), edge=(.36, .93, -.05)),
  3: dict(OUT, slide=6.5, yaw=13, lean=15, twist=8),
  6: dict(GRIP, hip=(0, -.12, .03), yaw=16, lean=15, twist=9),
}
SEAL = dict(FREE, hand=(.06, 1.08, .44), pole=(.9, -.4, 0), blade=(0, 1, .06), edge=(0, -.06, 1), left=(-.08, 1.40, .50), lpole=(-.9, -.3, .1))
clip('chikurai_cast', '紫電・蓄雷: 抜いた刀を体の前に立て、左手を刀身に添えて雷を集める。満ちたら脇へ引いて待ち受ける', {
  0: dict(GRIP, thru=0, face=0, hip=(0, -.10, 0), yaw=16, lean=15, twist=9, rfoot=(.13, 0, .18), lfoot=(-.14, 0, -.18)),
  2: dict(ONE, yaw=6, lean=9, twist=3, hand=(.12, 1.10, .58), pole=(.8, -.4, .1), blade=(-.90, .15, -.35), edge=(.1, .95, .2)),
  4: dict(ONE, hip=(0, -.08, 0), yaw=0, lean=4, twist=0, hand=(.16, 1.16, .54), pole=(.9, -.4, 0), blade=(-.45, .85, .25), edge=(-.2, -.35, .92)),
  7: dict(SEAL, hip=(0, -.10, 0), lean=3, rfoot=(.18, 0, .16), lfoot=(-.18, 0, -.14)),
  # 集まるほどに、腰が沈んで力がこもる
  16: dict(SEAL, hip=(0, -.15, 0), lean=6, hand=(.06, 1.05, .45)),
  21: dict(SEAL, hip=(0, -.20, 0), lean=11, hand=(.06, 1.00, .44), left=(-.08, 1.30, .50), look=0),
  23: dict(SEAL, hip=(0, -.22, 0), lean=13, hand=(.06, .98, .43), left=(-.08, 1.27, .49)),
  # 満ちた: 脇へ引きつけ、左手を前へ
  25: dict(blade=(.24, .20, -.95), edge=(-.2, -.96, -.2)),
  26: dict(FREE, hip=(.02, -.24, -.05), yaw=-30, lean=12, twist=-14, hand=(.40, .98, -.08), pole=(.8, 0, -.7), blade=(.20, -.18, -.96), edge=(-.3, -.93, .1), left=(-.16, 1.26, .62), lpole=(-.8, -.6, 0), rfoot=(.18, 0, -.26), lfoot=(-.16, 0, .30), look=4),
  28: dict(blade=(.20, -.19, -.96), edge=(-.3, -.93, .1)),
  38: dict(hip=(.02, -.26, -.05), lean=13, hand=(.40, .96, -.08), blade=(.20, -.18, -.96), edge=(-.3, -.93, .1), left=(-.16, 1.24, .62)),
  51: dict(hip=(.02, -.24, -.05), yaw=-29, lean=12, twist=-14, hand=(.40, .98, -.07), pole=(.8, 0, -.7), blade=(.20, -.18, -.96), edge=(-.3, -.93, .1), left=(-.16, 1.26, .62), lpole=(-.8, -.6, 0), rfoot=(.18, 0, -.26), lfoot=(-.16, 0, .30)),
  **at(54, FRONT), 57: dict(OUT, slide=6.5, hip=(0, -.13, .04), yaw=13, lean=15, twist=8, rfoot=(.14, 0, -.10), lfoot=(-.14, 0, .18)),
  66: dict(REST, thru=0, face=0)})
clip('chikurai_burst', '紫電・蓄雷: 受けた攻撃を払い上げ、溜めた雷を放つ', {
  0: dict(ONE, hip=(.02, -.24, -.04), yaw=-26, lean=12, twist=-12, hand=(.42, .90, .06), pole=(.8, -.2, -.6), blade=(.35, -.50, -.79), edge=(.2, -.8, .5), rfoot=(.18, 0, -.20), lfoot=(-.16, 0, .30)),
  1: dict(yaw=-6, twist=-2, hand=(.36, .94, .46), pole=(.8, -.6, 0), blade=(.25, -.25, .94), edge=(.1, .97, .25)),
  2: dict(FREE, hip=(0, -.06, .10), yaw=6, lean=-6, hand=(.42, 1.70, .32), pole=(1, -.3, 0), blade=(.42, .90, .10), edge=(-.1, .1, -.99), left=(-.70, 1.10, .10), lpole=(-.5, -.1, -.9), rfoot=(.18, .05, .20), lfoot=(-.18, 0, .10)),
  3: dict(hip=(0, -.04, .10), lean=-12, hand=(.48, 1.74, .10), blade=(.55, .75, -.36), edge=(-.3, -.25, -.92), left=(-.74, 1.12, .0), rfoot=(.18, 0, .34), look=8),
  8: dict(hip=(0, -.08, .10), yaw=2, lean=-8, hand=(.50, 1.68, .12), left=(-.70, 1.06, .02), rfoot=(.18, 0, .34), lfoot=(-.18, 0, -.10), look=6),
  **at(11, FRONT), 24: dict(REST, thru=0, face=0)})

# ================================================================ 4. 雷鏡の反撃: 目にも止まらぬ連撃（10 tick）→ 締めの一閃 10、鞘 22
clip('raikyo_flurry', '雷鏡の反撃: 左右から目にも止まらぬ連撃を浴びせ、締めの横一閃で納める', {
  0: dict(ONE, hip=(-.02, -.16, .04), yaw=26, lean=16, twist=15, hand=(-.20, .98, .42), pole=(.7, -.3, .3), blade=(-.92, -.10, -.38), edge=(-.38, 0, .92), rfoot=(.15, 0, .24), lfoot=(-.15, 0, -.24)),
  1: dict(yaw=2, lean=12, twist=0, hand=(.22, 1.12, .68), pole=(.8, -.6, 0), blade=(.05, .06, .99), edge=(.99, 0, -.05)),
  2: dict(hip=(.03, -.14, .08), yaw=-24, lean=6, twist=-16, hand=(.54, 1.26, .36), pole=(.9, -.4, -.2), blade=(.92, .35, .10), edge=(.1, .5, -.85), rfoot=(.15, .04, .30)),
  3: dict(yaw=-14, lean=2, twist=-10, hand=(.42, 1.62, .34), pole=(1, -.3, 0), blade=(.35, .90, .22), edge=(-.45, -.05, .88)),
  4: dict(hip=(0, -.16, .12), yaw=8, lean=12, twist=6, hand=(.12, 1.24, .64), pole=(.8, -.6, -.1), blade=(.20, .22, .95), edge=(-.70, -.70, .1), rfoot=(.15, 0, .42)),
  5: dict(yaw=28, lean=20, twist=18, hand=(-.20, .88, .46), pole=(.6, -.2, .5), blade=(-.80, -.42, .43), edge=(-.1, .75, .65)),
  6: dict(yaw=2, lean=10, twist=0, hand=(.14, 1.24, .64), pole=(.8, -.6, -.1), blade=(0, .24, .97), edge=(.72, .69, 0), lfoot=(-.15, .04, -.14)),
  7: dict(hip=(.03, -.12, .12), yaw=-22, lean=0, twist=-16, hand=(.52, 1.52, .32), pole=(1, -.4, 0), blade=(.84, .54, .05), edge=(-.05, .2, .97)),
  8: dict(yaw=0, lean=12, twist=0, hand=(.22, 1.20, .68), pole=(.8, -.6, 0), blade=(.12, .08, .99), edge=(-.99, 0, .12), lfoot=(-.15, 0, -.08)),
  9: dict(hip=(-.03, -.22, .10), yaw=32, lean=20, twist=20, hand=(-.26, 1.00, .42), pole=(.6, -.2, .5), blade=(-.98, -.05, .10), edge=(.05, .60, .80), rfoot=(.15, .05, .40)),
  # 締めの一閃
  10: dict(hip=(.02, -.24, .18), yaw=0, lean=15, twist=-2, hand=(.26, 1.10, .72), pole=(.8, -.6, 0), blade=(.12, .05, .99), edge=(.99, 0, -.12), rfoot=(.15, 0, .60), lfoot=(-.16, 0, -.30)),
  11: dict(STOP_R, yaw=-18, lean=11, twist=-14, hand=(.60, 1.13, .42)),
  14: dict(STOP_R, hip=(.02, -.235, .18), yaw=-18, lean=11, twist=-14, hand=(.60, 1.13, .42), rfoot=(.15, 0, .60), lfoot=(-.16, 0, -.30)),
  **at(16, FRONT), 27: dict(REST, thru=0, face=0)})

# ================================================================ 5. 極磁雷葬
LOW = dict(GRIP, thru=0, face=0)
clip('goku_iai', '紫電・極磁雷葬: 鞘に納めたまま柄に手を掛け、地面すれすれまで沈んで溜める', {
  0: dict(LOW, hip=(0, -.12, -.02), yaw=16, lean=18, twist=8, rfoot=(.13, 0, .24), lfoot=(-.14, 0, -.22)),
  6: dict(LOW, hip=(-.02, -.28, -.08), yaw=32, lean=33, twist=14, rfoot=(.15, 0, .36), lfoot=(-.17, 0, -.40), look=2),
  12: dict(LOW, hip=(-.03, -.35, -.14), yaw=40, lean=43, twist=17, rfoot=(.15, 0, .36), lfoot=(-.17, 0, -.42), look=0)}, hold=6)
clip('goku_dash', '紫電・極磁雷葬: 納刀のまま、体を地面と平行に近く倒して、一足で滑るように飛ぶ', {
  0: dict(LOW, hip=(-.02, -.32, .06), yaw=32, lean=48, twist=14, rfoot=(.14, .04, .42), lfoot=(-.15, .04, -.50), look=0),
  2: dict(LOW, hip=(0, -.27, .14), yaw=24, lean=56, twist=12, rfoot=(.13, .10, .46), lfoot=(-.14, .14, -.46), look=0)}, hold=6)
clip('goku_slash', '紫電・極磁雷葬: すれ違いざまの抜き打ち（横一文字）。当たりは 2', {
  0: dict(LOW, slide=3, hip=(0, -.27, .14), yaw=26, lean=48, twist=12, rfoot=(.13, .06, .50), lfoot=(-.14, .10, -.46), look=0),
  1: dict(ONE, hip=(.01, -.26, .16), yaw=16, lean=38, twist=6, hand=(.02, 1.00, .80), pole=(.8, -.6, .1), blade=(-.86, 0, .10), edge=(.10, .5, .85), rfoot=(.14, .02, .66)),
  2: dict(hip=(.03, -.27, .20), yaw=-8, lean=28, twist=-7, hand=(.36, 1.06, .78), pole=(.8, -.6, -.1), blade=(.35, .05, .94), edge=(.94, 0, -.35), rfoot=(.14, 0, .72), lfoot=(-.16, .02, -.44)),
  3: dict(STOP_R, yaw=-18, lean=21, twist=-14, hand=(.60, 1.12, .44)),
  5: dict(STOP_R, hip=(.04, -.29, .19), yaw=-18, lean=20, twist=-14, hand=(.60, 1.12, .44), lfoot=(-.16, 0, -.40))}, hold=8)
clip('goku_slash_b', '紫電・極磁雷葬: すれ違いざまの抜き打ち（下から斜め上へ）。当たりは 2', {
  0: dict(LOW, slide=3, hip=(0, -.29, .14), yaw=28, lean=48, twist=13, rfoot=(.13, .06, .50), lfoot=(-.14, .10, -.46), look=0),
  1: dict(ONE, hip=(0, -.28, .16), yaw=20, lean=38, twist=10, hand=(-.04, .94, .76), pole=(.8, -.6, .1), blade=(-.78, -.40, .20), edge=(.20, .55, .80), rfoot=(.14, .02, .66)),
  2: dict(FREE, hip=(.02, -.20, .20), yaw=-6, lean=16, twist=-5, hand=(.30, 1.34, .72), pole=(.9, -.5, 0), blade=(.35, .40, .85), edge=(.70, .60, -.5), left=(-.45, 1.0, .20), rfoot=(.14, 0, .72), lfoot=(-.16, .02, -.44)),
  3: dict(yaw=-24, lean=2, twist=-17, hand=(.54, 1.62, .32), pole=(1, -.4, 0), blade=(.74, .66, -.12), edge=(.05, -.1, -.99), left=(-.38, 1.05, .46)),
  5: dict(hip=(.05, -.19, .18), yaw=-28, lean=0, twist=-19, hand=(.55, 1.66, .20), blade=(.72, .62, -.32), edge=(-.2, -.25, -.95), left=(-.36, 1.05, .50), lfoot=(-.16, 0, -.40))}, hold=8)
clip('goku_upswing', '紫電・極磁雷葬: 沈んだ体を伸び上がらせながら、下から上へ振り抜いて打ち上げる', {
  0: dict(FREE, hip=(0, -.32, .12), yaw=12, lean=38, twist=8, hand=(.04, .76, .52), pole=(.8, -.5, -.1), blade=(.05, -.55, .83), edge=(0, .83, .55), left=(-.46, .98, -.14), lpole=(-.5, .1, -.9), rfoot=(.14, 0, .50), lfoot=(-.16, 0, -.34)),
  1: dict(hip=(0, -.34, .12), lean=41, hand=(.04, .72, .48), blade=(.05, -.70, .71), edge=(0, .71, .70)),
  2: dict(hip=(0, -.16, .16), yaw=4, lean=18, twist=2, hand=(.12, 1.20, .74), pole=(.8, -.6, 0), blade=(.02, .20, .98), edge=(0, .98, -.20)),
  3: dict(hip=(0, -.03, .16), yaw=-6, lean=-4, twist=-6, hand=(.22, 1.78, .42), pole=(1, -.2, .1), blade=(.05, .97, .20), edge=(0, .20, -.98), left=(-.54, .88, -.08), rfoot=(.14, .05, .38), lfoot=(-.16, .05, -.12)),
  4: dict(hip=(.01, .04, .15), yaw=-12, lean=-15, twist=-10, hand=(.26, 1.92, .10), blade=(.10, .72, -.69), edge=(0, -.69, -.72), left=(-.56, .92, -.12), rfoot=(.14, .06, .30), lfoot=(-.16, .08, -.02), look=22),
  6: dict(hip=(.01, .03, .15), lean=-16, hand=(.27, 1.90, .06), blade=(.12, .62, -.78), edge=(0, -.78, -.62), rfoot=(.14, .05, .30), lfoot=(-.16, .07, -.02), look=26)}, hold=6)
clip('goku_crouch', '紫電・極磁雷葬: 刀を脇へ引きつけ、膝を深く折って跳ぶ力を溜める', {
  0: dict(FREE, hip=(.01, -.06, .10), yaw=-14, lean=0, twist=-8, hand=(.44, 1.56, -.04), pole=(1, -.2, -.3), blade=(.25, .30, -.92), edge=(-.1, -.92, -.30), left=(-.44, 1.00, .20), lpole=(-.8, -.4, -.3), rfoot=(.15, 0, .36), lfoot=(-.16, 0, -.26), look=20),
  3: dict(hip=(.01, -.34, .02), yaw=-22, lean=34, twist=-10, hand=(.40, .88, -.06), pole=(.8, .1, -.7), blade=(.25, -.25, -.94), edge=(-.2, -.94, .20), left=(-.20, .98, .44), lpole=(-.9, -.2, 0), rfoot=(.16, 0, .22), lfoot=(-.17, 0, -.24), look=26),
  5: dict(hip=(.01, -.39, .01), lean=38, hand=(.40, .84, -.08), left=(-.20, .92, .44), look=30)}, hold=6)
clip('goku_jump', '紫電・極磁雷葬: 伸び上がって跳び、空中で体を反らして両手で振りかぶる', {
  0: dict(FREE, hip=(0, -.22, .04), yaw=-14, lean=22, twist=-6, hand=(.38, .98, .16), pole=(.8, -.4, -.4), blade=(.2, -.35, -.91), edge=(-.1, -.91, .35), left=(-.24, 1.1, .5), lpole=(-.9, -.4, 0), rfoot=(.13, 0, .16), lfoot=(-.14, 0, -.14), look=30),
  1: dict(hip=(0, .06, .06), yaw=-4, lean=0, twist=0, hand=(.34, 1.40, .50), pole=(.9, -.5, 0), blade=(.10, .30, .95), edge=(.1, .95, -.30), left=(-.16, 1.5, .5), rfoot=(.12, .06, .04), lfoot=(-.12, .06, -.10), look=34),
  3: dict(TWO, **UP2, hip=(0, .08, .04), yaw=0, lean=-8, hand=(.07, 1.90, .24), blade=(0, .97, -.24), edge=(0, .24, .97), rfoot=(.13, .30, .20), lfoot=(-.13, .14, -.14), look=20),
  6: dict(TWO, **UP2, hip=(0, .06, .04), lean=-18, hand=(.05, 1.90, .02), blade=(0, .10, -.99), edge=(0, .99, .10), rfoot=(.13, .36, .04), lfoot=(-.13, .30, -.26), look=0),
  9: dict(hip=(0, .05, .04), lean=-22, hand=(.05, 1.88, -.02), blade=(0, -.10, -.99), edge=(0, .99, -.10), rfoot=(.13, .38, -.06), lfoot=(-.13, .34, -.30), look=-14)}, hold=10)
clip('goku_downswing', '紫電・極磁雷葬: 急降下しながら真っ向から叩きつけ、膝をついて着地する。着地は 5', {
  0: dict(TWO, **UP2, hip=(0, .05, .04), yaw=0, lean=-20, twist=0, hand=(.05, 1.88, .0), blade=(0, 0, -1), edge=(0, 1, 0), rfoot=(.13, .38, -.04), lfoot=(-.13, .34, -.30), look=-16),
  2: dict(hip=(0, .05, .08), lean=4, hand=(.05, 1.84, .34), blade=(0, .85, -.53), edge=(0, .53, .85), rfoot=(.13, .34, .26), lfoot=(-.13, .30, -.34), look=-20),
  4: dict(hip=(0, -.04, .14), lean=26, hand=(.04, 1.38, .66), pole=(.8, -.6, 0), lpole=(-.8, -.6, 0), blade=(0, .34, .94), edge=(0, -.94, .34), rfoot=(.13, .12, .46), lfoot=(-.15, .10, -.36), look=-10),
  5: dict(hip=(0, -.33, .16), lean=42, hand=(.03, .74, .62), blade=(0, -.45, .89), edge=(0, -.89, -.45), rfoot=(.14, 0, .50), lfoot=(-.16, 0, -.40), look=0),
  6: dict(hip=(0, -.39, .16), lean=46, hand=(.03, .64, .60), blade=(0, -.52, .85), edge=(0, -.85, -.52)),
  8: dict(hip=(0, -.37, .16), lean=44, hand=(.03, .66, .60), rfoot=(.14, 0, .50), lfoot=(-.16, 0, -.40))}, hold=8)
# 叩きつけの 1 tick 後から: 後ろへ跳ぶ（着地 11）→ 雷を流す 14〜 → 27 で刀を呼び戻す → 39 で手に戻る（刀は手から離れている）
clip('goku_back', '紫電・極磁雷葬: 刀を残して後ろへ跳び、手をかざして雷を流し込み、刀を呼び戻す', {
  0: dict(FREE, hip=(0, -.34, .10), yaw=0, lean=34, twist=0, hand=(.16, .84, .58), pole=(.8, -.5, 0), blade=(0, 0, 1), edge=(0, -1, 0), left=(-.16, .84, .58), lpole=(-.8, -.5, 0), rfoot=(.14, 0, .46), lfoot=(-.16, 0, -.30)),
  2: dict(hip=(0, -.06, 0), lean=8, hand=(.34, 1.10, .60), left=(-.40, 1.05, .40), rfoot=(.13, .06, .42), lfoot=(-.14, .10, .06)),
  5: dict(hip=(0, .02, 0), yaw=-10, lean=16, twist=-6, hand=(.50, 1.20, .34), left=(-.50, 1.16, .34), rfoot=(.14, .34, .28), lfoot=(-.15, .30, .02), look=-8),
  9: dict(hip=(0, -.04, 0), yaw=-6, lean=14, hand=(.46, 1.14, .36), left=(-.50, 1.02, .16), rfoot=(.15, .10, .34), lfoot=(-.16, .06, -.30)),
  11: dict(hip=(0, -.28, 0), yaw=4, lean=26, twist=2, hand=(.40, .86, .34), pole=(.8, -.4, -.4), left=(-.42, .72, .26), rfoot=(.16, 0, .34), lfoot=(-.17, 0, -.40), look=2),
  # 刀へ手をかざし、雷を流し込む
  13: dict(ONE, hip=(0, -.25, 0), yaw=10, lean=16, twist=6, hand=(.18, 1.16, .46), pole=(.8, -.5, -.2)),
  15: dict(hip=(0, -.22, .08), yaw=24, lean=15, twist=13, hand=(.14, 1.30, .92), pole=(.8, -.6, 0), blade=(0, 1, .2), edge=(0, -.2, 1)),
  20: dict(hip=(0, -.23, .06), yaw=22, lean=15, twist=12, hand=(.14, 1.30, .88)),
  26: dict(hip=(0, -.21, .07), yaw=22, lean=14, twist=12, hand=(.14, 1.31, .89), rfoot=(.16, 0, .34), lfoot=(-.17, 0, -.40)),
  # 手首を返して引き寄せる
  30: dict(hip=(0, -.24, -.04), yaw=-10, lean=8, twist=-6, hand=(.34, 1.22, .40), pole=(.8, -.6, -.3), blade=(-.2, .9, .4), edge=(0, -.4, .9)),
  35: dict(hip=(0, -.20, -.02), yaw=-16, lean=5, twist=-10, hand=(.46, 1.34, .50), blade=(-.1, .95, .3), edge=(0, -.3, .95)),
  39: dict(hip=(0, -.19, 0), yaw=-10, lean=6, twist=-6, hand=(.42, 1.40, .62), blade=(0, .96, .28), edge=(0, -.28, .96), rfoot=(.16, 0, .34), lfoot=(-.17, 0, -.40))}, hold=6)
clip('goku_sheathe', '紫電・極磁雷葬: 飛んできた刀を掴み、勢いを流して納める。鍔が鳴るのは 12', {
  0: dict(ONE, thru=0, face=0, hip=(0, -.19, 0), yaw=-10, lean=6, twist=-6, hand=(.42, 1.40, .62), pole=(.8, -.6, -.2), blade=(0, .96, .28), edge=(0, -.28, .96), rfoot=(.16, 0, .34), lfoot=(-.17, 0, -.40)),
  1: dict(hip=(.02, -.22, -.08), yaw=-26, lean=0, twist=-16, hand=(.56, 1.36, .16), blade=(.15, .88, -.45), edge=(.1, .45, .88)),
  3: dict(hip=(.03, -.23, -.06), yaw=-30, lean=2, twist=-18, hand=(.60, 1.14, .10), pole=(.8, -.6, -.3), blade=(.85, -.05, -.52), edge=(-.52, 0, -.85)),
  6: dict(FRONT[0], hip=(.02, -.19, 0), hand=(.40, 1.20, .52), blade=(.40, .60, .69), edge=(.75, .20, -.62)),
  8: dict(FRONT[2], hip=(0, -.18, .02)),
  9: dict(OUT, slide=6.5, hip=(0, -.17, .02), yaw=13, lean=15, twist=8),
  12: dict(GRIP, hip=(0, -.18, .02), yaw=17, lean=18, twist=10),
  18: dict(GRIP, hip=(0, -.16, .02), yaw=16, lean=16, twist=9, rfoot=(.15, 0, .26), lfoot=(-.16, 0, -.30)),
  26: dict(REST, thru=0, face=0)})

# ================================================================ 6. 雷影乱舞
clip('raiei_leap', '紫電・雷影乱舞: 腕を引いて深く屈み（6 で跳ぶ）、片膝を上げて空へ舞い上がる', {
  0: dict(FREE, hip=(0, -.04, 0), yaw=0, lean=6, twist=0, hand=(.40, .82, .06), pole=(.6, -.1, -1), blade=(.1, -.2, .97), edge=(0, -.97, -.2), left=(-.40, .82, .06), lpole=(-.6, -.1, -1), rfoot=(.14, 0, .08), lfoot=(-.14, 0, -.08)),
  4: dict(hip=(0, -.36, -.02), lean=40, hand=(.40, .84, -.42), pole=(.4, .5, -.7), blade=(.2, -.1, -.97), edge=(0, -.97, .1), left=(-.40, .84, -.42), lpole=(-.4, .5, -.7), rfoot=(.16, 0, .12), lfoot=(-.16, 0, -.12), look=16),
  6: dict(hip=(0, -.40, -.02), lean=44, look=22, hand=(.40, .82, -.44), left=(-.40, .82, -.44)),
  7: dict(hip=(0, -.05, .04), lean=14, hand=(.42, 1.02, .26), pole=(.8, -.6, 0), left=(-.42, 1.02, .26), lpole=(-.8, -.6, 0), rfoot=(.13, .02, .04), lfoot=(-.13, .02, -.10), look=26),
  9: dict(ONE, hip=(0, .08, .06), lean=-4, hand=(.34, 1.50, .36), blade=(0, 0, 1), edge=(0, -1, 0), rfoot=(.12, .16, .02), lfoot=(-.12, .08, -.12), look=20),
  13: dict(LOW, saya=0, hip=(0, .05, .04), yaw=10, lean=10, twist=6, rfoot=(.13, .40, .26), lfoot=(-.13, .14, -.14), look=6),
  16: dict(LOW, hip=(0, .03, .03), yaw=14, lean=14, twist=8, rfoot=(.13, .38, .24), lfoot=(-.13, .14, -.16), look=-4)}, hold=10)
clip('raiei_raise', '紫電・雷影乱舞: 空で抜いて天を衝き、門を開く。14 で切っ先を敵へ向けて杭を放つ', {
  0: dict(LOW, slide=2, hip=(0, .03, .03), yaw=14, lean=14, twist=8, rfoot=(.13, .38, .24), lfoot=(-.13, .14, -.16), look=-4),
  2: dict(ONE, yaw=4, lean=6, twist=2, hand=(.16, 1.22, .62), pole=(.8, -.5, .1), blade=(-.86, .35, -.20), edge=(.2, .9, .3)),
  4: dict(FREE, hip=(0, .06, .02), yaw=-6, lean=-6, twist=-6, hand=(.34, 1.74, .32), pole=(1, -.2, 0), blade=(-.15, .97, .10), edge=(0, -.1, .99), left=(-.46, .98, .20), lpole=(-.7, -.3, -.6), look=16),
  6: dict(hip=(0, .08, .02), yaw=-10, lean=-14, twist=-8, hand=(.26, 1.96, .06), blade=(0, 1, 0), edge=(0, 0, 1), left=(-.56, .92, .06), rfoot=(.13, .34, .14), lfoot=(-.13, .10, -.16), look=30),
  11: dict(hip=(0, .08, .02), lean=-16, hand=(.26, 1.97, .02), blade=(0, .99, -.10), edge=(0, .1, .99), look=26),
  12: dict(hand=(.30, 1.90, .10), blade=(.02, .90, -.42), edge=(0, .42, .90), look=6),
  14: dict(hip=(0, .03, .06), yaw=22, lean=16, twist=12, hand=(.12, 1.28, .94), pole=(.8, -.6, 0), blade=(0, -.10, .99), edge=(0, -.99, -.10), left=(-.52, .92, -.12), lpole=(-.5, .1, -.9), rfoot=(.13, .30, .10), lfoot=(-.13, .16, -.28), look=-10),
  # 杭が次々に飛んでいく（反動で切っ先が跳ねる）
  15: dict(hand=(.13, 1.33, .86), blade=(0, .12, .99), edge=(0, -.99, .12)), 17: dict(hand=(.12, 1.28, .94), blade=(0, -.10, .99), edge=(0, -.99, -.10)),
  18: dict(hand=(.13, 1.33, .86), blade=(0, .12, .99), edge=(0, -.99, .12)), 20: dict(hand=(.12, 1.28, .94), blade=(0, -.10, .99), edge=(0, -.99, -.10)),
  21: dict(hand=(.13, 1.33, .86), blade=(0, .12, .99), edge=(0, -.99, .12)),
  25: dict(hip=(0, .03, .05), yaw=20, lean=13, twist=11, hand=(.13, 1.29, .90), blade=(0, -.04, .99), edge=(0, -.99, -.04), rfoot=(.13, .30, .10), lfoot=(-.13, .16, -.28), look=-10)}, hold=14)
clip('raiei_summon', '紫電・雷影乱舞: 左手を胸元から敵へ振り出し、体から分身を放つ', {
  0: dict(FREE, hip=(0, .03, .02), yaw=24, lean=10, twist=12, hand=(.42, 1.06, .26), pole=(.8, -.5, -.3), blade=(.40, .30, .87), edge=(.2, -.93, .30), left=(-.02, 1.22, .36), lpole=(-.9, -.2, .1), rfoot=(.13, .30, .10), lfoot=(-.13, .18, -.24), look=-10),
  2: dict(hip=(0, .04, .06), yaw=-24, lean=14, twist=-13, hand=(.52, .98, -.04), pole=(.8, -.2, -.6), blade=(.55, -.20, -.81), edge=(-.1, -.97, .2), left=(-.18, 1.28, .84), lpole=(-.8, -.6, 0), rfoot=(.13, .20, -.12), lfoot=(-.13, .32, .14)),
  5: dict(hip=(0, .03, .05), yaw=-22, lean=12, twist=-12, hand=(.52, 1.00, -.04), left=(-.18, 1.27, .80))}, hold=14)
clip('raiei_strike', '紫電・雷影乱舞: 空から体ごと飛び込み、分身と一斉に袈裟に斬る。当たりは 6', {
  0: dict(FREE, hip=(0, .04, .02), yaw=-20, lean=0, twist=-12, hand=(.50, 1.50, -.02), pole=(1, -.2, -.3), blade=(.30, .55, -.78), edge=(.1, .8, .6), left=(-.28, 1.24, .60), lpole=(-.8, -.6, 0), rfoot=(.13, .34, -.02), lfoot=(-.13, .30, -.10), look=-14),
  2: dict(hip=(0, .02, .10), yaw=-26, lean=26, twist=-16, hand=(.52, 1.62, .16), blade=(.25, .40, -.88), edge=(.1, .88, .42), rfoot=(.13, .30, -.20), lfoot=(-.13, .22, -.40), look=-20),
  4: dict(hip=(0, .0, .14), yaw=-22, lean=36, twist=-14, hand=(.50, 1.58, .34), blade=(.25, .62, -.74), edge=(.1, .75, .65), rfoot=(.13, .30, .10), lfoot=(-.14, .20, -.46)),
  5: dict(hip=(0, -.02, .16), yaw=-4, lean=32, twist=-2, hand=(.40, 1.54, .62), pole=(.9, -.5, 0), blade=(.42, .80, .42), edge=(-.45, -.25, .86), left=(-.40, 1.10, .40), rfoot=(.13, .24, .40)),
  6: dict(hip=(0, -.06, .18), yaw=14, lean=28, twist=9, hand=(.10, 1.16, .82), pole=(.8, -.6, -.1), blade=(.18, .10, .98), edge=(-.70, -.70, .1), left=(-.46, 1.00, .10), rfoot=(.13, .18, .50)),
  7: dict(yaw=32, lean=30, twist=19, hand=(-.22, .84, .60), blade=(-.72, -.42, .55), edge=(-.45, -.60, -.66), left=(-.46, .98, -.16), lpole=(-.5, .1, -.9)),
  8: dict(hip=(0, -.06, .18), yaw=38, lean=28, twist=22, hand=(-.32, .84, .36), pole=(.6, -.2, .5), blade=(-.93, -.34, -.10), edge=(.1, -.35, -.93), rfoot=(.13, .18, .46), lfoot=(-.14, .24, -.42))}, hold=8)
# 当たりの 2 tick 後から。着地 12、鞘 26
clip('raiei_fall', '紫電・雷影乱舞: 斬り抜けた勢いで身をひるがえし、片手をついて降り立ち、納める', {
  0: dict(FREE, thru=0, hip=(0, -.04, .10), yaw=38, lean=26, twist=22, hand=(-.32, .84, .36), pole=(.6, -.2, .5), blade=(-.93, -.34, -.10), edge=(.1, -.35, -.93), left=(-.46, .98, -.16), lpole=(-.5, .1, -.9), rfoot=(.13, .20, .40), lfoot=(-.14, .26, -.36), look=0),
  5: dict(hip=(0, .04, .04), yaw=-8, lean=12, twist=-6, hand=(.46, 1.20, .42), pole=(.8, -.6, -.1), blade=(.70, .10, .70), edge=(.70, 0, -.70), left=(-.50, 1.16, .20), lpole=(-.7, -.4, -.3), rfoot=(.14, .40, .20), lfoot=(-.15, .36, -.10)),
  10: dict(STOP_R, hip=(0, .0, .02), yaw=-16, lean=14, twist=-12, hand=(.60, 1.16, .40), left=(-.40, .90, .40), rfoot=(.16, .10, .30), lfoot=(-.16, .08, -.22)),
  12: dict(hip=(0, -.40, .04), yaw=-16, lean=44, twist=-12, hand=(.60, .92, .40), **STOP_X, left=(-.24, .20, .54), lpole=(-.9, .2, 0), rfoot=(.17, 0, .30), lfoot=(-.17, 0, -.34), look=8),
  13: dict(hip=(0, -.44, .04), lean=48, left=(-.24, .10, .54)),
  17: dict(hip=(0, -.41, .04), yaw=-16, lean=45, twist=-12, hand=(.60, .94, .40), **STOP_X, left=(-.24, .12, .54), lpole=(-.9, .2, 0), look=4),
  20: dict(FRONT[0], hip=(.01, -.20, .04), lean=16),
  22: dict(FRONT[2], hip=(0, -.16, .04), rfoot=(.15, 0, .26), lfoot=(-.16, 0, -.28)),
  23: dict(OUT, slide=6.5, hip=(0, -.15, .04), yaw=13, lean=15, twist=8),
  26: dict(GRIP, hip=(0, -.14, .03), yaw=17, lean=16, twist=10, rfoot=(.14, 0, .22), lfoot=(-.15, 0, -.24)),
  34: dict(REST, thru=0, face=0)})
# 分身（刀は描かれない。体の形だけ）
clip('clone_dash', '分身: 刀を引いて、体を倒して斬り込む', {
  0: dict(FREE, hip=(0, -.10, .10), yaw=-14, lean=46, twist=-10, hand=(.44, 1.44, .52), pole=(1, -.3, 0), blade=(.2, .5, -.8), edge=(0, .8, .5), left=(-.46, .98, -.14), lpole=(-.5, .1, -.9), rfoot=(.13, .16, .46), lfoot=(-.14, .24, -.52)),
  1: dict()})
clip('clone_end', '分身: 斬り抜けて、低く構えたまま止まる', {
  0: dict(FREE, hip=(.04, -.30, .10), yaw=-18, lean=22, twist=-14, hand=(.60, 1.1, .42), **STOP_X, left=(-.40, .92, .34), lpole=(-.8, -.4, -.2), rfoot=(.15, 0, .56), lfoot=(-.17, 0, -.44)),
  1: dict()})
CLIPS['clone_end'][1][0]['reach'] = CLIPS['clone_end'][1][1]['reach'] = 1

# ================================================================ 7. 絡新婦（円 8〜16、掲げる 17、突き立てる 27、鞘 48）
def turn(k, deg):
    """体ごと上から見て deg 度回した姿勢（負 = 時計回り）"""
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg)); r = lambda v: (v[0] * c - v[2] * s, v[1], v[0] * s + v[2] * c); o = dict(k)
    for n in ('hip', 'hand', 'pole', 'left', 'lpole', 'rfoot', 'lfoot', 'blade', 'edge'):
        if n in o: o[n] = r(o[n])
    o['yaw'] = k['yaw'] + deg; o['face'] = deg; return o
SPIN = dict(FREE, hip=(0, -.24, 0), yaw=-22, lean=18, twist=-16, hand=(.62, .96, .20), pole=(.8, -.6, -.3), blade=(.95, -.12, -.10), edge=(-.10, 0, -.99), left=(-.52, 1.02, .22), lpole=(-.7, -.4, -.4), rfoot=(.18, 0, .20), lfoot=(-.18, 0, -.20), look=0)
JORO = {
  0: dict(FREE, hip=(.02, -.12, 0), yaw=-10, lean=14, twist=-6, hand=(.46, .94, .36), pole=(.8, -.6, -.2), blade=(.35, -.40, .85), edge=(.2, -.85, -.45), left=(-.36, .96, .30), lpole=(-.8, -.5, -.2), rfoot=(.17, 0, .18), lfoot=(-.17, 0, -.18), look=0),
  4: dict(hip=(0, -.28, 0), yaw=26, lean=28, twist=15, hand=(-.14, .84, .54), pole=(.7, -.5, .2), blade=(-.84, -.25, .48), edge=(.48, .2, .84), left=(-.44, 1.0, -.04), lpole=(-.6, 0, -.8), rfoot=(.18, 0, .24), lfoot=(-.18, 0, -.24)),
  7: dict(hip=(0, -.30, 0), yaw=32, lean=29, twist=18, hand=(-.20, .84, .48), blade=(-.92, -.20, .33), edge=(.33, .1, .92)),
}
for i in range(0, 8):       # 沈んだまま一回転して、刀で地面に円を描く
    a = turn(SPIN, -360 * (i + .5) / 8 + 22); lift = .05 if i % 2 else 0
    a['rfoot'] = (a['rfoot'][0], lift, a['rfoot'][2]); a['lfoot'] = (a['lfoot'][0], .05 - lift, a['lfoot'][2]); JORO[8 + i] = a
def spun(k): return dict(k, yaw=k['yaw'] - 360, face=-360)
JORO.update({
  17: spun(dict(TWO, **UP2, hip=(0, -.02, .02), yaw=0, lean=-4, twist=0, hand=(.07, 1.82, .26), blade=(0, .98, .18), edge=(0, -.18, .98), rfoot=(.15, 0, .10), lfoot=(-.15, 0, -.12), look=14)),
  20: spun(dict(TWO, **UP2, hip=(0, .01, .01), yaw=0, lean=-10, twist=0, hand=(.06, 1.90, .12), blade=(0, 1, -.02), edge=(0, .02, 1), look=30)),
  24: spun(dict(TWO, **UP2, hip=(0, .02, .01), yaw=0, lean=-12, twist=0, hand=(.06, 1.91, .08), blade=(0, .99, -.08), edge=(0, .08, .99), rfoot=(.15, .04, .10), lfoot=(-.15, .04, -.12), look=30)),
  25: spun(dict(TWO, hip=(0, .0, .06), yaw=0, lean=6, twist=0, hand=(.06, 1.74, .46), pole=(.9, -.3, .1), lpole=(-.9, -.3, .1), blade=(0, .55, .83), edge=(0, -.83, .55), rfoot=(.15, .06, .26), look=6)),
  26: spun(dict(TWO, hip=(0, -.16, .10), yaw=0, lean=22, twist=0, hand=(.05, 1.42, .60), pole=(.8, -.6, 0), lpole=(-.8, -.6, 0), blade=(0, -.50, .87), edge=(0, -.87, -.50), rfoot=(.16, 0, .40), lfoot=(-.16, 0, -.30), look=0)),
  # 切っ先を真下へ返して、地面へ突き立てる
  27: spun(dict(TWO, hip=(0, -.36, .10), yaw=0, lean=34, twist=0, hand=(.04, 1.00, .56), blade=(0, -.995, .10), edge=(0, -.10, -.995), look=-10)),
  28: spun(dict(TWO, hip=(0, -.41, .10), yaw=0, lean=38, twist=0, hand=(.04, .92, .56), blade=(0, -1, .06), edge=(0, -.06, -1), look=-14)),
  38: spun(dict(TWO, hip=(0, -.38, .10), yaw=0, lean=35, twist=0, hand=(.04, .93, .56), blade=(0, -1, .06), edge=(0, -.06, -1), rfoot=(.16, 0, .40), lfoot=(-.16, 0, -.30), look=-10)),
  # 引き抜いて納める
  40: spun(dict(ONE, hip=(0, -.24, .08), yaw=-6, lean=18, twist=-4, hand=(.24, 1.36, .56), pole=(.9, -.5, 0), blade=(.10, -.70, .70), edge=(0, -.70, -.70), look=0)),
  42: spun(dict(FRONT[0], thru=0, hip=(.01, -.18, .06), rfoot=(.15, 0, .30), lfoot=(-.15, 0, -.28))),
  44: spun(dict(FRONT[2], hip=(0, -.16, .05))),
  45: spun(dict(OUT, slide=6.5, hip=(0, -.15, .05), yaw=13, lean=15, twist=8)),
  48: spun(dict(GRIP, hip=(0, -.14, .04), yaw=16, lean=16, twist=9, rfoot=(.13, 0, .24), lfoot=(-.14, 0, -.24))),
  56: spun(dict(REST, thru=0))})
clip('jorogumo_cast', '絡新婦: 低く構え、一回転して地面に円を描き、天へ掲げて、地面へ突き立てる', JORO)

# ================================================================ 8. 神刻断ち（経過 tick。抜くのは 44、掲げる 260、斬る 284〜292、以後は保つ）
S0 = dict(SEAL, thru=0, hip=(0, -.10, 0), yaw=0, lean=3, twist=0, rfoot=(.17, 0, .14), lfoot=(-.17, 0, -.14))
SHIN = {
  0: dict(REST, thru=0, face=0),
  7: dict(GRIP, thru=0, face=0, hip=(0, -.10, 0), yaw=14, lean=14, twist=8, rfoot=(.13, 0, .16), lfoot=(-.14, 0, -.18), look=0),
  38: dict(GRIP, hip=(0, -.16, -.01), yaw=18, lean=18, twist=11, look=2),
  **at(44, DRAW_SLOW),
  63: dict(ONE, hip=(0, -.09, 0), yaw=-2, lean=4, twist=-2, hand=(.40, 1.28, .56), pole=(.9, -.5, 0), blade=(-.55, .75, .36), edge=(-.35, -.60, .72)),
  68: S0}
for i in range(1, 10): SHIN[68 + i * 20] = dict(S0, hip=(0, -.10 - (.016 if i % 2 else 0) - i * .004, 0), lean=3 + (1 if i % 2 else 0) + i * .4)
SHIN.update({
  256: dict(S0, hip=(0, -.17, 0), lean=9),
  262: dict(TWO, hip=(0, -.08, .02), lean=2, hand=(.07, 1.40, .52), pole=(.9, -.4, .1), lpole=(-.9, -.4, .1), blade=(0, .99, .10), edge=(0, -.10, .99)),
  270: dict(TWO, **UP2, hip=(0, .0, .02), lean=-6, hand=(.06, 1.88, .16), blade=(0, .99, -.10), edge=(0, .10, .99), rfoot=(.14, .02, .14), lfoot=(-.16, .02, -.12), look=16),
  278: dict(TWO, **UP2, hip=(0, .01, .04), lean=-14, hand=(.05, 1.89, .04), blade=(0, .10, -.99), edge=(0, .99, .10), look=4),
  284: dict(TWO, **UP2, hip=(0, .01, .05), lean=-17, hand=(.05, 1.88, .0), blade=(0, -.08, -.99), edge=(0, .99, -.08), rfoot=(.13, .08, .24), lfoot=(-.16, .05, -.12)),
  **at(285, CUT2),
  300: dict(hip=(0, -.31, .20), lean=36, hand=(.03, .77, .52), blade=(0, -.52, .85), edge=(0, -.85, -.52), rfoot=(.12, 0, .54), lfoot=(-.15, 0, -.30))})
clip('shinkoku_cast', '神刻断ち: 静かに抜いて刀を立て、分身と門を操り、天へ掲げて天地を断ち割る', SHIN, hold=40)

if __name__ == '__main__':
    d = '（肘・膝つき。tools/player_anim/ougi_shiden.py）'
    for n, (t, k, end, loop) in CLIPS.items():
        if len(sys.argv) > 1 and n not in sys.argv[1:]: continue
        print(n); rig.write_long(n, t + d, rig.animate(k, steady=True), end, end, loop)
