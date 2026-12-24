# MI-GAN (MIT) to ONNX, then speed of both picture models on an ARM processor, and quality of the erase on photos with a known answer
import torch,numpy as np,onnxruntime as ort,time,glob,json
from PIL import Image
m=torch.jit.load('migan_traced.pt',map_location='cpu').eval(); x=torch.rand(1,4,512,512)
with torch.no_grad(): y=m(x)
torch.onnx.export(m,(x,),'migan.onnx',opset_version=17,input_names=['in'],output_names=['out'],dynamo=False)
import os; print('migan.onnx',os.path.getsize('migan.onnx'))
res={}
for n,f,sh in[('migan','migan.onnx',(1,4,512,512)),('u2netp','lab/u2netp.onnx',(1,3,320,320))]:
    for th in(2,4):
        o=ort.SessionOptions(); o.intra_op_num_threads=th; s=ort.InferenceSession(f,o,providers=['CPUExecutionProvider']); a=np.random.rand(*sh).astype('float32'); i=s.get_inputs()[0].name; s.run(None,{i:a}); t=time.time()
        for _ in range(5): s.run(None,{i:a})
        res[f'{n}_{th}thr_ms']=round((time.time()-t)*200)
s=ort.InferenceSession('migan.onnx',providers=['CPUExecutionProvider']); print('onnx vs torch', float(abs(s.run(None,{'in':x.numpy()})[0]-y.numpy()).max()))
def psnr(a,b): return float(10*np.log10(255**2/max(1e-6,((a-b)**2).mean())))
os.makedirs('out',exist_ok=True)
for f in sorted(glob.glob('lab/img/er?.png')):
    c=np.asarray(Image.open(f),'float32'); g=np.asarray(Image.open(f[:-4]+'_clean.png').convert('RGB'),'float32'); k=(np.asarray(Image.open(f[:-4]+'_mask.png'),'float32')>127).astype('float32')
    inp=np.concatenate([(.5-k)[None],((c/127.5-1)*(1-k[...,None])).transpose(2,0,1)])[None].astype('float32'); o=(s.run(None,{'in':inp})[0][0].transpose(1,2,0)*127.5+127.5).clip(0,255); r=np.where(k[...,None]>0,o,c)
    q=k>0; res[os.path.basename(f)[:-4]+'_psnr_hole']=round(psnr(r[q],g[q]),1); Image.fromarray(np.concatenate([c,r,g],1).astype('uint8')).save('out/'+os.path.basename(f)[:-4]+'.jpg',quality=88)
print('RES',json.dumps(res))
