# Keep Kotlinx Serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.c7c9d5.**$$serializer { *; }
-keepclassmembers class com.c7c9d5.** {
    *** Companion;
}
-keepclasseswithmembers class com.c7c9d5.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room entities & DAOs
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Keep Zstd JNI bindings
-keep class com.github.luben.zstd.** { *; }
-dontwarn com.github.luben.zstd.**
