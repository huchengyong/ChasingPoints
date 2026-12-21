# Preserve generic signatures, annotations, and inner classes needed by kotlinx.serialization
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# kotlinx.serialization
# Keep `Companion` object fields of serializable classes.
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

# Keep `serializer()` on companion objects (both default and named) of serializable classes.
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep `INSTANCE.serializer()` of serializable objects.
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep generated serializers and companion entrypoints in app package
-keep,includedescriptorclasses class cn.dianzaozao.zhuifen.**$$serializer { *; }
-keepclassmembers class cn.dianzaozao.zhuifen.** {
    *** Companion;
}
-keepclasseswithmembers class cn.dianzaozao.zhuifen.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep enum values/valueOf used during serialization
-keepclassmembers enum cn.dianzaozao.zhuifen.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

-dontnote kotlinx.serialization.AnnotationsKt
