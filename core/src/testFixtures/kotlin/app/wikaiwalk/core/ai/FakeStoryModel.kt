package app.wikaiwalk.core.ai

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow

/** Writes what the test says, one answer for each request. */
class FakeStoryModel(override val name: String = "fake") : StoryModel {
    override val service = AiService.Claude
    override val price = Price(4, 20)
    val prompts = mutableListOf<Prompt>()
    val keys = mutableListOf<ApiKey>()
    var refused: AiProblem? = null

    /** The lines of the guide for a profile. Unless a test wants them, the guide gets none and uses the usual ones. */
    val guidePrompts = mutableListOf<Prompt>()
    var refusesGuideLines = false
    private val answers = ArrayDeque<suspend FlowCollector<AiPiece>.() -> Unit>()

    /** What it writes when a test has prepared nothing. Without it, such a request is a mistake of the test. */
    var otherwise: ((Prompt) -> String?)? = null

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
        if (refusesGuideLines && prompt.material.startsWith("The moments:")) {
            guidePrompts += prompt
            throw AiException(AiProblem.Refused)
        }
        prompts += prompt
        keys += key
        if (answers.isEmpty()) otherwise?.invoke(prompt)?.let {
            emit(AiPiece.Text(it))
            return@flow emit(AiPiece.Done(Usage(1000, 500)))
        }
        check(answers.isNotEmpty()) { "Unexpected request" }
        answers.removeFirst()(this)
    }
}
