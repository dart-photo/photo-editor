#!/bin/zsh
# Rebuilds app/src/main/assets/models/sky_deeplab_mnv2_ade20k_int8.onnx (developer step, not part of the build).
# Source: Google DeepLab model zoo (tensorflow/models, Apache-2.0), MobileNetV2 trained on ADE20K.
# Keeps only the network core: input = normalised image NHWC [1,513,513,3] in -1..1 (the app resizes / pads),
# output = logits [1,129,129,151]; ADE20K "sky" is class 3 here (0 = other).
set -e
HERE=${0:A:h}
W=${1:-$TMPDIR/sky-model}
mkdir -p $W && cd $W
curl -sSL -o deeplab.tar.gz http://download.tensorflow.org/models/deeplabv3_mnv2_ade20k_train_2018_12_03.tar.gz
echo "9565ccd0f43dc5fa92e4b99537049890c27e420527a76f28265e861c6f55776c  deeplab.tar.gz" | shasum -a 256 -c
tar xzf deeplab.tar.gz
uv venv --python 3.11 venv -q
VIRTUAL_ENV=$W/venv uv pip install -q "tensorflow==2.15.1" "tf2onnx==1.16.1" "onnx==1.16.2" onnxruntime "numpy<2"
./venv/bin/python -m tf2onnx.convert --graphdef deeplabv3_mnv2_ade20k_train_2018_12_03/frozen_inference_graph.pb \
  --inputs "MobilenetV2/MobilenetV2/input:0[1,513,513,3]" --outputs "logits/semantic/BiasAdd:0" --opset 17 --output sky_fp32.onnx
# Per-tensor uint8 weights: sky probability stays within ~1 % of fp32 (per-channel int8 broke it on test photos).
./venv/bin/python -c "from onnxruntime.quantization import quantize_dynamic, QuantType; quantize_dynamic('sky_fp32.onnx', 'sky_int8.onnx', weight_type=QuantType.QUInt8, op_types_to_quantize=['Conv','MatMul'])"
# Exact Resize sizes: ONNX Runtime >= 1.27 (Android) rounds 65 × 1.9846153 down to 128 and rejects the graph.
./venv/bin/python -I $HERE/fix-sky-resize.py sky_int8.onnx sky_int8.onnx
echo "Built $W/sky_int8.onnx"
