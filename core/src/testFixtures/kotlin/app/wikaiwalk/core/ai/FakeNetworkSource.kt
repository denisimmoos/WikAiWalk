package app.wikaiwalk.core.ai

class FakeNetworkSource(var isMobile: Boolean = false) : NetworkSource {
    override fun isMobileData() = isMobile
}
