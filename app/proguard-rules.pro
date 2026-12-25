# onnxruntime reads its own classes from native code
-keep class ai.onnxruntime.** { *; }
-dontwarn org.checkerframework.**
-dontwarn com.google.errorprone.**
