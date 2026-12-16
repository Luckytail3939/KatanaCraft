"""HydraRig（Java）と同じ計算（プレビュー用）。単位はブロック、描画される空間（x 右・y 上・-Z が前）"""
import math
import numpy as np
SLOTS, SEGS, TAIL = 18, 10, 14
WATER_REL = 1.4
BODY_PIVOT = np.array([0, 1.3, 0])

def slot_phi(k):
    row, j = divmod(k, 9)
    return (j / 8 * 2 - 1) * 1.25 + (0.14 if row else 0), row

def neck_base(k, pitch=0.0):
    phi, row = slot_phi(k)
    b = np.array([math.sin(phi) * 3.6, 3.4 + row * 0.6, -5.4 + abs(math.sin(phi)) * 1.6 + row * 1.6])
    return rotx(b - BODY_PIVOT, pitch) + BODY_PIVOT

def rotx(v, a):
    c, s = math.cos(a), math.sin(a)
    return np.array([v[0], v[1] * c - v[2] * s, v[1] * s + v[2] * c])

def rest_head(k, t):
    phi, row = slot_phi(k)
    R = 10.5 + row * 3.0
    p = np.array([math.sin(phi) * R, 11.0 + row * 3.0 + math.cos(phi * 1.6) * 3.0, -7.0 - math.cos(phi) * 4.0 + row * 2.0])
    p += np.array([math.sin(t * 0.05 + k * 1.7) * 0.8, math.sin(t * 0.07 + k) * 0.6, math.cos(t * 0.045 + k * 2.1) * 0.7])
    return p

def norm(v):
    n = np.linalg.norm(v); return v / n if n > 1e-6 else np.array([0, 0, -1.0])

def bezier(p0, p1, p2, p3, t):
    u = 1 - t
    return u**3 * p0 + 3 * u * u * t * p1 + 3 * u * t * t * p2 + t**3 * p3

def neck_points(base, head, hdir):
    L = np.linalg.norm(head - base)
    p1 = base + norm(np.array([0, 1, -0.3])) * L * 0.45
    p2 = head - hdir * L * 0.35
    return [bezier(base, p1, p2, head, i / SEGS) for i in range(SEGS + 1)]

def orient(d):
    """-Z をこの向きに向ける回転（rx, ry）。R = Ry·Rx"""
    d = norm(d)
    b = math.asin(max(-1, min(1, d[1])))
    a = math.atan2(-d[0], -d[2])
    return b, a
