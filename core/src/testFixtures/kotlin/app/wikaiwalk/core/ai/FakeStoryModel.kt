package app.wikaiwalk.core.ai

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow

/** Writes what the test says, one answer for each request. */
class FakeStoryModel : StoryModel {
    override val service = AiService.Claude
    override val name = "fake"
    override val price = Price(4, 20)
    val prompts = mutableListOf<Prompt>()
    val keys = mutableListOf<ApiKey>()
    var refused: AiProblem? = null
    private val answers = ArrayDeque<suspend FlowCollector<AiPiece>.() -> Unit>()

    override fun refusal() = refused

    fun answer(what: suspend FlowCollector<AiPiece>.() -> Unit) = answers.addLast(what)

    fun answer(vararg texts: String) = answer {
        for (text in texts) emit(AiPiece.Text(text))
        emit(AiPiece.Done(Usage(1000, 500)))
    }

    fun fail(problem: AiProblem, vararg before: String) = answer {
        for (text in before) emit(AiPiece.Text(text))
        throw AiException(problem)
    }

    override fun write(prompt: Prompt, key: ApiKey): Flow<AiPiece> = flow {
        prompts += prompt
        keys += key
        check(answers.isNotEmpty()) { "Unexpected request" }
        answers.removeFirst()(this)
    }
}
