package app.wikaiwalk.wiki

import android.content.Context
import android.telephony.TelephonyManager
import app.wikaiwalk.core.wiki.CountrySource
import java.util.Locale

/** The country of the mobile network, also abroad. Without a network, that of the phone's settings. No permission is needed. */
class AndroidCountrySource(private val context: Context) : CountrySource {
    override fun country(): String? {
        val network = context.getSystemService(TelephonyManager::class.java)?.networkCountryIso
        return listOf(network, Locale.getDefault().country).firstOrNull { !it.isNullOrBlank() }?.uppercase(Locale.ROOT)
    }
}
