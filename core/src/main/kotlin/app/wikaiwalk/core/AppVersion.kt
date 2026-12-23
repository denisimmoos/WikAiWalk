package app.wikaiwalk.core

/** The version of the installed app, so a problem report can name the exact build. */
data class AppVersion(val name: String, val code: Int) {
    val label: String
        get() = "$name ($code)"
}
