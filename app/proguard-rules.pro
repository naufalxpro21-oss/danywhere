# Keep youtubedl-android classes & Jackson/reflection models
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions
-keep class kotlin.Metadata { *; }
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class org.apache.commons.** { *; }
-dontwarn com.fasterxml.jackson.**
-dontwarn org.apache.commons.**

# Keep Room entities & DAOs
-keep class dev.computindo.danywhere.data.db.** { *; }

# Keep AndroidX / OkHttp / Coroutines safe
-dontwarn okhttp3.**
-dontwarn okio.**
