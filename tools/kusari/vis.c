/* 三角形ごとに「外からどれだけ見えるか」を測る。入力: n, 三角形(float 9n), 方向(float 3m)。出力: 見えた画素, 本来の画素（表を向いている方向だけ） */
#include <math.h>
#include <stdlib.h>
#include <string.h>
void vis(int n, const float *t, int m, const float *d, int S, float *seen, float *full){
  float *zb=malloc(sizeof(float)*S*S); int *id=malloc(sizeof(int)*S*S); float c[3]={0},r=0;
  for(int i=0;i<n*3;i++)for(int k=0;k<3;k++)c[k]+=t[i*3+k]/(n*3);
  for(int i=0;i<n*3;i++){float s=0;for(int k=0;k<3;k++){float q=t[i*3+k]-c[k];s+=q*q;}if(s>r)r=s;} r=sqrtf(r)*1.01f;
  float sc=S/(2*r);
  for(int j=0;j<m;j++){ const float*f=d+3*j; float a[3]={0,1,0}; if(fabsf(f[1])>.9f){a[0]=1;a[1]=0;}
    float u[3]={a[1]*f[2]-a[2]*f[1],a[2]*f[0]-a[0]*f[2],a[0]*f[1]-a[1]*f[0]}; float l=sqrtf(u[0]*u[0]+u[1]*u[1]+u[2]*u[2]); for(int k=0;k<3;k++)u[k]/=l;
    float v[3]={f[1]*u[2]-f[2]*u[1],f[2]*u[0]-f[0]*u[2],f[0]*u[1]-f[1]*u[0]};
    for(int i=0;i<S*S;i++){zb[i]=-1e9;id[i]=-1;}
    for(int pass=0;pass<2;pass++){
    for(int i=0;i<n;i++){ float x[3],y[3],z[3]; for(int k=0;k<3;k++){const float*p=t+9*i+3*k; float q[3]={p[0]-c[0],p[1]-c[1],p[2]-c[2]};
        x[k]=S/2+(q[0]*u[0]+q[1]*u[1]+q[2]*u[2])*sc; y[k]=S/2+(q[0]*v[0]+q[1]*v[1]+q[2]*v[2])*sc; z[k]=(q[0]*f[0]+q[1]*f[1]+q[2]*f[2])*sc;}
      float D=(x[1]-x[0])*(y[2]-y[0])-(x[2]-x[0])*(y[1]-y[0]); if(fabsf(D)<1e-6f)continue; int front=D>0;
      if(pass==1&&!front)continue;
      if(pass==1)full[i]+=D/2;
      int x0=fmaxf(0,floorf(fminf(x[0],fminf(x[1],x[2])))),x1=fminf(S-1,ceilf(fmaxf(x[0],fmaxf(x[1],x[2])))),y0=fmaxf(0,floorf(fminf(y[0],fminf(y[1],y[2])))),y1=fminf(S-1,ceilf(fmaxf(y[0],fmaxf(y[1],y[2]))));
      int hit=0,tot=0; for(int Y=y0;Y<=y1;Y++)for(int X=x0;X<=x1;X++){ float px=X+.5f,py=Y+.5f; float A=((x[1]-px)*(y[2]-py)-(x[2]-px)*(y[1]-py))/D,B=((x[2]-px)*(y[0]-py)-(x[0]-px)*(y[2]-py))/D,C=1-A-B; if(A<0||B<0||C<0)continue;
          float Z=A*z[0]+B*z[1]+C*z[2]; int o=Y*S+X; if(pass==0){if(Z>zb[o])zb[o]=Z;} else {tot++; if(Z>zb[o]-.35f)hit++;} }
      if(pass==1){ if(tot)seen[i]+=D/2*hit/tot; else { int X=(x[0]+x[1]+x[2])/3,Y=(y[0]+y[1]+y[2])/3; if(X>=0&&Y>=0&&X<S&&Y<S&&(z[0]+z[1]+z[2])/3>zb[Y*S+X]-.6f)seen[i]+=D/2; } }
    }}
  } free(zb);free(id);}
