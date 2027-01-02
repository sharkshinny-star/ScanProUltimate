# export.py <weights.pt> <out.tflite> : through Keras to TensorFlow Lite (32-bit, and _f16 beside it), checked against PyTorch
import sys,os; os.environ['TF_CPP_MIN_LOG_LEVEL']='3'
import numpy as np,torch,net,tnet,port,tensorflow as tf
k=net.build(.35,40,weights=None); n=tnet.Net(); n.load_state_dict(torch.load(sys.argv[1])); n.eval(); L={l.name:l for l in k.layers}
for p,(c,b) in port.units(k).items(): port.take(port.sub(n,p),L[c],L[b])
i0=[l.name for l in k.layers].index('block_16_project_BN')
rest=k.layers; base={x for v in port.units(k).values() for x in v}
def inorder(t): return [l for l in k.layers if isinstance(l,t) and l.name not in base and not l.name.startswith(('block_','expanded','Conv','bn_Conv')) and l.name!='maps']
import re; num=lambda l:int((re.search(r'_(\d+)$',l.name) or [0,0])[1])
cv=sorted(inorder(tf.keras.layers.Conv2D),key=num); dw=[l for l in sorted(inorder(tf.keras.layers.DepthwiseConv2D),key=num)]; cv=[l for l in cv if not isinstance(l,tf.keras.layers.DepthwiseConv2D)]; bn=sorted(inorder(tf.keras.layers.BatchNormalization),key=num)
i=j=m=0
for h in port.heads(k):
    if h.endswith('.d'): l=dw[j]; j+=1
    else: l=cv[i]; i+=1
    port.take(port.sub(n,h),l,bn[m]); m+=1
print('layers',i,len(cv),j,len(dw),m,len(bn))
k.get_layer('maps').set_weights([np.transpose(n.out.weight.detach().numpy(),(2,3,1,0)),n.out.bias.detach().numpy()])
x=np.random.default_rng(1).uniform(-1,1,(2,256,256,3)).astype(np.float32); a=k.predict(x,verbose=0)
with torch.no_grad(): b=torch.sigmoid(n(torch.from_numpy(x).permute(0,3,1,2))).permute(0,2,3,1).numpy()
print('largest difference, Keras and PyTorch',float(np.abs(a-b).max()))
f=tf.function(lambda v:k(v,training=False),input_signature=[tf.TensorSpec([1,256,256,3],tf.float32)])
from tensorflow.python.framework.convert_to_constants import convert_variables_to_constants_v2
fz=convert_variables_to_constants_v2(f.get_concrete_function())
for half in (False,True):
    c=tf.lite.TFLiteConverter.from_concrete_functions([fz])
    if half: c.optimizations=[tf.lite.Optimize.DEFAULT]; c.target_spec.supported_types=[tf.float16]
    o=sys.argv[2].replace('.tflite','_f16.tflite') if half else sys.argv[2]; d=c.convert(); open(o,'wb').write(d)
    t=tf.lite.Interpreter(model_path=o); t.allocate_tensors(); t.set_tensor(t.get_input_details()[0]['index'],x[:1]); t.invoke(); y=t.get_tensor(t.get_output_details()[0]['index']); print(o,len(d),'difference',float(np.abs(y-b[:1]).max()),sorted({q['op_name'] for q in t._get_ops_details()}))
