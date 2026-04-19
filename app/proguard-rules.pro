# Keep AIDL-generated stub classes
-keep class com.shelterpro.IShelterService { *; }
-keep class com.shelterpro.IShelterService$** { *; }
-keep class com.shelterpro.IShelterHostService { *; }
-keep class com.shelterpro.IShelterHostService$** { *; }

# Keep Device Admin Receiver
-keep class com.shelterpro.admin.ShelterDeviceAdminReceiver { *; }

# Keep service classes
-keep class com.shelterpro.service.** { *; }

# Kotlin serialization / coroutines
-keepattributes *Annotation*
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
