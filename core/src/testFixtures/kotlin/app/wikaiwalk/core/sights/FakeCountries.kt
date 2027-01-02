package app.wikaiwalk.core.sights

import app.wikaiwalk.core.ai.Prompt
import app.wikaiwalk.core.wiki.HttpAnswer

/** Made up in the format of the real sites, and what an AI could write from them. */
object FakeCountries {
    /** Null for every other address. */
    fun site(url: String): HttpAnswer? = when {
        "wikivoyage.org" in url -> HttpAnswer(200, WIKIVOYAGE)
        "gov.uk/api/content" in url -> HttpAnswer(200, ADVICE)
        else -> null
    }

    const val WIKIVOYAGE = """{"query":{"pages":[{"pageid":1,"title":"Sample","fullurl":"https://en.wikivoyage.org/wiki/Sample","revisions":[{"slots":{"main":{"content":""" +
        """"{{pagebanner|x.jpg}}\n{{quickbar\n| currency=Sample crown (SCR)\n| electricity=230V (type F)\n}}\nIntro.\n\n==Understand==\nLong story.\n===History===\nOld kings.\n===Holidays===\n* '''1 August''': National Day\n\n==See==\nA castle.\n\n==Respect==\n[[File:Hat.jpg|thumb|A hat]]Take off your hat.<!-- note -->\n===Dress===\nCover your knees.\n\n==Go next==\nAway."}}}]}]}}"""

    const val ADVICE = """{"details":{"parts":[{"slug":"warnings","body":"<p>Nothing</p>"},{"slug":"safety-and-security","body":""" +
        """"<h2 id=\"crime\">Crime</h2><p>Thieves.</p><h2 id=\"laws\">Laws and cultural differences </h2><h3>Alcohol</h3><p>It is illegal to drink in the street &amp; in parks.</p><h2>Transport</h2><h3>Road travel</h3><p>They drive on the left.</p><h3>Trains</h3><p>Late.</p>"}]}}"""

    /** In the language of the [prompt], as far as the tests need it. The greeting is that of the region. */
    fun page(prompt: Prompt): String {
        fun speaks(language: String) = "people speak $language." in prompt.task
        val greeting = when {
            speaks("Basque") -> "Kaixo"
            speaks("Italian") -> "Buongiorno"
            speaks("French") || "about France" in prompt.task -> "Bonjour"
            else -> "Hello"
        }
        val first = if ("Türkiye" in prompt.task || "Turkey" in prompt.task) "first: In a mosque\nfirst-good: Women cover their hair with a scarf\nfirst-bad: No visit during prayers\n" else ""
        return first + when {
            "Write in German" in prompt.rules -> "good: Begrüsse die Leute mit „$greeting“\ngood: Nimm dir Zeit für das Essen\ngood: Iss spät\nbad: Am Abend laut sein\nbad: Abfall liegen lassen\nbad: Drängeln\n"
            "Write in Spanish" in prompt.rules -> "good: saludes con «$greeting»\ngood: comas tarde\ngood: tengas paciencia\nbad: hacer ruido por la noche\nbad: tirar basura\nbad: empujar\n"
            else -> "good: say “$greeting” when you enter a small shop\ngood: take your time for lunch and dinner\ngood: ask before you take a picture of somebody\nbad: be loud late at night\nbad: drop litter\nbad: start a talk about politics\n"
        } + (if ("Write in English" !in prompt.rules) "name: National Day | Nationalfeiertag\nname: Ascension Day | Auffahrt\nname: Christmas Day | Weihnachten\n" else "") +
            "meet: People shake hands. Friends kiss on both cheeks.\nwear: -\neat: Round up the bill.\ntradition: The big festival is in summer.\nlaw: -\n" +
            "event: 01-20 | Drum Day\nwater: Good to drink\nshops: Closed on Sundays\n" +
            "feed: Most mothers do it openly, some with a light cloth\nseat: Usual for small children\ntaxi: -\ntrain: -\n"
    }
}
