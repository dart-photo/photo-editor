# kotlinx.serialization ships its own consumer rules; nothing extra needed yet.

# ONNX Runtime looks up its Java classes from native code.
-keep class ai.onnxruntime.** { *; }

# MediaPipe Tasks reaches its Java classes and protobuf messages from native code.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
