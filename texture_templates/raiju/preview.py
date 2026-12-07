import numpy as np, parts
from PIL import Image, ImageDraw
P={p['name']:p for p in parts.P}
def rot(rx,ry,rz):
    cx,sx=np.cos(rx),np.sin(rx); cy,sy=np.cos(ry),np.sin(ry); cz,sz=np.cos(rz),np.sin(rz)
    X=np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]]); Y=np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]]); Z=np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])
    return Z@Y@X
def mat(name):
    p=P[name]; M=np.eye(4); M[:3,:3]=rot(*p['rot']); M[:3,3]=p['pivot']
    return (mat(p['parent'])@M) if p['parent'] else M
col={'rock':(70,72,85),'crystal':(200,170,255),'organ':(180,120,255),'hoof':(30,30,36),'fur':(70,50,110),'head':(90,60,130),'armor':(60,62,70),'mane':(150,110,220),'horn':(220,210,255),'fin':(40,30,60),'leg':(50,40,70),'tail':(80,60,120),'core':(255,255,255),'sting_l':(255,120,220),'sting_r':(120,150,255)}
for view in ('side','front','top'):
    img=Image.new('RGB',(700,700),(235,235,235)); d=ImageDraw.Draw(img)
    polys=[]
    for n,p in P.items():
        M=mat(n)
        for c in p['cubes']:
            ox,oy,oz,dx,dy,dz=c[:6]
            C=np.eye(4)
            if len(c)>6 and 'rot' in c[6]:
                cx,cy,cz=c[6]['center']; R=np.eye(4); R[:3,:3]=rot(*[np.radians(v) for v in c[6]['rot']])
                T1=np.eye(4); T1[:3,3]=(cx,cy,cz); T2=np.eye(4); T2[:3,3]=(-cx,-cy,-cz); C=T1@R@T2
            pts=[]
            for a in (0,dx):
                for b in (0,dy):
                    for e in (0,dz):
                        v=M@C@np.array([ox+a,oy+b,oz+e,1]); pts.append(v[:3])
            pts=np.array(pts)
            if view=='side': xy=np.c_[pts[:,2],pts[:,1]]; depth=-pts[:,0].mean()
            elif view=='front': xy=np.c_[pts[:,0],pts[:,1]]; depth=pts[:,2].mean()
            else: xy=np.c_[pts[:,0],pts[:,2]]; depth=-pts[:,1].mean()
            polys.append((depth,xy,col.get(p['kind'],(200,0,0))))
    polys.sort(key=lambda t:-t[0])
    for depth,xy,c in polys:
        from scipy.spatial import ConvexHull
        h=ConvexHull(xy); pts=[(350+xy[i,0]*8, 350+xy[i,1]*8 - (0 if view=='top' else 0)) for i in h.vertices]
        d.polygon(pts,fill=c,outline=(0,0,0))
    if view!='top': d.line([(0,350+24*8),(700,350+24*8)],fill=(0,150,0))
    img.save(f'pv_{view}.png')
