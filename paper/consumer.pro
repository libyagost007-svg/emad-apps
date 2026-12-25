# المحرّك ينادي هذه الأسماء من خارج كوتلن
-keep class ly.emad.matn.paper.Native { *; }
-keep class * implements ly.emad.matn.paper.Host { *; }
-keep class ai.onnxruntime.** { *; }
