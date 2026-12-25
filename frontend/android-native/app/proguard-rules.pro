# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class top.ihomy.app.nativeclient.**$$serializer { *; }
-keepclassmembers class top.ihomy.app.nativeclient.** {
    *** Companion;
}
-keepclasseswithmembers class top.ihomy.app.nativeclient.** {
    kotlinx.serialization.KSerializer serializer(...);
}
