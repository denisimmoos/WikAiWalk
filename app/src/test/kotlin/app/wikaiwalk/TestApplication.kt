package app.wikaiwalk

import app.wikaiwalk.core.ai.FakeNetworkSource
import app.wikaiwalk.core.ai.FakeStoryModel
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.map.FakeFileSource
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.FakeCountrySource
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.voice.SilentVoice

/** The real app, but without internet and voice and with an empty memory. */
class TestApplication : WikAiWalkApplication() {
    override val http = FakeHttpClient()
    override val files = FakeFileSource()
    override val phoneVoice = SilentVoice()
    override val store = MemoryTextStore()
    override val keySource = MemoryKeySource()
    override val storyModel = FakeStoryModel()
    public override val quickModel = FakeStoryModel()
    override val network = FakeNetworkSource()
    override val country = FakeCountrySource()
    override fun phoneLanguage() = "en"
}
