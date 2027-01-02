"""From the page map (and corner spots) to four corners."""
import numpy as np, cv2
def order(q):
    q=np.float32(q); c=q.mean(0); q=q[np.argsort(np.arctan2(q[:,1]-c[1],q[:,0]-c[0]))]; return np.roll(q,-int(np.argmin(q.sum(1))),0)
def hull4(h):
    """the convex outline with sides taken out one by one (its two neighbours made longer until they meet), least area added first"""
    h=[np.float64(p) for p in h]
    while len(h)>4:
        best=None; n=len(h)
        for i in range(n):
            a,b,c,d=h[i-1],h[i],h[(i+1)%n],h[(i+2)%n]; u,v=b-a,c-d; den=u[0]*v[1]-u[1]*v[0]
            if abs(den)<1e-9: continue
            t=((d[0]-a[0])*v[1]-(d[1]-a[1])*v[0])/den; s=((d[0]-a[0])*u[1]-(d[1]-a[1])*u[0])/den
            if t<1-1e-6 or s<1-1e-6: continue
            x=a+u*t; ad=abs((b[0]-x[0])*(c[1]-x[1])-(b[1]-x[1])*(c[0]-x[0]))/2
            if best is None or ad<best[0]: best=(ad,i,x)
        if best is None: return None
        _,i,x=best; n=len(h); j=(i+1)%n; h[i]=x; h.pop(j)
    return np.float32(h) if len(h)==4 else None
def decode(m,k=None,thr=.5,up=4):
    """corners in map cells (0..G) and how sure (0..1); None when there is no page"""
    G=m.shape[0]; big=cv2.resize(m,(G*up,G*up),interpolation=cv2.INTER_LINEAR); n,lab,st,_=cv2.connectedComponentsWithStats(np.uint8(big>thr),connectivity=4)
    if n<2: return None,0.
    i=1+int(np.argmax(st[1:,4])); a=st[i,4]
    if a<.004*big.size: return None,0.
    cs,_=cv2.findContours(np.uint8(lab==i),cv2.RETR_EXTERNAL,cv2.CHAIN_APPROX_NONE); c=max(cs,key=cv2.contourArea); h=cv2.convexHull(c)[:,0].astype(np.float32)
    h=cv2.approxPolyDP(h[:,None],.004*cv2.arcLength(h[:,None],True),True)[:,0]; q=hull4(h) if len(h)>4 else (h if len(h)==4 else None)
    if q is None or len(h)==3 or cv2.contourArea(np.float32(q))>1.35*max(a,1): q=cv2.boxPoints(cv2.minAreaRect(c))
    # each side laid through the outline's own points beside it (the middle four fifths)
    q=order(q); pts=c[:,0].astype(np.float32); L=[]
    for e in range(4):
        p,r=q[e],q[(e+1)%4]; d=r-p; l=np.linalg.norm(d); d=d/max(l,1e-6); t=(pts-p)@d; o=(pts-p)@np.float32([-d[1],d[0]]); s=(t>.1*l)&(t<.9*l)&(np.abs(o)<max(3,.05*l)); L.append((p,d) if s.sum()<8 else (lambda f:(np.float32(f[2:]),np.float32(f[:2])))(cv2.fitLine(pts[s],cv2.DIST_HUBER,0,.01,.01).ravel()))
    out=[]
    for e in range(4):
        (p,d),(r,f)=L[e-1],L[e]; den=d[0]*f[1]-d[1]*f[0]
        x=q[e] if abs(den)<.1 else p+d*(((r[0]-p[0])*f[1]-(r[1]-p[1])*f[0])/den); out.append(x if np.linalg.norm(x-q[e])<.12*G*up else q[e])
    q=(np.float32(out)+.5)/up
    if k is not None:
        for e in range(4):
            x,y=q[e]-.5; x0,x1,y0,y1=max(0,int(x)-3),min(G,int(x)+5),max(0,int(y)-3),min(G,int(y)+5)
            if x1>x0 and y1>y0:
                w=k[y0:y1,x0:x1]; 
                if w.max()>.35:
                    j=np.unravel_index(np.argmax(w),w.shape); cy,cx=j[0]+y0,j[1]+x0; yy,xx=np.mgrid[max(0,cy-1):min(G,cy+2),max(0,cx-1):min(G,cx+2)]; v=k[yy,xx]**2; z=np.float32([(xx*v).sum()/v.sum()+.5,(yy*v).sum()/v.sum()+.5]); a_=min(1.,float(w.max())); q[e]=q[e]*(1-.6*a_)+z*.6*a_
    f=np.zeros_like(m); cv2.fillConvexPoly(f,np.int32(np.round((q-.5)*16)),1.,cv2.LINE_AA,4); inter=np.minimum(f,m).sum(); sure=inter/max(f.sum()+m.sum()-inter,1e-6)
    return order(q),float(sure)
def iou(a,b,sz=256):
    A=np.zeros((sz,sz),np.uint8); B=A.copy(); cv2.fillPoly(A,[np.int32(np.round(a))],1); cv2.fillPoly(B,[np.int32(np.round(b))],1); u=(A|B).sum(); return float((A&B).sum()/max(u,1))
