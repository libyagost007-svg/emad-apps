-keep class com.googlecode.** { *; }
-dontwarn org.slf4j.**
-keep class android.print.PdfPrint** { *; }
# PDFBox: مفككات اختيارية ما نستعملوهاش (JPEG2000)
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
