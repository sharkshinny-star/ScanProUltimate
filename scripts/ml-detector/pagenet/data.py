"""Training pictures for the page finder: real photos turned, zoomed and re-lit, documents cut out and laid on other
backgrounds, photos without a page. 256 px squares; targets at 64 x 64: page, edge band, corner spots."""
import numpy as np, cv2, math
N=256; G=64
X=np.load('x.npy',mmap_mode='r'); M=np.load('meta.npz'); Q=M['q']; S=M['s']; NEG=M['neg']; WT=M['w']; SRC=M['src']
POS=np.where(NEG==0)[0]; BG=np.where(NEG==1)[0]
cv2.setNumThreads(1)
def split(seed=5,share=.06):
    r=np.random.default_rng(seed); k=r.random(len(Q))<share; return np.where(~k)[0],np.where(k)[0]
def homog(src,dst): return cv2.getPerspectiveTransform(np.float32(src),np.float32(dst))
def area(q): return abs(float(cv2.contourArea(np.float32(q))))
def persp(rng,w,h,z0=.72,z1=1.5,hard=1.):
    """a random view: turn, zoom, shift, lean; from a w x h picture to N x N"""
    k=int(rng.integers(4)) if rng.random()<.35 else 0
    ang=k*90+rng.normal(0,11*hard); a=math.radians(ang); z=math.exp(rng.uniform(math.log(z0),math.log(z1)))*N/max(w,h)
    c,s=math.cos(a)*z,math.sin(a)*z; fx=-1 if rng.random()<.5 else 1
    L=np.array([[c*fx,-s,0],[s*fx,c,0],[0,0,1]])@np.array([[1,0,-w/2],[0,1,-h/2],[0,0,1]],float)
    P=np.eye(3); P[2,0]=rng.normal(0,.00045*hard); P[2,1]=rng.normal(0,.00045*hard)
    T=np.array([[1,0,N/2+rng.normal(0,.07*N)],[0,1,N/2+rng.normal(0,.07*N)],[0,0,1]])
    return T@P@L
def ap(H,q): return cv2.perspectiveTransform(np.float32(q)[None],H)[0]
def light(im,rng):
    im=im.astype(np.float32)
    if rng.random()<.45:   # a soft shadow or a lamp
        m=np.zeros((16,16),np.float32); p=rng.uniform(-4,20,(3,2)); cv2.fillPoly(m,[np.int32(p)],1.); m=cv2.resize(cv2.GaussianBlur(m,(0,0),rng.uniform(.4,3)),(N,N),interpolation=cv2.INTER_CUBIC)
        im*=(1-rng.uniform(.15,.6)*np.clip(m,0,1))[...,None]
    if rng.random()<.3:
        g=np.linspace(rng.uniform(.55,1),rng.uniform(.8,1.3),N,dtype=np.float32); im*=(g[:,None] if rng.random()<.5 else g[None,:])[...,None]
    if rng.random()<.8:
        mean=im.mean(); im=(im-mean)*rng.uniform(.65,1.3)+mean*rng.uniform(.55,1.25); gr=im.mean(2,keepdims=True); im=gr+(im-gr)*rng.uniform(.4,1.45); im*=rng.uniform(.88,1.12,3).astype(np.float32)
    if rng.random()<.06: im[:]=im.mean(2,keepdims=True)
    if rng.random()<.12:
        c=rng.uniform(0,N,2); yy,xx=np.mgrid[0:N,0:N]; im+=(rng.uniform(60,190)*np.exp(-((xx-c[0])**2+(yy-c[1])**2)/(2*rng.uniform(6,30)**2)))[...,None].astype(np.float32)
    im=np.clip(im,0,255)
    if rng.random()<.35: im=cv2.GaussianBlur(im,(0,0),rng.uniform(.4,1.7))
    if rng.random()<.12:
        n=int(rng.integers(3,8)); k=np.zeros((n,n),np.float32); cv2.line(k,tuple(int(v) for v in rng.integers(0,n,2)),tuple(int(v) for v in rng.integers(0,n,2)),1.); k/=max(k.sum(),1e-6); im=cv2.filter2D(im,-1,k) if k.sum()>0 else im
    if rng.random()<.5: im+=rng.normal(0,rng.uniform(1,11),im.shape).astype(np.float32)
    im=np.clip(im,0,255).astype(np.uint8)
    if rng.random()<.4: im=cv2.imdecode(cv2.imencode('.jpg',im,[1,int(rng.integers(30,92))])[1],1)
    return im
def pic(i): w,h=(max(8,int(round(v*320))) for v in S[i]); return np.asarray(X[i,:h,:w])
def warp(im,H,border): return cv2.warpPerspective(im,H,(N,N),flags=cv2.INTER_LINEAR if rng_up(H) else cv2.INTER_AREA,borderMode=border,borderValue=(0,0,0))
def rng_up(H): return True
def okq(q,lo=.045):
    q=np.float32(q); a=area(q); c=np.clip(q,0,N-1)
    return a>lo*N*N and cv2.isContourConvex(q) and cv2.contourArea(cv2.convexHull(c))>.72*a and np.abs(q-c).max()<.16*N
def real(i,rng,train):
    im=pic(i); h,w=im.shape[:2]; q=Q[i]*320
    if not train:
        s=N/max(w,h); return cv2.warpPerspective(im,np.diag([s,s,1.]),(N,N),flags=cv2.INTER_AREA),q*s
    for t in range(8):
        H=persp(rng,w,h,hard=1. if t<5 else .3); p=ap(H,q)
        if okq(p): break
    else: H=np.diag([N/max(w,h)]*2+[1.]); p=ap(H,q)
    b=(cv2.BORDER_CONSTANT,cv2.BORDER_REFLECT_101,cv2.BORDER_REPLICATE)[int(rng.choice(3,p=[.45,.15,.4]))]
    return warp(im,H,b),p
def drawn(rng,w,h):
    """a printed page drawn flat"""
    base=rng.uniform(190,255); im=np.full((h,w,3),base,np.float32)+rng.normal(0,6,3)
    if rng.random()<.12: im[:]=rng.uniform(60,255,3)
    y=int(h*rng.uniform(.04,.12)); ink=rng.uniform(10,110); m=int(w*rng.uniform(.05,.13))
    if rng.random()<.5: cv2.rectangle(im,(m,y),(int(w*rng.uniform(.4,.9)),y+int(h*.03)),[float(v) for v in rng.uniform(0,160,3)],-1); y+=int(h*.07)
    st=max(4,int(h*rng.uniform(.016,.034)))
    while y<h*.95:
        if rng.random()<.1: y+=st*2
        if rng.random()<.04 and y<h*.7:
            bh=int(h*rng.uniform(.08,.25)); cv2.rectangle(im,(m,y),(w-m,y+bh),[float(v) for v in rng.uniform(20,230,3)],-1 if rng.random()<.6 else 1); y+=bh+st; continue
        x=m
        while x<w-m:
            l=int(rng.uniform(.02,.12)*w); cv2.line(im,(x,y),(min(x+l,w-m),y),(ink,)*3,max(1,st//3)); x+=l+max(2,st//2)
            if rng.random()<.05: break
        y+=st
    return np.clip(im,0,255).astype(np.uint8)
def card(rng):
    """an invented plastic card, badge or business card: colours or a faint picture, a portrait, lines of print, round corners; with its mask"""
    r=float(rng.choice([1.586,1.586,1.586,1.75,1.42,.63])); a,b=(240,int(240/r)) if r>1 else (int(240*r),240); im=np.zeros((b,a,3),np.float32)
    c0,c1=rng.uniform(20,255,3),rng.uniform(20,255,3)
    if rng.random()<.5: c0=c0*.25+190; c1=c1*.3+175
    g=np.linspace(0,1,a,dtype=np.float32)[None,:,None] if rng.random()<.6 else np.linspace(0,1,b,dtype=np.float32)[:,None,None]; im+=c0*(1-g)+c1*g
    def crop(w,h):
        s=pic(rng.choice(BG)); hh,ww=s.shape[:2]; k=min(ww/w,hh/h); cw,ch=int(w*k*rng.uniform(.4,1)),int(h*k*rng.uniform(.4,1)); x,y=int(rng.integers(0,ww-cw+1)),int(rng.integers(0,hh-ch+1)); return cv2.resize(s[y:y+max(ch,1),x:x+max(cw,1)],(w,h)).astype(np.float32)
    if rng.random()<.45: k=rng.uniform(.08,.6) if rng.random()<.8 else 1.; im=im*(1-k)+crop(a,b)*k
    if rng.random()<.45: h=int(b*rng.uniform(.1,.3)); y=0 if rng.random()<.7 else b-h; im[y:y+h]=rng.uniform(0,255,3)
    if rng.random()<.6:
        w,h=int(a*rng.uniform(.18,.3)),int(b*rng.uniform(.35,.55)); w=min(w,int(h*.85)); x=int(a*.06) if rng.random()<.65 else int(a*.94)-w; y=int(b*rng.uniform(.22,.4)); ph=np.full((h,w,3),rng.uniform(150,240),np.float32)
        skin=np.float32([rng.uniform(60,170),rng.uniform(90,190),rng.uniform(130,235)]); cv2.ellipse(ph,(w//2,h),(int(w*.45),int(h*.3)),0,0,360,[float(v) for v in rng.uniform(0,200,3)],-1); cv2.ellipse(ph,(w//2,int(h*.45)),(int(w*.24),int(h*.28)),0,0,360,[float(v) for v in skin],-1); cv2.ellipse(ph,(w//2,int(h*.32)),(int(w*.26),int(h*.2)),0,180,360,[float(v) for v in skin*.25],-1)
        im[y:y+h,x:x+w]=ph[:max(0,b-y)]
    if rng.random()<.3: cv2.rectangle(im,(int(a*.1),int(b*.38)),(int(a*.25),int(b*.55)),(90.,190.,215.),-1)
    ink=float(rng.uniform(0,90)) if im.mean()>110 else float(rng.uniform(170,255)); x0=int(a*rng.uniform(.06,.42))
    for y in range(int(b*rng.uniform(.14,.3)),int(b*.93),max(5,int(b*rng.uniform(.07,.13)))):
        x=x0; e=x0+int((a*.94-x0)*rng.uniform(.3,1))
        while x<e: l=int(rng.uniform(.02,.12)*a); cv2.line(im,(x,y),(min(x+l,e),y),(ink,)*3,int(rng.integers(1,5))); x+=l+4
    if rng.random()<.2: cv2.line(im,(int(rng.integers(0,a)),0),(int(rng.integers(0,a)),b),[float(v) for v in rng.uniform(180,255,3)],int(rng.integers(6,40)))
    m=np.zeros((b,a),np.float32); rr=int(min(a,b)*(rng.uniform(.03,.085) if rng.random()<.85 else 0)); cv2.rectangle(m,(rr,0),(a-rr-1,b-1),1.,-1); cv2.rectangle(m,(0,rr),(a-1,b-rr-1),1.,-1)
    for x,y in ((rr,rr),(a-rr-1,rr),(rr,b-rr-1),(a-rr-1,b-rr-1)): cv2.circle(m,(x,y),rr,1.,-1,cv2.LINE_AA)
    return np.clip(im,0,255).astype(np.uint8),m
def paste(rng):
    """a real document cut out of its photo (or a drawn page) on another background"""
    bg=pic(rng.choice(BG)); h,w=bg.shape[:2]; c=min(w,h); cw,ch=int(c*rng.uniform(.6,1)),int(c*rng.uniform(.6,1)); x,y=int(rng.integers(0,w-cw+1)),int(rng.integers(0,h-ch+1))
    sc=cv2.resize(bg[y:y+ch,x:x+cw],(N,N),interpolation=cv2.INTER_LINEAR)
    if rng.random()<.35: sc=cv2.GaussianBlur(sc,(0,0),rng.uniform(.5,2.5))
    if rng.random()<.12: sc=np.clip(np.full_like(sc,1)*rng.uniform(150,250)+rng.normal(0,3,sc.shape),0,255).astype(np.uint8)
    sc=sc.astype(np.float32)
    def sheet():
        if rng.random()<.72:
            i=int(rng.choice(POS)); p=Q[i]*320; im=pic(i); a=(np.linalg.norm(p[0]-p[1])+np.linalg.norm(p[2]-p[3]))/2; b=(np.linalg.norm(p[1]-p[2])+np.linalg.norm(p[3]-p[0]))/2
            s=240/max(a,b,1); a,b=max(24,int(a*s)),max(24,int(b*s)); e=rng.uniform(.0,.012); d=np.float32([[-e*a,-e*b],[a*(1+e),-e*b],[a*(1+e),b*(1+e)],[-e*a,b*(1+e)]])
            return cv2.warpPerspective(im,homog(p,d),(a,b),borderMode=cv2.BORDER_REPLICATE)
        r=float(rng.choice([.707,.77,1/1.414,.63,.4,.28,1.414,1.586])); a,b=(int(240*min(1,r)),int(240*min(1,1/r))); return drawn(rng,max(30,a),max(30,b))
    def lay(sc,doc,lo,hi,mask=None):
        a,b=doc.shape[1],doc.shape[0]
        for t in range(12):
            z=math.sqrt(rng.uniform(lo,hi)*N*N/(a*b)); H=np.array([[z,0,0],[0,z,0],[0,0,1]]); 
            th=math.radians((90*int(rng.integers(4)) if rng.random()<.25 else 0)+rng.normal(0,14)); R=np.array([[math.cos(th),-math.sin(th),0],[math.sin(th),math.cos(th),0],[0,0,1]])
            P=np.eye(3); P[2,:2]=rng.normal(0,.0007,2); H=np.array([[1,0,N/2+rng.normal(0,.1*N)],[0,1,N/2+rng.normal(0,.1*N)],[0,0,1]])@P@R@H@np.array([[1,0,-a/2],[0,1,-b/2],[0,0,1]],float)
            p=ap(H,[[0,0],[a,0],[a,b],[0,b]])
            if okq(p,.04 if mask is None else .025): break
        al=np.zeros((N,N),np.float32); cv2.fillConvexPoly(al,np.int32(np.round(p*16)),1.,cv2.LINE_AA,4)
        if mask is not None: al=np.minimum(al,cv2.warpPerspective(mask,H,(N,N)))
        im=cv2.warpPerspective(doc,H,(N,N),borderMode=cv2.BORDER_REPLICATE).astype(np.float32)*rng.uniform(.75,1.08)
        if rng.random()<.7:
            o=rng.normal(0,4,2); sh=cv2.GaussianBlur(cv2.warpAffine(al,np.float32([[1,0,o[0]],[0,1,o[1]]]),(N,N)),(0,0),rng.uniform(1,7)); sc=sc*(1-rng.uniform(.15,.6)*sh)[...,None]
        return sc*(1-al[...,None])+im*al[...,None],p
    if rng.random()<.22: sc,_=lay(sc,sheet(),.02,.2)      # a smaller paper beside or under it
    if rng.random()<.34: d,m=card(rng); sc,p=lay(sc,d,.035,.62,m)
    else: sc,p=lay(sc,sheet(),.09,.8)
    if rng.random()<.22: sc=hand(sc,p,rng)
    return np.clip(sc,0,255).astype(np.uint8),p
def hand(sc,p,rng):
    """fingers over an edge or a corner"""
    k=int(rng.integers(4)); t=rng.random(); at=p[k]*(1-t)+p[(k+1)%4]*t; out=at-p.mean(0); out/=max(np.linalg.norm(out),1e-3)
    skin=np.float32([rng.uniform(60,170),rng.uniform(90,190),rng.uniform(130,235)])*rng.uniform(.6,1.05); L=np.zeros((N,N),np.float32); side=np.float32([-out[1],out[0]]); n=int(rng.integers(1,5)); wd=rng.uniform(7,15)
    for j in range(n):
        b=at+side*(j-(n-1)/2)*wd*1.1; tip=b-out*rng.uniform(3,26); end=b+out*rng.uniform(40,160); cv2.line(L,tuple(int(v*16) for v in tip),tuple(int(v*16) for v in end),1.,int(wd),cv2.LINE_AA,4)
    L=cv2.GaussianBlur(L,(0,0),.7)[...,None]; tone=skin*(1+.12*cv2.GaussianBlur(rng.normal(0,1,(N,N)).astype(np.float32),(0,0),9)[...,None]*4)
    return sc*(1-L)+tone*L
def empty(rng,i,train):
    im=pic(i); h,w=im.shape[:2]
    if not train: s=N/max(w,h); return cv2.warpPerspective(im,np.diag([s,s,1.]),(N,N),flags=cv2.INTER_AREA)
    im=warp(im,persp(rng,w,h,.8,2.2),(cv2.BORDER_CONSTANT,cv2.BORDER_REFLECT_101)[int(rng.random()<.7)])
    return im
def wiped(i,rng):
    """a real photo with its page taken out: the same desk, nothing on it"""
    im,p=real(i,rng,True); m=np.zeros((N,N),np.uint8); c=p.mean(0); cv2.fillConvexPoly(m,np.int32((p-c)*1.12+c),255); s=cv2.resize(im,(64,64),interpolation=cv2.INTER_AREA); ms=cv2.resize(m,(64,64),interpolation=cv2.INTER_NEAREST)
    f=cv2.resize(cv2.inpaint(s,ms,3,cv2.INPAINT_TELEA),(N,N),interpolation=cv2.INTER_CUBIC).astype(np.float32)+rng.normal(0,rng.uniform(1,5),(N,N,3)); a=cv2.GaussianBlur(m.astype(np.float32)/255,(0,0),2)[...,None]
    return np.clip(im*(1-a)+f*a,0,255).astype(np.uint8)
_g=(np.arange(G,dtype=np.float32)+.5)
def target(p):
    """page, edge band, corner spots at G x G"""
    t=np.zeros((G,G,3),np.float32)
    if p is None: return t
    k=4; s=G*k; q=np.int32(np.round(np.float32(p)*(s/N)*16)); a=np.zeros((s,s),np.float32); cv2.fillPoly(a,[q],1.,cv2.LINE_AA,4); t[...,0]=cv2.resize(a,(G,G),interpolation=cv2.INTER_AREA)
    b=np.zeros((s,s),np.float32); cv2.polylines(b,[q],True,1.,7,cv2.LINE_AA,4); t[...,1]=np.clip(cv2.resize(b,(G,G),interpolation=cv2.INTER_AREA)*1.5,0,1)
    for x,y in np.float32(p)*(G/N): t[...,2]=np.maximum(t[...,2],np.exp(-((_g-x)[None]**2+(_g-y)[:,None]**2)/(2*1.1**2)))
    return t
def sample(seed,tr_pos,tr_neg,wp):
    rng=np.random.default_rng(seed); u=rng.random()
    if u<.42: im,p=real(int(rng.choice(tr_pos,p=wp)),rng,True)
    elif u<.78: im,p=paste(rng)
    elif u<.96: im,p=empty(rng,int(rng.choice(tr_neg)),True),None
    else: im,p=wiped(int(rng.choice(tr_pos,p=wp)),rng),None
    return light(im,rng),p
