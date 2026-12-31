"""一人称で見せる大太刀を作る: 三人称の大太刀（meishi_odachi / _crimson）の「刀身」だけを、鍔もとを支点に引き延ばす。
一人称では刀が奥を向くので、遠近でつぶれて長さの違いがほとんど見えない。その分を、長さと幅で補う。柄・鍔は変えない（手の位置がずれないように）。
使い方: python3 odachi_fp.py  （大きさを変える時は LEN / WIDE / THICK を直して実行。LEN を変えたら FpViewmodel.ODACHI_TIP も、表示された値にする）
"""
import json, os
import numpy as np
LEN, WIDE, THICK = 1.55, 1.55, 1.4       # 長さ・幅（刃〜峰）・厚み
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/assets/katanacraft/models/item/')
GRIP_Y = 8.5 / 16
for name in ('meishi_odachi', 'meishi_odachi_crimson'):
    src = open(D + name + '.obj', encoding='utf-8').read().split('\n')
    V, blade, mat = [], set(), ''
    for l in src:
        p = l.split()
        if not p: continue
        if p[0] == 'v': V.append([float(x) for x in p[1:4]])
        elif p[0] == 'usemtl': mat = p[1]
        elif p[0] == 'f' and mat == 'blade': blade |= {int(q.split('/')[0]) - 1 for q in p[1:]}
    V = np.array(V); b = np.array(sorted(blade)); root = V[b][V[b][:, 1] < .70].mean(0); root[1] = .66
    V[b] = root + (V[b] - root) * [THICK, LEN, WIDE]
    out, i = [], 0
    for l in src:
        if l.startswith('v '): out.append('v %.5f %.5f %.5f' % tuple(V[i])); i += 1
        elif l.startswith('# '): out.append('# ' + name + '_fp: 一人称用（刀身を引き延ばした。tools/meishi_obj/odachi_fp.py）')
        else: out.append(l)
    open(D + name + '_fp.obj', 'w', encoding='utf-8', newline='\n').write('\n'.join(out))
    d = json.load(open(D + name + '_3d.json')); d['model'] = d['model'].replace(name + '.obj', name + '_fp.obj')
    json.dump(d, open(D + name + '_fp_3d.json', 'w', newline='\n'), indent=2)
    d = json.load(open(D + name + '.json')); d['base']['parent'] += '#'; d['base']['parent'] = d['base']['parent'].replace('_3d#', '_fp_3d')
    json.dump(d, open(D + name + '_fp.json', 'w', newline='\n'), indent=2)
    print(name, '握りから切っ先まで %.3f ブロック（元は %.3f）' % (V[b][:, 1].max() - GRIP_Y, (V[b][:, 1].max() - .66) / LEN + .66 - GRIP_Y))
