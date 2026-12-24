mkdir -p o m; H=https://huggingface.co
for f in models/v1.onnx models/v1-int8.onnx book/lines.onnx; do curl -sSLf -o o/$(basename $f) $H/ieasybooks-org/waraqa/resolve/v1/$f; done
for r in Xenova/slimsam-77-uniform Acly/MobileSAM onnx-community/dfine_n_coco-ONNX onnx-community/EdgeTAM-ONNX onnx-community/sam2.1-hiera-tiny-ONNX Carve/LaMa-ONNX onnx-community/ISNet-ONNX; do echo "== $r"; curl -s "$H/api/models/$r?blobs=true" | python3 -c "
import json,sys
d=json.load(sys.stdin); print((d.get('cardData') or {}).get('license'), d.get('sha'))
for s in d.get('siblings',[]): print(' ',s['rfilename'],s.get('size'))"; done > o/list.txt 2>&1
g(){ curl -sSLf -o m/$1 $H/$2 || echo "miss $2"; }
g slim_enc.onnx Xenova/slimsam-77-uniform/resolve/main/onnx/vision_encoder.onnx; g slim_dec.onnx Xenova/slimsam-77-uniform/resolve/main/onnx/prompt_encoder_mask_decoder.onnx
g mob_enc.onnx Acly/MobileSAM/resolve/main/mobile_sam_image_encoder.onnx; g mob_dec.onnx Acly/MobileSAM/resolve/main/sam_mask_decoder_multi.onnx; g mob_dec1.onnx Acly/MobileSAM/resolve/main/sam_mask_decoder_single.onnx
g dfine.onnx onnx-community/dfine_n_coco-ONNX/resolve/main/onnx/model.onnx; g lama.onnx Carve/LaMa-ONNX/resolve/main/lama_fp32.onnx
python3 - > o/io.txt 2>&1 <<'P'
import onnxruntime as o,glob,os
for f in sorted(glob.glob('m/*.onnx')+glob.glob('o/*.onnx')):
    try:
        s=o.InferenceSession(f); print(f,os.path.getsize(f)); [print('  in',i.name,i.shape,i.type) for i in s.get_inputs()]; [print('  out',i.name,i.shape) for i in s.get_outputs()]; print('  meta',{k:v[:900] for k,v in s.get_modelmeta().custom_metadata_map.items()})
    except Exception as e: print(f,'ERR',str(e)[:200])
P
cat o/list.txt o/io.txt
