# the C++ engine is reached by name
-keep class ly.emad.marsam.Core { *; }
# onnxruntime reads its own classes from native code
-keep class ai.onnxruntime.** { *; }
-dontwarn org.checkerframework.**
-dontwarn com.google.errorprone.**
-dontwarn javax.annotation.**
