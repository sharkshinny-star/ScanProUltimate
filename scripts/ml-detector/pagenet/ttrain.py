import os,sys,time,multiprocessing as mp,numpy as np
out=sys.argv[1]; EP=int(sys.argv[2]); STEPS=int(sys.argv[3]); LR=float(sys.argv[4]); INIT=sys.argv[5]; FREEZE=int(sys.argv[6]) if len(sys.argv)>6 else 2; B=32
def work(k,q):
    import data as D
    tr,_=D.split(); p=tr[D.NEG[tr]==0]; n=tr[D.NEG[tr]==1]; w=D.WT[p]/D.WT[p].sum()
    while True:
        xs,ys=[],[]
        for _ in range(B):
            try: im,c=D.sample(int.from_bytes(os.urandom(6),'little'),p,n,w)
            except Exception: im,c=D.sample(1,p,n,w)
            xs.append(im[...,::-1]); ys.append(D.target(c))
        q.put((np.stack(xs),np.stack(ys)))
if __name__=='__main__':
    os.makedirs(out,exist_ok=True); cx=mp.get_context('spawn'); q=cx.Queue(10); ps=[cx.Process(target=work,args=(k,q),daemon=True) for k in range(2)]; [p.start() for p in ps]
    import torch,torch.nn.functional as F,tnet,data as D,quad as U,copy
    torch.set_num_threads(3); n=tnet.Net(); n.load_state_dict(torch.load(INIT)); n=n.to(memory_format=torch.channels_last); em=copy.deepcopy(n).eval()
    froz=[n.stem]+[n.bl[i] for i in range(FREEZE)] if FREEZE>0 else []
    for m in froz:
        for p in m.parameters(): p.requires_grad_(False)
    dec=[p for p in n.parameters() if p.requires_grad and p.ndim>1]; nod=[p for p in n.parameters() if p.requires_grad and p.ndim<=1]; o=torch.optim.AdamW([{'params':dec,'weight_decay':3e-3},{'params':nod,'weight_decay':0}],LR); T=EP*STEPS; sch=torch.optim.lr_scheduler.OneCycleLR(o,LR,total_steps=T+1,pct_start=.05,div_factor=20,final_div_factor=50)
    def loss(t,z):
        m,b,c=t[:,0],t[:,1],t[:,2]; zm,zb,zc=z[:,0],z[:,1],z[:,2]; pm=zm.sigmoid(); has=(m.sum((1,2))>0).float()
        lm=(F.binary_cross_entropy_with_logits(zm,m,reduction='none')*(1+2*b)).mean((1,2))*torch.where(has>0,1.,1.5); i=(m*pm).sum((1,2)); di=has*(1-(2*i+1)/((m+pm).sum((1,2))+1))
        lb=F.binary_cross_entropy_with_logits(zb,b,pos_weight=torch.tensor(3.),reduction='none').mean((1,2)); pc=zc.sigmoid().clamp(1e-5,1-1e-5); lc=(-(c*(1-pc)**2*pc.log()*8+(1-c)**4*pc*pc*(1-pc).log())).sum((1,2))/40
        return (lm*2+di*1.5+lb*.5+lc*.3).mean()
    def prep(x): return torch.from_numpy(x).permute(0,3,1,2).float().div(127.5).sub(1).contiguous(memory_format=torch.channels_last)
    _,va=D.split(); VP=va[D.NEG[va]==0]; VN=va[D.NEG[va]==1]; vx=[D.real(i,None,False) for i in VP]; vn=[D.empty(None,i,False) for i in VN]; im=np.stack([a for a,_ in vx]+vn)[...,::-1].copy()
    def val():
        with torch.no_grad(): r=np.concatenate([em(prep(im[i:i+64])).sigmoid().permute(0,2,3,1).numpy() for i in range(0,len(im),64)])
        s=[]; fa=0
        for j in range(len(im)):
            c,sure=U.decode(r[j,...,0],r[j,...,2])
            if j<len(vx): s.append(0. if c is None else U.iou(c*4,vx[j][1]))
            else: fa+=c is not None and sure>.6
        torch.save(em.state_dict(),out+'/ema.pt'); s=np.array(s); return s.mean(),(s>.9).mean(),(s>.95).mean(),fa,len(vn)
    t0=time.time(); ls=[]; wait=0
    for i in range(T):
        n.train(); [m.eval() for m in froz]; t=time.time(); x,y=q.get(); wait+=time.time()-t; l=loss(torch.from_numpy(y).permute(0,3,1,2),n(prep(x))); o.zero_grad(set_to_none=True); l.backward(); torch.nn.utils.clip_grad_norm_(dec+nod,5.); o.step(); sch.step(); ls.append(float(l))
        d=min(.998,(i+1)/(i+20))
        with torch.no_grad():
            for a,b in zip(em.state_dict().values(),n.state_dict().values()):
                if a.dtype.is_floating_point: a.mul_(d).add_(b,alpha=1-d)
                else: a.copy_(b)
        if i==50: print('50 steps',round(time.time()-t0),'s, waited',round(wait,1),flush=True)
        if (i+1)%STEPS==0: v=val(); print(f'ep {(i+1)//STEPS} loss {np.mean(ls[-STEPS:]):.4f} val iou {v[0]:.3f} >.9 {v[1]:.3f} >.95 {v[2]:.3f} false {v[3]}/{v[4]} t {time.time()-t0:.0f}s wait {wait:.0f}s',flush=True)
    for p in ps: p.terminate()
    print('DONE',flush=True)
