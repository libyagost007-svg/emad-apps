# محرك التحميل (yt-dlp وffmpeg وبايثون) يتنادى من مكتبة youtubedl-android: ما ينقصش منه شي
-keep class com.yausername.** { *; }
-keep class org.apache.commons.compress.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keepclassmembers class * { @com.fasterxml.jackson.annotation.* <fields>; @com.fasterxml.jackson.annotation.* <methods>; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions
# حالات الطابور تتقرا بأسمائها من الملف
-keepclassmembers enum ly.emad.jalib.** { *; }
-dontwarn **
