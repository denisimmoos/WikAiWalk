package app.wikaiwalk

import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.settings.Settings
import app.wikaiwalk.core.wiki.FakeHttpClient

/** The real app, but without internet and with an empty memory. */
class TestApplication : WikAiWalkApplication() {
    override val http = FakeHttpClient()
    override val store = MemoryTextStore()
    override fun settings() = Settings()
}
