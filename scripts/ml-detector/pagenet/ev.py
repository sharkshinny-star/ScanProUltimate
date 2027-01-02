# ev.py <weights> [only photos list csv=rev.csv dir=rev] : the page finder alone and with the app's own outline, on photos it never saw
import sys,csv,cv2,numpy as np,torch,collections,tnet,quad as U
w=sys.argv[1]; S=__import__('os').environ['PAGENET_DATA']+'/'; torch.set_num_threads(2)
n=tnet.Net(); n.load_state_dict(torch.load(w)); n.eval(); N=256
P={r[0]:r for r in csv.reader(open(S+'p0.csv'))}; R=list(csv.reader(open(S+'rev.csv'))); g=collections.defaultdict(lambda:[0,0,0,0]); rows=[]; qs={}
def iou(a,b): return U.iou(np.float32(a)*512,np.float32(b)*512,512)
for s in range(0,len(R),32):
    b=R[s:s+32]; X=[]; sc=[]
    for r in b:
        im=cv2.imread(S+'rev/'+r[0]); h,wd=im.shape[:2]; f=N/max(h,wd); nh,nw=round(h*f),round(wd*f); c=np.zeros((N,N,3),np.uint8); c[:nh,:nw]=cv2.resize(im,(nw,nh),interpolation=cv2.INTER_AREA); X.append(c[...,::-1]); sc.append((nw/N,nh/N))
    x=torch.from_numpy(np.stack(X).astype(np.float32)/127.5-1).permute(0,3,1,2)
    with torch.no_grad(): y=torch.sigmoid(n(x)).permute(0,2,3,1).numpy()
    for r,m,(fw,fh) in zip(b,y,sc):
        q,c=U.decode(m[...,0],m[...,2]); q=None if q is None else q/64/np.float32([fw,fh]); p=P[r[0]]; neg=r[2]=='1'
        qs[r[0]]=q
        t=None if neg else np.float32(r[5:13]).reshape(4,2); k=np.float32(p[10].split()).reshape(4,2) if len(p[10].split())==8 and p[6]=='1' else None
        rows.append((r[0],r[1],neg,0. if q is None or neg else iou(q,t),c,0. if k is None or neg else iou(k,t),0. if k is None or q is None else iou(k,q),q is not None,k is not None,float(p[5]),float(m[...,0].max())))
import pickle; pickle.dump(rows,open('ev.pkl','wb')); pickle.dump(qs,open('evq.pkl','wb'))
pos=[r for r in rows if not r[2]]; neg=[r for r in rows if r[2]]
print('model right >.9: %d/%d  >.95: %d  classical right: %d'%(sum(r[3]>=.9 for r in pos),len(pos),sum(r[3]>=.95 for r in pos),sum(r[5]>=.9 for r in pos)))
for th in (.5,.6,.7,.8,.85,.9): print('sure>=%.2f: right %d wrong %d none %d | false pages %d/%d'%(th,sum(r[3]>=.9 and r[4]>=th for r in pos),sum(r[3]<.9 and r[4]>=th for r in pos),sum(r[4]<th for r in pos),sum(r[4]>=th for r in neg),len(neg)))
ag=[r for r in pos if r[6]>=.9]; print('agree %d: right classical %d model %d'%(len(ag),sum(r[5]>=.9 for r in ag),sum(r[3]>=.9 for r in ag)))
print('either right',sum(max(r[3],r[5])>=.9 for r in pos),' classical right, model wrong',sum(r[5]>=.9>r[3] for r in pos))
for r in pos: a=g[r[1]]; a[0]+=1; a[1]+=r[3]>=.9; a[2]+=r[5]>=.9
print(' '.join(f"{k[:22]}:{v[1]}/{v[0]}({v[2]})" for k,v in sorted(g.items(),key=lambda x:x[1][1]-x[1][0])[:30]))
