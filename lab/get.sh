# sources and models that are too big for the repository, each at one exact version and checked
set -e
J=app/src/main/cpp/libjpeg-turbo; git clone -q --depth 1 --branch 3.1.2 https://github.com/libjpeg-turbo/libjpeg-turbo $J
test "$(git -C $J rev-parse HEAD)" = 4e151a4ad91001b3aa8c2ece2205c15f487ce320
U=https://huggingface.co/Xenova/slimsam-77-uniform/resolve/5850ab45f587c112167512ffef949107115e26a0/onnx; M=app/src/main/assets/m
curl -sSLf --retry 4 -o $M/look.onnx $U/vision_encoder_quantized.onnx; curl -sSLf --retry 4 -o $M/cut.onnx $U/prompt_encoder_mask_decoder_quantized.onnx
test "$(stat -c %s $M/look.onnx)" = 8882165; test "$(stat -c %s $M/cut.onnx)" = 4903810; sha256sum $M/*.onnx
[ -f lab/models.sha256 ] && sha256sum -c lab/models.sha256; echo "sources ready"
