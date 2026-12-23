package app.wikaiwalk.core.wiki

import java.io.IOException

/** Gives the prepared answers in order and remembers what was asked. Null means no connection. */
class FakeHttpClient(vararg answers: HttpAnswer?) : HttpClient {
    private val answers = ArrayDeque(answers.toList())
    val requests = mutableListOf<String>()
    val headers = mutableListOf<Map<String, String>>()

    fun add(answer: HttpAnswer?) {
        answers.addLast(answer)
    }

    override suspend fun get(url: String, headers: Map<String, String>): HttpAnswer {
        requests += url
        this.headers += headers
        check(answers.isNotEmpty()) { "Unexpected request $url" }
        return answers.removeFirst() ?: throw IOException("No connection")
    }

    companion object {
        /** A real answer of Wikipedia from `resources/wikipedia`. */
        fun saved(name: String): HttpAnswer {
            val file = "/wikipedia/$name.json"
            val stream = requireNotNull(FakeHttpClient::class.java.getResourceAsStream(file)) { "No answer $file" }
            return HttpAnswer(200, stream.bufferedReader().readText())
        }
    }
}
