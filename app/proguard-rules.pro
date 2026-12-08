-keepattributes *Annotation*, RuntimeVisibleAnnotations, AnnotationDefault, Signature, InnerClasses, EnclosingMethod

# kotlinx.serialization: serializers are looked up through the companion object
# and generated `$$serializer` classes at runtime.
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    static ** Companion;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers public class **$$serializer {
    private ** descriptor;
}
-dontnote kotlinx.serialization.**
-dontwarn kotlinx.serialization.internal.ClassValueReferences

# OkHttp probes optional platform security providers; they are absent on Android.
-dontwarn okhttp3.internal.platform.**
-dontwarn okio.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# Room loads the generated database implementation by name and the generated
# implementation constructs the DAO implementations.
-keep class * extends androidx.room.RoomDatabase {
    void <init>();
}
-keep class io.github.mgarmash.filex.data.db.**_Impl { *; }
-dontwarn androidx.room.paging.**

# WorkManager instantiates workers reflectively from the class name persisted
# in its work database, including work enqueued before an app update.
-keepnames class * extends androidx.work.ListenableWorker
-keepclassmembers public class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class androidx.work.WorkerParameters

# Coil targets must keep their inheritance chain: vertically merging target
# implementations can drop default image lifecycle callbacks in release builds.
-keep class * extends coil3.target.GenericViewTarget { *; }
