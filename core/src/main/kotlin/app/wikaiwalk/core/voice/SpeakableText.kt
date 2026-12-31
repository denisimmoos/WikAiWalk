package app.wikaiwalk.core.voice

/** Turns the plain text of an article into something that sounds right when read aloud. */
object SpeakableText {
    /** The whole article without its headings and without the lists at its end. */
    fun article(extract: String): List<String> =
        clean(sections(extract).withoutClosing().asSequence().flatMap { it.lines })

    /** One of the article, with the text right below its [heading]. The beginning has none, and level 0. */
    private class Section(val heading: String?, val level: Int, val lines: MutableList<String> = mutableListOf()) {
        val isEmpty get() = lines.all { it.isBlank() }

        /** Books and links, in any language. */
        val hasBooks get() = !isEmpty && lines.filter { it.isNotBlank() }.let { all -> all.count(BOOK_OR_LINK::containsMatchIn) * 2 >= all.size }

        /** Whole sentences are content. */
        val isList get() = lines.none { it.trimEnd().length > LONGEST_ENTRY && !BOOK_OR_LINK.containsMatchIn(it) }
    }

    private fun sections(extract: String): List<Section> {
        val sections = mutableListOf(Section(null, 0))
        for (line in extract.lineSequence()) {
            val heading = headingText(line)
            if (heading == null) sections.last().lines += line else sections += Section(heading.lowercase(), line.trim().takeWhile { it == '=' }.length)
        }
        return sections
    }

    private fun List<Section>.withoutClosing(): List<Section> {
        fun isParent(index: Int) = this[index].isEmpty && (getOrNull(index + 1)?.level ?: 0) > this[index].level
        val known = indices.firstOrNull { index ->
            this[index].run { heading in CLOSING_SECTIONS || heading in OFTEN_CLOSING_SECTIONS && level <= 2 && isList && !isParent(index) }
        } ?: -1
        val kept = if (known < 0) this else take(known)
        // For the languages that nobody has listed: what follows the first empty section or list of books at the end.
        // Wikipedia leaves out the footnotes, so their section is empty. A list before it may be a real one.
        fun isEnd(index: Int) = this[index].run { level > 0 && (hasBooks || isEmpty && !isParent(index)) }
        var end = kept.size
        for (index in kept.indices.reversed()) {
            if (isEnd(index)) end = index else if (!kept[index].isEmpty && !kept[index].isShortList) break
        }
        return kept.take(end)
    }

    private val Section.isShortList get() = level > 0 && lines.none { it.isNotBlank() && (it.length > LONGEST_ENTRY || it.trimEnd().last() in ".!?。") }

    /**
     * Splits [paragraphs] into parts for the voice. The first one is short, so that the voice
     * starts soon. A part never ends inside a sentence, unless that sentence is longer than [maxLength].
     */
    fun parts(paragraphs: List<String>, maxLength: Int = 500, firstLength: Int = 200): List<String> {
        val parts = mutableListOf<String>()
        for (paragraph in paragraphs) {
            var part = ""
            for (piece in sentences(paragraph).flatMap { cutToLength(it, maxLength) }) {
                val limit = if (parts.isEmpty()) minOf(firstLength, maxLength) else maxLength
                if (part.isNotEmpty() && part.length + 1 + piece.length > limit) {
                    parts += part
                    part = piece
                } else {
                    part = if (part.isEmpty()) piece else "$part $piece"
                }
            }
            if (part.isNotEmpty()) parts += part
        }
        return parts
    }

    private fun clean(lines: Sequence<String>): List<String> =
        lines.map(::cleanLine).filter { line -> line.any { it.isLetter() } }.toList()

    private fun cleanLine(line: String): String {
        var text = line.replace(FOOTNOTE, "").replace(LEFTOVER_COORDINATES, "")
        // From the inside out, because brackets can hold brackets.
        while (true) {
            val shorter = BRACKETS.replace(text) { if (isForReadingOnly(it.groupValues[1])) "" else "\u0001${it.groupValues[1]}\u0002" }
            if (shorter == text) break
            text = shorter
        }
        return text.replace('\u0001', '(').replace('\u0002', ')')
            .replace(SPACES, " ")
            .replace(SPACE_BEFORE_SIGN, "$1")
            .trim()
    }

    /** Pronunciations, other languages ("Basque: ...") and empty leftovers help the eye, not the ear. */
    private fun isForReadingOnly(inside: String): Boolean =
        inside.none { it.isLetterOrDigit() } || OTHER_LANGUAGE.containsMatchIn(inside) || inside.any { it in PHONETIC_SIGNS }

    private fun headingText(line: String): String? = HEADING.matchEntire(line.trim())?.groupValues?.get(1)

    /**
     * Divides a [part] of which this much was spoken, from 0 to 1. The sentence that was cut belongs to what is left.
     * It is a guess from the number of letters, so it rather repeats a sentence than leaves one out.
     */
    internal fun heard(part: String, progress: Float): Pair<String, String> {
        val sentences = sentences(part)
        val letters = sentences.sumOf { it.length } * (progress - GUESS_ERROR)
        var end = 0
        val heard = sentences.dropLast(1).takeWhile {
            end += it.length
            end <= letters
        }
        return heard.joinToString(" ") to sentences.drop(heard.size).joinToString(" ")
    }

    internal fun sentences(paragraph: String): List<String> {
        val sentences = mutableListOf<String>()
        var start = 0
        for (end in SENTENCE_END.findAll(paragraph)) {
            val word = paragraph.substring(start, end.range.first).takeLastWhile { !it.isWhitespace() }.trimStart('(')
            // "St. Sebastian", "J. S. Bach", "am 3. Mai": the full stop belongs to a short word or a number.
            val isAbbreviation = paragraph[end.range.first] == '.' &&
                (word.length <= 3 && word.any { it.isLetter() } && !isWholeWord(word, paragraph.substring(end.range.last + 1)) || '.' in word || word.isNotEmpty() && word.all { it.isDigit() } && word.length <= 2)
            if (isAbbreviation) continue
            sentences += paragraph.substring(start, end.range.last + 1).trim()
            start = end.range.last + 1
        }
        sentences += paragraph.substring(start).trim()
        return sentences.filter { it.isNotEmpty() }
    }

    /** "She likes it. The ..." is a sentence, "ca. Dreißig", "St. Sebastian" and "vol. two" are not. */
    private fun isWholeWord(word: String, rest: String) =
        word.length > 1 && word.all { it.isLowerCase() && it < LAST_LATIN } && word.any { it !in CONSONANTS } && word !in SHORT_FORMS &&
            rest.trimStart().trimStart('"', '“', '„', '«', '(').firstOrNull()?.isUpperCase() == true

    private fun cutToLength(sentence: String, maxLength: Int): List<String> {
        val pieces = mutableListOf<String>()
        var rest = sentence
        while (rest.length > maxLength) {
            val cut = rest.lastIndexOf(' ', maxLength).takeIf { it > 0 } ?: maxLength
            pieces += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        return if (rest.isEmpty()) pieces else pieces + rest
    }

    private val HEADING = Regex("=+\\s*(.*?)\\s*=+")
    private val FOOTNOTE = Regex("\\[\\d+]")

    // Seen in German articles: "14 Einwohner !547.5901605513.6569185".
    private val LEFTOVER_COORDINATES = Regex("\\s*!\\d[\\d.]{9,}")
    private val BRACKETS = Regex("\\(([^()]*)\\)")
    private val OTHER_LANGUAGE = Regex("^\\s*[\\p{L} -]{3,30}:\\s")
    private const val PHONETIC_SIGNS = "ˈˌːəɐɑɒæɔɛɜɪʊʌʃʒθðŋɡʁɹɾʔⓘ"
    private val SPACES = Regex("[\\s\u00a0]+")
    private val SPACE_BEFORE_SIGN = Regex(" ([,.;:!?])")
    private val SENTENCE_END = Regex("[.!?…。！？]+[\"”»)]?(?=\\s)|[。！？]")
    private const val CONSONANTS = "bcdfghjklmnpqrstvwxzß"
    private const val LAST_LATIN = '\u0250'

    /** With a vowel, so they look like words. */
    private val SHORT_FORMS = setOf("ca", "no", "nos", "al", "ed", "eds", "vol", "av", "ave", "rev", "gen", "est", "inc", "op", "abb", "art", "aug", "jan", "ev", "ehm", "geb", "etc", "ing", "fig", "sec", "pag", "ver", "núm")
    private val CLOSING_SECTIONS = setOf(
        "see also", "references", "notes", "footnotes", "sources", "citations", "bibliography", "further reading",
        "external links", "gallery",
        "siehe auch", "literatur", "weblinks", "einzelnachweise", "anmerkungen", "quellen", "galerie", "belege",
        "voir aussi", "notes et références", "bibliographie", "liens externes", "références",
        "véase también", "referencias", "bibliografía", "enlaces externos", "notas",
        "voci correlate", "note", "bibliografia", "altri progetti", "collegamenti esterni",
        // Most of these come from the tools of the Wikipedias themselves: noreferences.py of Pywikibot.
        "وصلات خارجية", "انظر أيضا", "ملاحظات", "مراجع", "المراجع", "مراجع ومصادر", "مصادر ومراجع", "المراجع والمصادر", "المصادر والمراجع",
        "зноскі", "гл. таксама",
        "вижте също", "външни препратки", "бележки",
        "bibliografia", "bibliografia complementària", "vegeu també", "enllaços externs", "referències",
        "خوێندنەوەی زیاتر", "بەستەرە دەرەکییەکان", "ئەمانەش ببینە", "تێبینییەکان", "سەرچاوەکان",
        "externí odkazy", "poznámky", "reference", "související články",
        "eksterne links", "noter", "se også", "referencer", "eksterne henvisninger", "kilder og henvisninger", "fodnoter",
        "nožki",
        "δείτε επίσης", "παραπομπές", "εξωτερικοί σύνδεσμοι", "βιβλιογραφία", "σημειώσεις",
        "eksteraj ligiloj", "ekstera ligilo", "eksteraj ligoj", "ekstera ligo", "referencoj",
        "vaata ka", "viited", "välislingid",
        "ikus, gainera", "kanpo estekak", "erreferentziak", "oharrak",
        "پیوند به بیرون", "پانویس", "جستارهای وابسته",
        "aiheesta muualla", "ulkoiset linkit", "viitteet", "katso myös",
        "véxase tamén", "ligazóns externas", "outros artigos", "bibliografía", "notas",
        "ראו גם", "לקריאה נוספת", "קישורים חיצוניים", "הערות שוליים",
        "vidi još", "vanjske poveznice", "vanjski linkovi", "vidi također", "bilješke",
        "nóžki",
        "külső hivatkozások", "lásd még", "források és jegyzetek", "jegyzetek", "hivatkozások", "megjegyzések", "további információk",
        "kapcsolódó szócikkek",
        "lihat pula", "lihat juga", "referensi", "pranala luar", "rujukan", "catatan kaki",
        "tilvísanir", "tengt efni", "tenglar", "ytri tenglar",
        "関連項目", "参考文献", "外部リンク", "脚注", "脚注欄", "脚注・出典", "出典", "注釈", "註", "関連文献",
        "외부 링크", "외부링크", "바깥 고리", "바깥고리", "바깥 링크", "바깥링크", "외부 고리", "외부고리", "주석", "각주", "주석 및 참고 자료", "주석 및 참고자료", "주석 및 참고 출처", "같이 보기", "참고 문헌",
        "참고문헌",
        "nuorodos", "šaltiniai", "taip pat skaitykite", "išnašos",
        "skatīt arī", "atsauces", "ārējās saites",
        "наводи", "надворешни врски", "белешки",
        "pautan luar",
        "zie ook", "externe verwijzingen", "externe verwijzing", "voetnoten", "voetnoot", "referenties", "bronvermelding", "externe links",
        "externe link", "bronnen, noten en/of referenties",
        "referanser", "eksterne lenker", "eksterne lenkjer", "sjå også", "fotnoter",
        "zobacz też", "linki zewnętrzne", "przypisy",
        "ligações externas", "veja também", "ver também", "referências", "leitura adicional", "galeria",
        "vezi și", "legături externe", "referințe", "bibliografie", "note", "lectură suplimentară",
        "примечания", "сноски", "см. также",
        "spoljašnje veze", "vanjske veze",
        "pozri aj", "referencie", "iné projekty", "externé odkazy", "referencie a bibliografia",
        "glej tudi", "sklici", "zunanje povezave", "opombe",
        "shih edhe", "referime", "referimet", "lidhje të jashtme",
        "даље читање", "спољашње везе", "види још", "напомене", "референце",
        "se även", "referenser", "externa länkar", "vidare läsning",
        "przipisy", "připisy",
        "อ่านเพิ่มเติม", "แหล่งข้อมูลอื่น", "ดูเพิ่ม", "หมายเหตุ", "อ้างอิง", "เชิงอรรถ",
        "ayrıca bakınız", "kaynakça", "dış bağlantılar", "notlar",
        "зовнішні посилання", "примітки", "виноски", "див. також",
        "مزید دیکھیے", "حوالہ جات", "بیرونی روابط", "حوالہ",
        "xem thêm", "tham khảo", "liên kết ngoài", "chú thích", "ghi chú",
        "外部链接", "外部連结", "外部連結", "外部连接", "參考資料", "参考资料", "參考文獻", "資料來源", "资料来源", "参见", "參見", "参看", "參看", "相关条目", "相關條目", "注释", "註釋",
    )

    /** These can also be the title of a real section, for example about the writers of a town or its springs. */
    private val OFTEN_CLOSING_SECTIONS = setOf(
        "مصادر", "المصادر", "крыніцы", "спасылкі", "літаратура", "източници", "enllaços", "odkazy", "literatura", "kilder", "πηγές", "kirjandus",
        "منابع", "منبع", "kirjallisuutta", "lähteet", "izvori", "povezano", "források", "irodalom", "heimildir", "literatūra", "поврзано",
        "literatuur", "noten", "bronnen", "kjelder", "źródła", "uwagi", "linki", "литература", "ссылки", "источники", "zdroj", "literatúra", "viri",
        "burimet", "извори", "källor", "література", "посилання", "джерела",
    )
    private val BOOK_OR_LINK = Regex(
        "ISBN|ISSN|OCLC|\\bdoi\\b|//|www\\.|Wikimedia|Commons:|Wikivoyage|" +
            // Pages: "pp. 12", "S. 12", "с. 12" and "350 с.", but not "in the 1990s."
            "(?<!\\p{L})(pp?|s|с|str|стр)\\. ?\\d|\\d[ \u00A0](pp?|s|с|str|стр)\\.(?!\\p{L})",
        RegexOption.IGNORE_CASE,
    )
    private const val LONGEST_ENTRY = 120
    private const val GUESS_ERROR = 0.05f
}
