"""Java（HraesvelgrModel）と同じ値で骨の回転を決める（プレビュー用）。値は描画される空間（y 上・前が -Z）、ラジアン"""
import math
def fold(p, o):
    p['wing_r'] = (math.pi / 2, -math.pi / 2 + 0.1, 0.12); p['fore_r'] = (0, -2.9, 0); p['hand_r'] = (0, 2.75, 0)
    p['wing_l'] = (math.pi / 2, math.pi / 2 - 0.1, -0.12); p['fore_l'] = (0, 2.9, 0); p['hand_l'] = (0, -2.75, 0)
    o['wing_r'] = (0, 6, 2); o['wing_l'] = (0, 6, 2)

def flap(p, f, amp, lag=True):
    p['wing_r'] = (0, 0, f * amp); p['wing_l'] = (0, 0, -f * amp)

def perch():
    p, o = {}, {}
    fold(p, o)
    p['neck'] = (0.15, 0, 0); p['head'] = (-0.1, 0, 0); p['tail'] = (-0.35, 0, 0)
    return p, o

def fly(ph=0.0, amp=0.6):
    p, o = {}, {}
    f = math.sin(ph)
    p['wing_r'] = (0, math.cos(ph) * amp * 0.2, -0.08 + f * amp); p['wing_l'] = (0, -math.cos(ph) * amp * 0.2, 0.08 - f * amp)
    p['fore_r'] = (0, 0, math.sin(ph - 0.7) * amp * 0.45); p['fore_l'] = (0, 0, -math.sin(ph - 0.7) * amp * 0.45)
    p['hand_r'] = (0, 0, math.sin(ph - 1.3) * amp * 0.55); p['hand_l'] = (0, 0, -math.sin(ph - 1.3) * amp * 0.55)
    p['thigh_r'] = p['thigh_l'] = (-1.25, 0, 0); p['shin_r'] = p['shin_l'] = (-0.5, 0, 0); p['foot_r'] = p['foot_l'] = (-0.9, 0, 0)
    p['neck'] = (-0.3, 0, 0); p['head'] = (0.15, 0, 0)
    return p, o

def breath(ph=0.0):
    p, o = fly(ph, 0.75)
    p['root'] = (0.4, 0, 0)
    p['neck'] = (-0.85, 0, 0); p['head'] = (-0.15, 0, 0); p['jaw'] = (-0.55, 0, 0)
    p['thigh_r'] = p['thigh_l'] = (0.2, 0, 0); p['shin_r'] = p['shin_l'] = (0.1, 0, 0); p['foot_r'] = p['foot_l'] = (0.3, 0, 0)
    return p, o

def dive():
    p, o = {}, {}
    p['root'] = (-0.35, 0, 0)
    p['wing_r'] = (0, -0.75, 0.25); p['wing_l'] = (0, 0.75, -0.25)
    p['fore_r'] = (0, 0.55, 0); p['fore_l'] = (0, -0.55, 0)
    p['hand_r'] = (0, 0.5, 0); p['hand_l'] = (0, -0.5, 0)
    p['thigh_r'] = p['thigh_l'] = (1.25, 0, 0); p['shin_r'] = p['shin_l'] = (0.2, 0, 0); p['foot_r'] = p['foot_l'] = (0.5, 0, 0)
    for s in 'rl':
        for k in range(3): p[f'toe_{s}{k}'] = (0.6, 0, 0)
    p['neck'] = (-0.2, 0, 0)
    return p, o

def drink(t=0.0):
    p, o = perch()
    p['root'] = (-0.3, 0, 0)
    p['neck'] = (-1.15, 0, 0); p['head'] = (-0.55 + 0.08 * math.sin(t), 0, 0); p['jaw'] = (-0.2, 0, 0)
    p['tail'] = (0.1, 0, 0)
    return p, o

def carry(ph=0.0):
    p, o = fly(ph, 0.75)
    p['thigh_r'] = p['thigh_l'] = (0.05, 0, 0); p['shin_r'] = p['shin_l'] = (0.0, 0, 0); p['foot_r'] = p['foot_l'] = (0.0, 0, 0)
    for s in 'rl':
        for k in range(3): p[f'toe_{s}{k}'] = (-0.7, 0, 0)
    return p, o

def downed(t=0.0):
    p, o = {}, {}
    pant = math.sin(t * 0.35)
    p['root'] = (-0.1, 0, 0.1); o['root'] = (0, -10 + pant * 0.3, 0)
    p['wing_r'] = (0, 0.25, -0.3); p['fore_r'] = (0, 0.1, -0.1); p['hand_r'] = (0, -0.15, 0.06)
    p['wing_l'] = (0, -0.25, 0.14); p['fore_l'] = (0, -0.1, 0.1); p['hand_l'] = (0, 0.15, -0.06)
    p['neck'] = (-0.95, 0.3, 0); p['head'] = (-0.3, 0.2, 0.25); p['jaw'] = (-0.25, 0, 0)
    p['thigh_r'] = p['thigh_l'] = (0.9, 0, 0); p['shin_r'] = p['shin_l'] = (-1.4, 0, 0); p['foot_r'] = p['foot_l'] = (0.5, 0, 0)
    p['tail'] = (0.25, 0.3, 0)
    return p, o
