package app.wikaiwalk.core.ai

/** What helps the user to choose. */
enum class ModelNote { Usual, Strongest, Balanced, Cheapest, Newest }

/** One of the models of a service. [id] is what the service calls it. */
data class AiModel(
    val id: String,
    val title: String,
    val price: Price,
    /** Null for one that the user has typed. */
    val note: ModelNote? = null,
    /** Google gives some models only to those who pay. */
    val needsBilling: Boolean = false,
)

/** The models to choose from, the usual one first. Names and prices from the pages of the services, December 2026. */
object AiModels {
    private val claude = listOf(
        AiModel("claude-opus-5-6", "Claude Opus 5.6", Price(4, 20), ModelNote.Usual),
        AiModel("claude-fable-5-2", "Claude Fable 5.2", Price(8, 40), ModelNote.Strongest),
        AiModel("claude-sonnet-5-6", "Claude Sonnet 5.6", Price(2, 10), ModelNote.Balanced),
        AiModel("claude-haiku-5-5", "Claude Haiku 5.5", Price(10, 50, parts = 100), ModelNote.Cheapest),
    )
    private val chatGpt = listOf(
        AiModel("gpt-6.2-sol", "GPT-6.2 Sol", Price(2, 10), ModelNote.Usual),
        AiModel("gpt-6.3-astra", "GPT-6.3 Astra", Price(8, 40), ModelNote.Strongest),
        AiModel("gpt-6.1-terra", "GPT-6.1 Terra", Price(1, 5), ModelNote.Balanced),
        AiModel("gpt-6-luna", "GPT-6 Luna", Price(10, 50, parts = 100), ModelNote.Cheapest),
    )

    /** Until the end of 2026, Google charges half for 3.8 Flash. The app counts the price after that. */
    private val gemini = listOf(
        AiModel("gemini-3.8-flash", "Gemini 3.8 Flash", Price(150, 750, parts = 100), ModelNote.Usual),
        AiModel("gemini-4-carbon", "Gemini 4 Carbon", Price(4, 20), ModelNote.Strongest, needsBilling = true),
        AiModel("gemini-helium", "Gemini Helium", Price(150, 750, parts = 100), ModelNote.Newest),
        AiModel("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", Price(30, 250, parts = 100), ModelNote.Cheapest),
    )

    /** The prices of the busy hours. In the others they are half. */
    private val deepSeek = listOf(
        AiModel("deepseek-flash", "DeepSeek Flash", Price(30, 120, parts = 100), ModelNote.Usual),
        AiModel("deepseek-v4-pro", "DeepSeek V4 Pro", Price(132, 396, parts = 100), ModelNote.Strongest),
    )

    /** Empty where there is nothing to choose, or where the user types the only one. */
    fun of(service: AiService): List<AiModel> = when (service) {
        AiService.Claude -> claude
        AiService.ChatGpt -> chatGpt
        AiService.Gemini -> gemini
        AiService.DeepSeek -> deepSeek
        AiService.Own, AiService.GoogleVoice, AiService.Geoapify, AiService.Tavily -> emptyList()
    }

    fun usual(service: AiService): AiModel = of(service).first()

    /**
     * The one the user has [chosen], or the usual one. Nobody knows the price of a typed one, so it counts
     * like the dearest of the list, and the budget is rather reached too early than too late.
     */
    fun find(service: AiService, chosen: String?): AiModel {
        val models = of(service)
        if (chosen.isNullOrBlank()) return models.first()
        return models.firstOrNull { it.id == chosen } ?: AiModel(chosen, chosen, models.maxBy { it.price.of(Usage(1000, 1000)) }.price)
    }
}
