package app.wikaiwalk.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.wikaiwalk.core.ai.NetworkSource

class AndroidNetworkSource(private val context: Context) : NetworkSource {
    override fun isMobileData(): Boolean = capabilities()?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true

    override fun isConnected(): Boolean = capabilities()?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    private fun capabilities(): NetworkCapabilities? {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        return manager.getNetworkCapabilities(manager.activeNetwork)
    }
}
