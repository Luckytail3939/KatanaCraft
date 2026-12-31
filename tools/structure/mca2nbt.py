# ワールドの地域ファイルから、範囲 (x0,y0,z0)-(x1,y1,z1) を、ストラクチャー（.nbt）として取り出す
# 使い方: python3 mca2nbt.py <r.0.0.mca などの入ったフォルダ> x0 y0 z0 x1 y1 z1 out.nbt
import sys, os
sys.path.insert(0, os.path.dirname(__file__))
from nbt import *

def extract(region_dir, a, b):
    x0, x1 = sorted((a[0], b[0])); y0, y1 = sorted((a[1], b[1])); z0, z1 = sorted((a[2], b[2]))
    cache = {}
    def chunk(cx, cz):
        k = (cx, cz)
        if k not in cache:
            rx, rz = cx >> 5, cz >> 5
            p = os.path.join(region_dir, f"r.{rx}.{rz}.mca")
            if not os.path.exists(p): cache[k] = None
            else:
                mb = open(p, 'rb').read()
                cache[k] = read_chunk(mb, cx & 31, cz & 31)
        return cache[k]
    blocks = {}            # (x,y,z) -> (name, props)
    bents = {}
    secs = {}
    for cx in range(x0 >> 4, (x1 >> 4) + 1):
        for cz in range(z0 >> 4, (z1 >> 4) + 1):
            c = chunk(cx, cz)
            if c is None: continue
            for s in c.v['sections'].v[1]:
                sy = s['Y'].v
                pal, idx = section_blocks(Tag(COMPOUND, s))
                if pal is None: continue
                secs[(cx, sy, cz)] = (pal, idx)
            for be in c.v.get('block_entities', Tag(LIST, (COMPOUND, []))).v[1]:
                bx, by, bz = be['x'].v, be['y'].v, be['z'].v
                if x0 <= bx <= x1 and y0 <= by <= y1 and z0 <= bz <= z1:
                    bents[(bx, by, bz)] = be
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            for z in range(z0, z1 + 1):
                s = secs.get((x >> 4, y >> 4, z >> 4))
                if s is None: continue
                pal, idx = s
                e = pal[idx[((y & 15) * 16 + (z & 15)) * 16 + (x & 15)]]
                blocks[(x, y, z)] = (e['Name'], e.get('Properties', {}))
    return (x0, y0, z0), (x1 - x0 + 1, y1 - y0 + 1, z1 - z0 + 1), blocks, bents

def to_structure(origin, size, blocks, bents, keep_air=False):
    pal_index = {}
    pal = []
    out = []
    for (x, y, z), (name, props) in sorted(blocks.items(), key=lambda kv: (kv[0][1], kv[0][2], kv[0][0])):
        if name == 'minecraft:air' and not keep_air: continue
        key = (name, tuple(sorted(props.items())))
        if key not in pal_index:
            pal_index[key] = len(pal)
            c = {'Name': Tag(STRING, name)}
            if props: c['Properties'] = Tag(COMPOUND, {k: Tag(STRING, v) for k, v in props.items()})
            pal.append(c)
        b = {'pos': Tag(LIST, (INT, [x - origin[0], y - origin[1], z - origin[2]])), 'state': Tag(INT, pal_index[key])}
        be = bents.get((x, y, z))
        if be is not None:
            nb = {k: v for k, v in be.items() if k not in ('x', 'y', 'z', 'keepPacked')}
            b['nbt'] = Tag(COMPOUND, nb)
        out.append(b)
    root = {
        'DataVersion': Tag(INT, 3465),
        'size': Tag(LIST, (INT, list(size))),
        'palette': Tag(LIST, (COMPOUND, pal)),
        'blocks': Tag(LIST, (COMPOUND, out)),
        'entities': Tag(LIST, (COMPOUND, [])),
    }
    return Tag(COMPOUND, root)

if __name__ == '__main__':
    d = sys.argv[1]
    a = tuple(int(v) for v in sys.argv[2:5]); b = tuple(int(v) for v in sys.argv[5:8])
    origin, size, blocks, bents = extract(d, a, b)
    write_gz(sys.argv[8], to_structure(origin, size, blocks, bents))
    from collections import Counter
    c = Counter(n for n, p in blocks.values())
    print('size', size, 'blocks', len(blocks), 'non-air', sum(v for k, v in c.items() if k != 'minecraft:air'), 'block entities', len(bents))
    for k, v in c.most_common(40): print(' ', v, k)
