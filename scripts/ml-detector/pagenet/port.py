"""weights between the Keras model (net.py) and the PyTorch one (tnet.py)"""
import numpy as np,torch
def units(k):
    """(conv, bn) layers of the Keras model by the PyTorch module they are"""
    import tnet
    out={}; out['stem']=('Conv1','bn_Conv1')
    for i in range(17):
        p='expanded_conv' if i==0 else f'block_{i}'
        if i: out[f'bl.{i}.e']=(p+'_expand',p+'_expand_BN')
        out[f'bl.{i}.d']=(p+'_depthwise',p+'_depthwise_BN'); out[f'bl.{i}.p']=(p+'_project',p+'_project_BN')
    return out
def kshape(w,dw): return np.transpose(w,(2,3,0,1)) if dw else np.transpose(w,(3,2,0,1))
def put(cb,conv,bn):
    w=conv.get_weights()[0]; g=cb.c.groups>1; cb.c.weight.data.copy_(torch.from_numpy(kshape(w,g).copy())); a,b,m,v=bn.get_weights(); cb.b.weight.data.copy_(torch.from_numpy(a)); cb.b.bias.data.copy_(torch.from_numpy(b)); cb.b.running_mean.copy_(torch.from_numpy(m)); cb.b.running_var.copy_(torch.from_numpy(v))
def take(cb,conv,bn):
    w=cb.c.weight.detach().numpy(); g=cb.c.groups>1; conv.set_weights([np.transpose(w,(2,3,0,1)) if g else np.transpose(w,(2,3,1,0))]); bn.set_weights([x.detach().numpy() for x in (cb.b.weight,cb.b.bias,cb.b.running_mean,cb.b.running_var)])
def sub(n,p):
    for s in p.split('.'): n=n[int(s)] if s.isdigit() else getattr(n,s)
    return n
def heads(k):
    """decoder layers of the Keras model in the order net.build makes them"""
    import re
    num=lambda l:int((re.search(r'_(\d+)$',l.name) or [0,0])[1]); names=('top','t1.d','t1.p','t2.d','t2.p','l2','m2.d','m2.p','r1','l1','m1.d','m1.p','l0','m0.d','m0.p','z.d','z.p'); return names
if __name__=='__main__':
    import net,tnet,sys
    k=net.build(.35,40); n=tnet.Net(); ls={l.name:l for l in k.layers}
    for p,(c,b) in units(k).items(): put(sub(n,p),ls[c],ls[b])
    torch.save(n.state_dict(),'init.pt'); n.eval()
    x=np.random.default_rng(1).uniform(-1,1,(1,256,256,3)).astype(np.float32); import tensorflow as tf
    a=tf.keras.Model(k.input,[k.get_layer(q).output for q in ('block_3_expand_relu','block_13_expand_relu','block_16_project_BN')])(x)
    t=n.stem(torch.from_numpy(x).permute(0,3,1,2)); f={}
    for i,b in enumerate(n.bl): t,e=b(t); f[i]=e
    for u,v in zip(a,(f[3],f[13],t)): print('difference',float(np.abs(u.numpy()-v.detach().permute(0,2,3,1).numpy()).max()),float(np.abs(u.numpy()).max()))
