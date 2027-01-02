import os; os.environ.setdefault('TF_CPP_MIN_LOG_LEVEL','3')
import tensorflow as tf
K=tf.keras; L=K.layers
def build(alpha=.35,width=40,weights='imagenet'):
    b=K.applications.MobileNetV2(input_shape=(256,256,3),alpha=alpha,include_top=False,weights=None)
    if weights: b.load_weights(K.utils.get_file(f'mnv2_{alpha}.h5',f'https://storage.googleapis.com/tensorflow/keras-applications/mobilenet_v2/mobilenet_v2_weights_tf_dim_ordering_tf_kernels_{alpha}_224_no_top.h5'))
    for l in b.layers:
        if isinstance(l,L.BatchNormalization): l.momentum=.98
    f=[b.get_layer(n).output for n in ('block_3_expand_relu','block_6_expand_relu','block_13_expand_relu','block_16_project_BN')]
    def cv(x,c,k=1): return L.ReLU(6.)(L.BatchNormalization(momentum=.98)(L.Conv2D(c,k,padding='same',use_bias=False)(x)))
    def dw(x,c,d=0): x=L.ReLU(6.)(L.BatchNormalization(momentum=.98)(L.DepthwiseConv2D(5 if d else 3,padding='same',use_bias=False)(x))); return cv(x,c)
    x=cv(f[3],width*2); x=L.Add()([x,dw(x,width*2)]); x=L.Add()([x,dw(x,width*2)])
    for g,c in ((f[2],width*2),(f[1],width),(f[0],width)):
        if x.shape[-1]!=c: x=cv(x,c)
        x=L.Add()([L.UpSampling2D(2,interpolation='bilinear')(x),cv(g,c)]); x=L.Add()([x,dw(x,c)])
    x=L.Add()([x,dw(x,width)])
    return K.Model(b.input,L.Conv2D(3,1,activation='sigmoid',name='maps',bias_initializer=K.initializers.Constant(-1.5))(x))
def loss(t,p):
    p=tf.clip_by_value(p,1e-5,1-1e-5); m,b,c=t[...,0],t[...,1],t[...,2]; pm,pb,pc=p[...,0],p[...,1],p[...,2]
    bce=-(m*tf.math.log(pm)+(1-m)*tf.math.log(1-pm)); has=tf.cast(tf.reduce_sum(m,[1,2])>0,tf.float32)
    lm=tf.reduce_mean(bce*(1+2*b),[1,2])*tf.where(has>0,1.,1.5); i=tf.reduce_sum(m*pm,[1,2]); dice=has*(1-(2*i+1)/(tf.reduce_sum(m+pm,[1,2])+1))
    lb=tf.reduce_mean(-(3*b*tf.math.log(pb)+(1-b)*tf.math.log(1-pb)),[1,2])
    hit=tf.cast(c>.95,tf.float32); lc=-(c*tf.pow(1-pc,2.)*tf.math.log(pc)*8+tf.pow(1-c,4.)*pc*pc*tf.math.log(1-pc)); lc=tf.reduce_sum(lc,[1,2])/40.
    return tf.reduce_mean(lm*2+dice*1.5+lb*.5+lc*.3)
