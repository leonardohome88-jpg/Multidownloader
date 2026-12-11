# yt-dlp para Android usa reflexión (Jackson) para leer la información de los videos
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
-dontwarn org.apache.commons.**
-keep class org.apache.commons.** { *; }
