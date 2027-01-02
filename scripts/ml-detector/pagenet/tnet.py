"""The same network as net.py, in PyTorch (its CPU training is several times faster); weights go back and forth by order."""
import torch,torch.nn as nn,torch.nn.functional as F
def mk(v,d=8): n=max(d,int(v+d/2)//d*d); return n+d if n<.9*v else n
class CB(nn.Module):
    def __init__(s,i,o,k=1,st=1,g=1,act=True):
        super().__init__(); s.c=nn.Conv2d(i,o,k,st,0 if st>1 else k//2,groups=g,bias=False); s.b=nn.BatchNorm2d(o,eps=1e-3,momentum=.02); s.st=st; s.k=k; s.act=act
    def forward(s,x):
        if s.st>1: x=F.pad(x,(0,1,0,1))
        x=s.b(s.c(x)); return F.relu6(x) if s.act else x
class IR(nn.Module):
    def __init__(s,i,o,st,t):
        super().__init__(); h=i*t; s.e=CB(i,h) if t>1 else None; s.d=CB(h,h,3,st,h); s.p=CB(h,o,act=False); s.r=st==1 and i==o
    def forward(s,x):
        e=s.e(x) if s.e else x; y=s.p(s.d(e)); return (x+y if s.r else y),e
class Dw(nn.Module):
    def __init__(s,i,o): super().__init__(); s.d=CB(i,i,3,1,i); s.p=CB(i,o)
    def forward(s,x): return x+s.p(s.d(x))
CFG=[(1,16,1,1),(6,24,2,2),(6,32,3,2),(6,64,4,2),(6,96,3,1),(6,160,3,2),(6,320,1,1)]
class Net(nn.Module):
    def __init__(s,a=.35,w=40):
        super().__init__(); c=mk(32*a); s.stem=CB(3,c,3,2); bl=[]
        for t,o,n,st in CFG:
            o=mk(o*a)
            for k in range(n): bl.append(IR(c,o,st if k==0 else 1,t)); c=o
        s.bl=nn.ModuleList(bl); ch=[b.e.c.out_channels if b.e else 0 for b in bl]
        f=(ch[3],ch[6],ch[13]); s.top=CB(c,w*2); s.t1=Dw(w*2,w*2); s.t2=Dw(w*2,w*2)
        s.l2=CB(f[2],w*2); s.m2=Dw(w*2,w*2); s.r1=CB(w*2,w); s.l1=CB(f[1],w); s.m1=Dw(w,w); s.l0=CB(f[0],w); s.m0=Dw(w,w); s.z=Dw(w,w); s.out=nn.Conv2d(w,3,1); nn.init.constant_(s.out.bias,-1.5)
    def forward(s,x):
        x=s.stem(x); f={}
        for i,b in enumerate(s.bl):
            x,e=b(x)
            if i in (3,6,13): f[i]=e
        up=lambda v:F.interpolate(v,scale_factor=2,mode='bilinear',align_corners=False)
        x=s.t2(s.t1(s.top(x))); x=s.m2(up(x)+s.l2(f[13])); x=s.m1(up(s.r1(x))+s.l1(f[6])); x=s.m0(up(x)+s.l0(f[3])); return s.out(s.z(x))
