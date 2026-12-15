# Expense Manager R8 / ProGuard release rules

# Preserve line numbers for stack trace deobfuscation with mapping.txt while hiding source filenames
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Room databases, DAOs, entities, and generated implementations
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.example.data.**_Impl { *; }
-keep class com.example.vault.**_Impl { *; }

# Keep manifest-declared components (Activity, BroadcastReceivers, AppWidgetProvider)
-keep public class com.example.MainActivity { *; }
-keep public class com.example.domain.BootReceiver { *; }
-keep public class com.example.domain.RecurringReminderReceiver { *; }
-keep public class com.example.domain.RecurringActionReceiver { *; }
-keep public class com.example.domain.UpdateInstallReceiver { *; }
-keep public class com.example.widget.TodaySpendWidgetProvider { *; }
-keep public class com.example.widget.WidgetActionReceiver { *; }

# Keep Google ML Kit on-device text recognition components
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# Suppress benign warnings from optional OkHttp / JVM platform integrations
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn java.lang.invoke.StringConcatFactory
