# Keep Retrofit interfaces and Gson models
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.sonora.music.data.model.** { *; }
-keep interface com.sonora.music.data.api.ApiService { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
