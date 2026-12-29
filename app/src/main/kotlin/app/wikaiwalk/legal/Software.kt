package app.wikaiwalk.legal

import android.content.Context
import java.io.IOException

/** [file] is the text of the licence in the app, or null when it only stands on the internet. */
enum class Licence(val title: String, val file: String?) {
    Apache("Apache License 2.0", "LICENSE"),
    Bsd("BSD 2-Clause License", "maplibre.txt"),
    Font("SIL Open Font License 1.1", "OFL.txt"),
    PublicDomain("Public domain", null),
    Google("Google’s own terms, not open source", null),
}

/** What the app is made of. [groups] are the beginnings of the names under which the build knows its libraries. */
enum class Software(val title: String, val licence: Licence, val site: String, vararg val groups: String) {
    AndroidX("AndroidX, Compose and Media3", Licence.Apache, "https://github.com/androidx/androidx", "androidx."),
    Kotlin("Kotlin with coroutines and serialization", Licence.Apache, "https://github.com/JetBrains/kotlin", "org.jetbrains"),
    MapLibre("MapLibre Native, draws the map", Licence.Bsd, "https://github.com/maplibre/maplibre-native", "org.maplibre.gl"),
    MlKit(
        "Google ML Kit and Play services, translate and read the map", Licence.Google, "https://developers.google.com/ml-kit/terms",
        "com.google.mlkit", "com.google.android.gms", "com.google.android.odml", "com.google.android.datatransport", "com.google.firebase",
    ),
    OkHttp("OkHttp and Okio", Licence.Apache, "https://github.com/square/okhttp", "com.squareup."),
    Guava("Guava", Licence.Apache, "https://github.com/google/guava", "com.google.guava"),
    Gson("Gson", Licence.Apache, "https://github.com/google/gson", "com.google.code.gson"),
    Timber("Timber", Licence.Apache, "https://github.com/JakeWharton/timber", "com.jakewharton.timber"),
    JSpecify("JSpecify", Licence.Apache, "https://github.com/jspecify/jspecify", "org.jspecify"),
    Inject("javax.inject", Licence.Apache, "https://github.com/javax-inject/javax-inject", "javax.inject"),
    ErrorProne("Error Prone annotations", Licence.Apache, "https://github.com/google/error-prone", "com.google.errorprone"),
    J2ObjC("J2ObjC annotations", Licence.Apache, "https://github.com/google/j2objc", "com.google.j2objc"),
    Figtree("Figtree, the font", Licence.Font, "https://github.com/erikdkennedy/figtree"),
    Outfit("Outfit, the letters of the logo", Licence.Font, "https://github.com/Outfitio/Outfit-Fonts"),
    NaturalEarth("Natural Earth, the borders of the countries", Licence.PublicDomain, "https://www.naturalearthdata.com"),
}

/** The build puts the texts there, and a list of the libraries that are really in the app. */
const val LICENCE_FOLDER = "licences"
const val LIBRARY_LIST = "$LICENCE_FOLDER/libraries.txt"

fun Context.licenceText(file: String): String = try {
    assets.open("$LICENCE_FOLDER/$file").bufferedReader().use { it.readText() }
} catch (_: IOException) {
    "" // Only when the app was put together wrongly. A test looks for that.
}
