# Keep youtubedl-android classes & Jackson/reflection models
-keep class com.yausername.youtubedl_android.** { *; }
-keep class com.yausername.ffmpeg.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**

# Keep Room entities & DAOs
-keep class dev.computindo.danywhere.data.db.** { *; }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
