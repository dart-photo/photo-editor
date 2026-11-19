# kotlinx.serialization ships its own consumer rules; nothing extra needed yet.

# ONNX Runtime looks up its Java classes from native code.
-keep class ai.onnxruntime.** { *; }
