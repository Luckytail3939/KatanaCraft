"""鎖蛇の元データ（部品ごとに名前の付いた GLB）を読む"""
import os, numpy as np, glb
D = os.path.dirname(os.path.abspath(__file__))
def load(name):
    """→ [(部品名, 材質名, 三角形 (n,3,3))]、材質の色（線形）"""
    js, b = glb.load(os.path.join(D, 'glb', name)); nodes = js['nodes']
    par = {c: i for i, n in enumerate(nodes) for c in n.get('children', [])}
    def M(i):
        m = np.array(nodes[i]['matrix'], float).reshape(4, 4).T if 'matrix' in nodes[i] else np.eye(4)
        return M(par[i]) @ m if i in par else m
    out, col = [], {}
    for i, n in enumerate(nodes):
        if 'mesh' not in n: continue
        for p in js['meshes'][n['mesh']]['primitives']:
            v = glb.acc(js, b, p['attributes']['POSITION']).astype(float); t = glb.acc(js, b, p['indices']).reshape(-1, 3).astype(int)
            m = M(i); mt = js['materials'][p['material']]; col[mt['name']] = np.array(mt['pbrMetallicRoughness']['baseColorFactor'][:3])
            out.append((n['name'].split('__')[0], mt['name'], (v @ m[:3, :3].T + m[:3, 3])[t]))
    return out, col
