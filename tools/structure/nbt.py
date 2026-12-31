# 小さな NBT の読み書き（マイクラのデータ形式）
import struct, gzip, zlib, io

END, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTE_ARRAY, STRING, LIST, COMPOUND, INT_ARRAY, LONG_ARRAY = range(13)

class Tag:
    def __init__(self, t, v): self.t, self.v = t, v
    def __repr__(self): return f"Tag({self.t},{self.v!r})"

def _r(f, t):
    if t == BYTE: return struct.unpack('>b', f.read(1))[0]
    if t == SHORT: return struct.unpack('>h', f.read(2))[0]
    if t == INT: return struct.unpack('>i', f.read(4))[0]
    if t == LONG: return struct.unpack('>q', f.read(8))[0]
    if t == FLOAT: return struct.unpack('>f', f.read(4))[0]
    if t == DOUBLE: return struct.unpack('>d', f.read(8))[0]
    if t == BYTE_ARRAY:
        n = struct.unpack('>i', f.read(4))[0]; return f.read(n)
    if t == STRING:
        n = struct.unpack('>H', f.read(2))[0]; return f.read(n).decode('utf-8', 'replace')
    if t == LIST:
        et = f.read(1)[0]; n = struct.unpack('>i', f.read(4))[0]
        return (et, [_r(f, et) for _ in range(n)])
    if t == COMPOUND:
        d = {}
        while True:
            tt = f.read(1)[0]
            if tt == END: return d
            name = _r(f, STRING)
            d[name] = Tag(tt, _r(f, tt))
    if t == INT_ARRAY:
        n = struct.unpack('>i', f.read(4))[0]; return list(struct.unpack('>%di' % n, f.read(4 * n)))
    if t == LONG_ARRAY:
        n = struct.unpack('>i', f.read(4))[0]; return list(struct.unpack('>%dq' % n, f.read(8 * n)))
    raise ValueError(t)

def read(data):
    f = io.BytesIO(data)
    t = f.read(1)[0]
    name = _r(f, STRING)
    return Tag(t, _r(f, t))

def _w(f, t, v):
    if t == BYTE: f.write(struct.pack('>b', v))
    elif t == SHORT: f.write(struct.pack('>h', v))
    elif t == INT: f.write(struct.pack('>i', v))
    elif t == LONG: f.write(struct.pack('>q', v))
    elif t == FLOAT: f.write(struct.pack('>f', v))
    elif t == DOUBLE: f.write(struct.pack('>d', v))
    elif t == BYTE_ARRAY: f.write(struct.pack('>i', len(v))); f.write(v)
    elif t == STRING:
        b = v.encode('utf-8'); f.write(struct.pack('>H', len(b))); f.write(b)
    elif t == LIST:
        et, items = v
        f.write(bytes([et])); f.write(struct.pack('>i', len(items)))
        for it in items: _w(f, et, it)
    elif t == COMPOUND:
        for k, tag in v.items():
            f.write(bytes([tag.t])); _w(f, STRING, k); _w(f, tag.t, tag.v)
        f.write(bytes([END]))
    elif t == INT_ARRAY: f.write(struct.pack('>i', len(v))); f.write(struct.pack('>%di' % len(v), *v))
    elif t == LONG_ARRAY: f.write(struct.pack('>i', len(v))); f.write(struct.pack('>%dq' % len(v), *v))

def write_gz(path, root):
    f = io.BytesIO()
    f.write(bytes([COMPOUND])); _w(f, STRING, ''); _w(f, COMPOUND, root.v)
    with gzip.open(path, 'wb') as g: g.write(f.getvalue())

def plain(tag):
    """Tag を Python の値に（読むだけの時に便利）"""
    if tag.t == COMPOUND: return {k: plain(v) for k, v in tag.v.items()}
    if tag.t == LIST: return [plain(Tag(tag.v[0], x)) for x in tag.v[1]]
    return tag.v

# ---------------------------------------------------------------- 地域ファイル（.mca）
def read_chunk(mca_bytes, cx, cz):
    """地域ファイルから区画 (cx, cz)（地域の中での番号 0..31）を読む"""
    i = 4 * ((cx & 31) + (cz & 31) * 32)
    off = int.from_bytes(mca_bytes[i:i + 3], 'big'); cnt = mca_bytes[i + 3]
    if off == 0: return None
    p = off * 4096
    ln = struct.unpack('>i', mca_bytes[p:p + 4])[0]; comp = mca_bytes[p + 4]
    data = mca_bytes[p + 5:p + 4 + ln]
    if comp == 2: data = zlib.decompress(data)
    elif comp == 1: data = gzip.decompress(data)
    return read(data)

def section_blocks(sec):
    """1.18+ の区画の一段（16x16x16）: (パレット, 4096 個の番号)"""
    bs = sec.v.get('block_states')
    if bs is None: return None, None
    pal = plain(bs.v['palette'])
    if 'data' not in bs.v: return pal, [0] * 4096
    longs = bs.v['data'].v
    bits = max(4, (len(pal) - 1).bit_length())
    per = 64 // bits; mask = (1 << bits) - 1
    out = []
    for L in longs:
        L &= (1 << 64) - 1
        for k in range(per):
            if len(out) == 4096: break
            out.append((L >> (k * bits)) & mask)
    return pal, out
