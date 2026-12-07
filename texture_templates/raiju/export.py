import json, math
import parts
P = parts.P; uv = parts.pack()
# GeckoLib の向きへの変換（GeckoLib の本体で確かめて決める）
ROT_SIGN = (1, 1, 1)     # Java の回転（度）→ json
POS_SIGN = (1, -1, 1)    # Java の移動（px, y 下向き）→ json

def absolute(name):
    p = next(q for q in P if q['name'] == name)
    if p['parent'] is None:
        return p['pivot']
    a = absolute(p['parent'])
    return tuple(a[i] + p['pivot'][i] for i in range(3))

def r(v): return round(v, 4)

def geo(identifier, parts_list, tw, th, uvmap, bounds=(9, 9, 3)):
    bones = [{"name": "root", "pivot": [0, 0, 0]}]
    for p in parts_list:
        ax, ay, az = absolute_of(parts_list, p['name'])
        bone = {"name": p['name'], "parent": p['parent'] or "root",
                "pivot": [r(ax), r(24 - ay), r(az)]}
        if any(p['rot']):
            bone["rotation"] = [r(math.degrees(p['rot'][i]) * ROT_SIGN[i]) for i in range(3)]
        cubes = []
        for i, c in enumerate(p['cubes']):
            ox, oy, oz, dx, dy, dz = c[:6]
            cube = {"origin": [r(ax + ox), r(24 - (ay + oy + dy)), r(az + oz)], "size": [dx, dy, dz],
                    "uv": list(uvmap[(p['name'], i)])}
            if len(c) > 6 and 'rot' in c[6]:
                cx, cy, cz = c[6]['center']
                cube["pivot"] = [r(ax + cx), r(24 - (ay + cy)), r(az + cz)]
                cube["rotation"] = [r(c[6]['rot'][i] * ROT_SIGN[i]) for i in range(3)]
            cubes.append(cube)
        if cubes: bone["cubes"] = cubes
        bones.append(bone)
    return {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": identifier, "texture_width": tw, "texture_height": th,
                        "visible_bounds_width": bounds[0], "visible_bounds_height": bounds[1], "visible_bounds_offset": [0, bounds[2], 0]},
        "bones": bones}]}

def absolute_of(lst, name):
    p = next(q for q in lst if q['name'] == name)
    if p['parent'] is None: return p['pivot']
    a = absolute_of(lst, p['parent'])
    return tuple(a[i] + p['pivot'][i] for i in range(3))

if __name__ == '__main__':
    json.dump(geo("geometry.raiju", P, parts.TEX_W, parts.TEX_H, uv), open('raiju.geo.json', 'w'), indent=1)
    print('geo ok')
