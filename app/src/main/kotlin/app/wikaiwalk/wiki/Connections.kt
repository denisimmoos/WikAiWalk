package app.wikaiwalk.wiki

import java.io.IOException
import java.util.concurrent.CancellationException

/**
 * Android's connections answer some strange addresses, redirects and headers with other errors than an
 * [IOException]. For this app they all mean the same: there is no answer.
 */
inline fun <T> connecting(ask: () -> T): T = try {
    ask()
} catch (e: CancellationException) {
    throw e
} catch (e: RuntimeException) {
    throw IOException("The connection failed", e)
}
