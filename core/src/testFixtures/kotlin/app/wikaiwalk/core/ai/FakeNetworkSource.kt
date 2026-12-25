package app.wikaiwalk.core.ai

class FakeNetworkSource(var isMobile: Boolean = false, var isOn: Boolean = true) : NetworkSource {
    override fun isMobileData() = isMobile

    override fun isConnected() = isOn
}
