# R8 removes what the app never uses, and shortens the rest. Names stay, so that reports of crashes can be read.
# Without them the APK would only be 50 KB smaller.
-dontobfuscate

# Parts of Android that only some phones have. The library looks for them first.
-dontwarn androidx.window.extensions.**
-dontwarn androidx.window.sidecar.**

# Google's ML Kit finds its own parts by name while the app runs. Without this the translator
# and the reading of names on the map don't start.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

# The part of the translator in C++ is called from here.
-keep class com.google.mlkit.nl.translate.internal.** { *; }
