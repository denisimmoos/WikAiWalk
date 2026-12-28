package app.wikaiwalk.ai

import app.wikaiwalk.core.ai.AiService

/** Where the steps to a key stand. On this branch, a correction shows at once, without a new version of the app. */
fun guideOf(service: AiService): String {
    val name = when (service) {
        AiService.Claude -> "claude"
        AiService.ChatGpt -> "chatgpt"
        AiService.Gemini -> "gemini"
        AiService.DeepSeek -> "deepseek"
        AiService.GoogleVoice -> "google-voice"
        AiService.Geoapify -> "geoapify"
        AiService.Tavily -> "tavily"
        AiService.OpenWeather -> "openweather"
    }
    return "https://github.com/denisimmoos/WikAiWalk/blob/development/docs/guides/$name-key.md"
}
