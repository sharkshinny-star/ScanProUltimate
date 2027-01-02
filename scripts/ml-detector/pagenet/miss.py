# miss.py <out.png> <group prefixes,comma> [max]: the photos the page finder gets wrong, green the label, red its own outline
import sys,pickle,csv,cv2,numpy as np
S=__import__('os').environ['PAGENET_DATA']+'/'; rows=pickle.load(open('ev.pkl','rb')); R={r[0]:r for r in csv.reader(open(S+'rev.csv'))}; Q=pickle.load(open('evq.pkl','rb'))
o=[]; gs=sys.argv[2].split(',')
for r in rows:
    if r[2] or r[3]>=.9 or not any(r[1].startswith(g) for g in gs): continue
    im=cv2.imread(S+'rev/'+r[0]); h,w=im.shape[:2]; f=300/max(h,w); im=cv2.resize(im,(round(w*f),round(h*f))); c=np.zeros((318,300,3),np.uint8); c[18:18+im.shape[0],:im.shape[1]]=im; sz=np.float32([im.shape[1],im.shape[0]])
    t=np.float32(R[r[0]][5:13]).reshape(4,2)*sz+[0,18]; cv2.polylines(c,[np.int32(t)],True,(0,255,0),2)
    if Q.get(r[0]) is not None: cv2.polylines(c,[np.int32(Q[r[0]]*sz+[0,18])],True,(0,0,255),2)
    cv2.putText(c,f'{r[0][:4]} {r[3]:.2f} s{r[4]:.2f} {r[1][:14]}',(2,13),0,.42,(255,255,255),1); o.append(c)
o=o[:int(sys.argv[3]) if len(sys.argv)>3 else 40]
while len(o)%8: o.append(np.zeros((318,300,3),np.uint8))
cv2.imwrite(sys.argv[1],np.vstack([np.hstack(o[k:k+8]) for k in range(0,len(o),8)]))
