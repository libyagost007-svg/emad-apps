# the speech engine is called from native code by name
-keep class ly.emad.laqta.Whisper { *; }
-keep interface ly.emad.laqta.Whisper$Cb { *; }
-keep class * implements ly.emad.laqta.Whisper$Cb { *; }
# onnxruntime reads its own classes from native code
-keep class ai.onnxruntime.** { *; }
-dontwarn org.checkerframework.**
-dontwarn com.google.errorprone.**
-dontwarn javax.annotation.**
