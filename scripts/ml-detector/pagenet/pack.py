# all pictures as 320 px squares (longer side 320, rest zero) in one file, with corners in 0..1 of the square, a class and a weight
import csv,glob,numpy as np,cv2,os
from concurrent.futures import ThreadPoolExecutor
D=__import__('os').environ['PAGENET_DATA']+'/'; Z=320
tr=[r for g in sorted(glob.glob(D+'tr_*.csv')) for r in csv.reader(open(g))]
e=np.load(D+'emb.npz'); m,a=e['m'],e['a']; ok=m<=.7
nb=np.concatenate([((a[i:i+512]@a[ok].T)>.72).sum(1) for i in range(0,len(a),512)]); w=1/np.sqrt(np.maximum(nb,1))
items=[(D+'tr/'+r[0],int(r[2]),np.float32(r[5:13]).reshape(4,2) if r[2]=='0' else None,w[i],r[1]) for i,r in enumerate(tr) if ok[i]]
oi=list(csv.DictReader(open(D+'oi_used.csv')))
items+=[(D+f'oi/{r["id"]}.jpg',1,None,1.0 if r['hard']=='1' else .5,'oi') for r in oi]
items+=[(p,1,None,.5,'cc0') for p in sorted(glob.glob(D+'cc0/*.jpg'))]
X=np.lib.format.open_memmap('x.npy','w+',np.uint8,(len(items),Z,Z,3)); Q=np.zeros((len(items),4,2),np.float32); S=np.zeros((len(items),2),np.float32)
def one(k):
    p,neg,q,_,_=items[k]; im=cv2.imread(p)
    if im is None: return 0
    h,wd=im.shape[:2]; s=Z/max(h,wd); nh,nw=max(1,round(h*s)),max(1,round(wd*s)); X[k,:nh,:nw]=cv2.resize(im,(nw,nh),interpolation=cv2.INTER_AREA if s<1 else cv2.INTER_LINEAR)
    S[k]=(nw/Z,nh/Z)
    if q is not None: Q[k]=q*S[k]
    return 1
with ThreadPoolExecutor(3) as ex: print(sum(ex.map(one,range(len(items)))),len(items))
X.flush(); np.savez('meta.npz',q=Q,s=S,neg=np.int8([i[1] for i in items]),w=np.float32([i[3] for i in items]),src=np.array([i[4] for i in items]))
import collections; print(collections.Counter(i[4] for i in items)); print(Q[:3],S[:3])
