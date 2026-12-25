# R8 only removes what the app never uses. Names stay, so that reports of crashes can be read.
-dontobfuscate
-dontoptimize

# Parts of Android that only some phones have. The library looks for them first.
-dontwarn androidx.window.extensions.**
-dontwarn androidx.window.sidecar.**

# Google's ML Kit finds its own parts by name while the app runs. Without this the translator
# and the reading of names on the map don't start.
-keep class * implements com.google.firebase.components.ComponentRegistrar { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }

# The app's own code stays whole. Only the libraries are made smaller.
-keep class app.wikaiwalk.** { *; }
