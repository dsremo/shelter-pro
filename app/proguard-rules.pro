# Keep Device Admin Receiver — framework instantiates it by name and invokes
# methods like onReceive() reflectively
-keep class com.shelterpro.admin.ShelterDeviceAdminReceiver { *; }

# Keep service classes — QS tile + VPN + AutoFreeze are resolved from manifest
-keep class com.shelterpro.service.** { *; }
-keep class com.shelterpro.tile.** { *; }

# Keep the WorkManager Worker — framework instantiates by reflection
-keep class com.shelterpro.receiver.AdbCheckWorker { *; }

# Kotlin coroutines
-keepattributes *Annotation*
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }

-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi
-dontwarn javax.annotation.Nullable
-dontwarn javax.annotation.concurrent.GuardedBy
