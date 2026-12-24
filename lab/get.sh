# lab/get.sh name...: candidate models
mkdir -p m o; H=https://huggingface.co; cp lab/migan.onnx lab/u2netp.onnx m/
g(){ [ -s m/$1 ] || curl -sSLf --retry 3 -o m/$1 $2; }
for x in "$@"; do case $x in
 slim) g slim_enc.onnx $H/Xenova/slimsam-77-uniform/resolve/main/onnx/vision_encoder.onnx; g slim_dec.onnx $H/Xenova/slimsam-77-uniform/resolve/main/onnx/prompt_encoder_mask_decoder.onnx; g slimq_enc.onnx $H/Xenova/slimsam-77-uniform/resolve/main/onnx/vision_encoder_quantized.onnx; g slimq_dec.onnx $H/Xenova/slimsam-77-uniform/resolve/main/onnx/prompt_encoder_mask_decoder_quantized.onnx;;
 mob) g mob_enc.onnx $H/Acly/MobileSAM/resolve/main/mobile_sam_image_encoder.onnx; g mob_dec.onnx $H/Acly/MobileSAM/resolve/main/sam_mask_decoder_multi.onnx;;
 edge) for q in _quantized _fp16; do for f in vision_encoder prompt_encoder_mask_decoder; do for e in onnx onnx_data; do g $f$q.$e $H/onnx-community/EdgeTAM-ONNX/resolve/main/onnx/$f$q.$e; done; done; done;;
 dfine) g dfine.onnx $H/onnx-community/dfine_n_coco-ONNX/resolve/main/onnx/model.onnx; g dfineq.onnx $H/onnx-community/dfine_n_coco-ONNX/resolve/main/onnx/model_quantized.onnx;;
 yolox) for k in nano tiny s; do g yolox_$k.onnx https://github.com/Megvii-BaseDetection/YOLOX/releases/download/0.1.1rc0/yolox_$k.onnx; done;;
 lama) g lama.onnx $H/Carve/LaMa-ONNX/resolve/main/lama_fp32.onnx;;
 mp) g magic_touch.tflite https://storage.googleapis.com/mediapipe-models/interactive_segmenter/magic_touch/float32/1/magic_touch.tflite; g efficientdet_lite0.tflite https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite0/float32/latest/efficientdet_lite0.tflite;;
 coco) curl -sSLf --retry 3 -o ann.zip http://images.cocodataset.org/annotations/annotations_trainval2017.zip; unzip -q -j -o ann.zip annotations/instances_val2017.json; rm ann.zip;;
esac; done; ls -la m
