# proguard-rules.pro
# FIX (build): was a 1-byte empty file; R8 now enabled in release so these rules are active.
#
# The app uses no reflection, no serialisation, no third-party SDK, and no
# JNI. The default android-optimize.txt rules handle AppWidgetProvider and
# BroadcastReceiver subclasses automatically.
#
# Keep rules are therefore minimal:

# Keep all widget providers so the system can instantiate them by name from the manifest.
-keep public class * extends android.appwidget.AppWidgetProvider

# Keep BroadcastReceivers referenced from the manifest.
-keep public class * extends android.content.BroadcastReceiver

# Keep the foreground Service.
-keep public class * extends android.app.Service

# Keep data classes used with SharedPreferences (no reflection, but good practice).
-keep class com.yaksh.nothingwidgets.data.StepSnapshot { *; }
-keep class com.yaksh.nothingwidgets.data.CompassSnapshot { *; }
-keep class com.yaksh.nothingwidgets.util.RingerSnapshot { *; }

# If you add Gson, Moshi, or Retrofit later, add their keep rules here.
