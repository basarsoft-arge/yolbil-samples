# Kotlin ve standard Android sınıflarını koru
-keep class kotlin.** { *; }
-dontwarn kotlin.**
-keepclassmembers class kotlin.Metadata { *; }

# kotlinx (coroutines, serialization) için
-keep class kotlinx.** { *; }
-dontwarn kotlinx.**

# App'in kendi data class'ları için copy/componentX fonksiyonları


# Sadece kendi Application sınıfını koru


# Reflection ile kullanılanlar (örneğin Gson, Moshi, Room kullanıyorsan)
-keepattributes *Annotation*

# com.basarsoft.yolbil kendi paketim
-keep class com.basarsoft.yolbil.** { *; }
-dontwarn com.basarsoft.yolbil.**

# Gson kullanıyorsan:
-keep class com.google.gson.** { *; }
-dontwarn com.google.gson.**

# Retrofit kullanıyorsan:
-keep class retrofit2.** { *; }
-dontwarn retrofit2.**

# Room kullanıyorsan:
-keep class androidx.room.** { *; }
-dontwarn androidx.room.**

# Android EntryPoints (Activity, Service, BroadcastReceiver)
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider
