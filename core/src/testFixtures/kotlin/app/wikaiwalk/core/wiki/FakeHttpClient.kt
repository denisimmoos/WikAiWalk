package app.wikaiwalk.core.wiki

import java.io.IOException

/** Gives the prepared answers in order and remembers what was asked. Null means no connection. */
class FakeHttpClient(vararg answers: HttpAnswer?) : HttpClient {
    private val answers = ArrayDeque(answers.toList())
    val requests = mutableListOf<String>()
    val bodies = mutableListOf<String>()
    val headers = mutableListOf<Map<String, String>>()

    /** Answers when nothing is prepared. Without it, such a request is a mistake of the test. */
    var otherwise: ((url: String) -> HttpAnswer?)? = null

    fun add(answer: HttpAnswer?) {
        answers.addLast(answer)
    }

    fun addFirst(answer: HttpAnswer?) {
        answers.addFirst(answer)
    }

    override suspend fun get(url: String, headers: Map<String, String>): HttpAnswer {
        requests += url
        this.headers += headers
        val answer = if (answers.isEmpty()) checkNotNull(otherwise) { "Unexpected request $url" }(url) else answers.removeFirst()
        return answer ?: throw IOException("No connection")
    }

    /** A line [BREAK] in the prepared answer stands for a lost connection. */
    override suspend fun post(
        url: String,
        headers: Map<String, String>,
        body: String,
        onLine: suspend (String) -> Unit,
    ): HttpAnswer {
        bodies += body
        val answer = get(url, headers)
        if (answer.status != 200) return answer
        for (line in answer.body.lines()) if (line == BREAK) throw IOException("Connection lost") else onLine(line)
        return answer.copy(body = "")
    }

    companion object {
        const val BREAK = "<connection lost>"

        /** The real answer about author and licence, to which the address of the image is added. */
        fun licence(imageUrl: String): HttpAnswer = saved("licence-kursaal-en").let {
            it.copy(body = it.body.replaceFirst("\"extmetadata\"", "\"thumburl\":\"$imageUrl\",\"extmetadata\""))
        }

        /** A real answer of Wikipedia from `resources/wikipedia`. */
        fun saved(name: String): HttpAnswer {
            val file = "/wikipedia/$name.json"
            val stream = requireNotNull(FakeHttpClient::class.java.getResourceAsStream(file)) { "No answer $file" }
            return HttpAnswer(200, stream.bufferedReader().readText())
        }
    }
}
