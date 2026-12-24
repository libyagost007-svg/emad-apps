# keeps weights in half precision and widens them when the model opens: half the file, same arithmetic
import onnx,sys,numpy as np
from onnx import numpy_helper as nh,helper as h,TensorProto as T
m=onnx.load(sys.argv[1]); g=m.graph; new=[]; keep=[]
for i in g.initializer:
    if i.data_type==T.FLOAT and np.prod(i.dims)>=512:
        a=nh.to_array(i); b=a.astype(np.float16)
        if not np.isfinite(b).all(): keep.append(i); continue
        t=nh.from_array(b,i.name+'_h'); keep.append(t); new.append(h.make_node('Cast',[i.name+'_h'],[i.name],name='w_'+i.name,to=T.FLOAT))
    else: keep.append(i)
del g.initializer[:]; g.initializer.extend(keep); ns=list(g.node); del g.node[:]; g.node.extend(new+ns); onnx.save(m,sys.argv[2])
