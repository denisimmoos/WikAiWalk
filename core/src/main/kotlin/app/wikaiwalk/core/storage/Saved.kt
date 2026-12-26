package app.wikaiwalk.core.storage

import kotlinx.serialization.json.Json

/** For answers of services and for saved files: neither a new field nor a missing value may make them unreadable. */
internal val tolerantJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

/** What was saved as [name], or null when there is nothing. A broken file counts as nothing, so it must be possible to do without it. */
internal inline fun <reified T> TextStore.saved(name: String): T? = try {
    read(name)?.let { tolerantJson.decodeFromString<T>(it) }
} catch (_: IllegalArgumentException) {
    null
}
