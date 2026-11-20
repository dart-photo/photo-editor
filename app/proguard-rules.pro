# kotlinx.serialization ships its own consumer rules; nothing extra needed yet.

# ONNX Runtime looks up its Java classes from native code.
-keep class ai.onnxruntime.** { *; }

# MediaPipe Tasks reaches its Java classes and protobuf messages from native code.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
# Unused MediaPipe paths (image embedder on LiteRT-LM, graph profiler, AutoValue memoization) reference classes that are not shipped.
-dontwarn com.google.ai.edge.litertlm.**
-dontwarn com.google.auto.value.extension.memoized.Memoized
-dontwarn com.google.mediapipe.proto.CalculatorProfileProto$CalculatorProfile
-dontwarn com.google.mediapipe.proto.GraphTemplateProto$CalculatorGraphTemplate
# Flogger (used by MediaPipe) finds its caller by walking the stack and loads its backend by name; renaming breaks both.
-keep class com.google.common.flogger.** { *; }
