# Cornerstone ProGuard / R8 Rules
-keepattributes *Annotation*
-keep class com.cornerstone.bible.core.database.entity.** { *; }
-keep class com.cornerstone.bible.core.database.backup.** { *; }
-keep class com.cornerstone.bible.core.database.prefs.UserPreferences { *; }
-dontwarn kotlinx.serialization.**
