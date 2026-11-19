# Bundled models

| File | Model | Licence | Source | SHA-256 |
|---|---|---|---|---|
| `u2netp.onnx` (4.6 MB, 320×320) | U²-Netp, Qin et al., "U²-Net: Going Deeper with Nested U-Structure for Salient Object Detection" (2020) | Apache-2.0 (github.com/xuebinqin/U-2-Net) | ONNX export published by the rembg project: github.com/danielgatis/rembg/releases/download/v0.0.0/u2netp.onnx | 309c8469258dda742793dce0ebea8e6dd393174f89934733ecc8b14c76f4ddd8 |
| `modnet.onnx` (25.9 MB, fp32, dynamic size) | MODNet, Ke et al., "MODNet: Trimap-Free Portrait Matting in Real Time" (AAAI 2022) | Apache-2.0 (github.com/ZHKKKe/MODNet; model card huggingface.co/Xenova/modnet) | huggingface.co/Xenova/modnet/resolve/main/onnx/model.onnx | 07c308cf0fc7e6e8b2065a12ed7fc07e1de8febb7dc7839d7b7f15dd66584df9 |

Preprocessing
- U²-Netp: resize to 320×320, divide by the image maximum, ImageNet mean (0.485, 0.456, 0.406) / std (0.229, 0.224, 0.225), NCHW; output `1959` (first, 1×1×320×320) min-max normalised.
- MODNet: short side 512, both sides rounded down to a multiple of 32, pixels mapped to [-1, 1], NCHW, input `input`; output `output` is alpha 0..1.
