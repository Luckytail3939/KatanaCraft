"""Java（ArachneGeoModel）と同じ式で骨の回転を決める（プレビュー用）"""
import math
from geo import bones, L1, L2, LEG_Z, T, HIP

def ik(l2, hip, foot, sx):
    dx, dy, dz = foot[0] - hip[0], foot[1] - hip[1], foot[2] - hip[2]
    dh = math.hypot(dx, dz)
    # 根もとの向き（右の脚は +x、左は -x に作ってある）
    yaw = math.atan2(-dz, dx) if sx > 0 else math.atan2(dz, -dx)
    d = min(math.hypot(dh, dy), L1 + l2 - 0.05); d = max(d, abs(L1 - l2) + 0.05)
    phi = math.atan2(-dy, dh)          # 下向きが正
    a = math.acos(max(-1, min(1, (L1 * L1 + d * d - l2 * l2) / (2 * L1 * d))))
    b = math.acos(max(-1, min(1, (L1 * L1 + l2 * l2 - d * d) / (2 * L1 * l2))))
    up = sx * (a - phi)
    lo = -sx * (math.pi - b)
    return yaw, up, lo

LEG_ANG = [32, 68, 104, 140]
def phase1(t=0.0, walk=0.0, swing=0.0):
    pose, offs = {}, {}
    for side, sx in (('l', -1), ('r', 1)):
        for i in range(4):
            hip = (sx * 6.0, T[1] + 0.5, T[2] + LEG_Z[i])
            ang = math.radians(LEG_ANG[i]); reach = 30 if i == 0 else 27
            fx = sx * (6 + math.sin(ang) * reach)
            fz = T[2] + LEG_Z[i] - math.cos(ang) * reach * 0.9
            fy = 0.0
            ga = (i % 2 == 0) == (sx < 0)
            ph = swing * 0.75 + (0 if ga else math.pi)
            fz += math.sin(ph) * 5 * walk
            fy += max(0, math.cos(ph)) * 4 * walk
            yaw, up, lo = ik(L2[i], hip, (fx, fy, fz), sx)
            pose[f'leg_{side}{i}'] = (0, yaw, 0)
            pose[f'leg_{side}{i}_up'] = (0, 0, up)
            pose[f'leg_{side}{i}_lo'] = (0, 0, lo)
    pose['arm_r'] = (math.radians(20), 0, math.radians(15))
    pose['forearm_r'] = (math.radians(35), 0, 0)
    pose['scythe'] = (math.radians(-55), 0, 0)
    pose['arm_l'] = (math.radians(15), 0, math.radians(-20))
    pose['forearm_l'] = (math.radians(40), 0, 0)
    pose['hair_back'] = (math.radians(8), 0, 0)
    hidden = {'thigh_l', 'thigh_r', 'skirt'} | {f'wing{i}' for i in range(6)}
    return pose, offs, hidden

def phase2(t=0.0):
    pose, offs = {}, {}
    offs['human'] = (0, 9.0, 4.0)
    for i in range(6):
        sx = -1 if i % 2 == 0 else 1
        for k, v in wing_angles(i // 2, t).items():
            pose[f'wing{i}' + k] = (0, sx * v, 0) if k == '' else (0, 0, sx * v)
    pose['arm_r'] = (math.radians(15), 0, math.radians(12))
    pose['forearm_r'] = (math.radians(30), 0, 0)
    pose['scythe'] = (math.radians(-45), 0, 0)
    pose['arm_l'] = (math.radians(10), 0, math.radians(-18))
    pose['forearm_l'] = (math.radians(30), 0, 0)
    for j in range(16):   # 裳裾を外へ開く（Java と同じ休みの角度）
        a = j * math.tau / 16
        pose[f'sk{j}'] = (math.cos(a) * 0.18, 0, math.sin(a) * 0.18)
        pose[f'sk{j}b'] = (math.cos(a) * 0.08, 0, math.sin(a) * 0.08)
    for j in range(9):
        for k in range(3):
            pose[f'hair{j}_{k}'] = (0.03 * k, 0, 0)
    for sd in 'lr':   # もみあげは胸の前へ少し出す
        for s_ in range(2):
            pose[f'side_{sd}{s_}_1'] = (0.12, 0, 0)
            pose[f'side_{sd}{s_}_2'] = (0.08, 0, 0)
    hidden = {'spider', 'seat'}
    return pose, offs, hidden

# 羽の休みの角度（Java の ArachneGeoModel.WING_REST と同じ）: 付け根の向き（後ろへ）、各節の持ち上げ
WING_REST = [(-0.45, 1.0, 0.45, -1.2, 0.0), (-0.75, 0.2, 0.3, -0.85, 0.0), (-1.0, -0.5, 0.25, -0.6, 0.0)]
def wing_angles(pr, t=0.0):
    y, a, b, c, d = WING_REST[pr]
    return {'': y, '_a': a, '_b': b, '_c': c, '_blade': d}
