package com.music.bitchord.beta

/** One blank to fill: a sentence from the episode's notes with a word taken out. */
class Question(val text: String, val options: List<String>, val answer: String)

/**
 * A short quiz made on the phone from an episode's own notes. It can only ask
 * about what those notes say, so a show with thin notes gets no quiz.
 */
object Quiz {
    private val common = setOf(
        "episode", "podcast", "because", "through", "between", "without", "should", "really", "people", "listen",
        "subscribe", "follow", "sponsor", "sponsored", "website", "another", "during", "before", "discuss", "discusses",
        "today", "about", "their", "there", "these", "those", "which", "where", "would", "could", "other",
    )

    fun from(notes: String, count: Int = 5): List<Question> {
        val text = notes.replace(Regex("<[^>]+>"), " ").replace("&amp;", "&").replace(Regex("&#?\\w+;"), " ")
        val sentences = text.split(Regex("(?<=[.!?])\\s+|\\n+"))
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { s -> s.length in 40..220 && s.split(' ').size >= 8 && !s.contains("http") && !s.contains('@') }
            .distinct()
        val word = Regex("[\\p{L}][\\p{L}'-]{4,}")
        val picked = sentences.mapNotNull { s ->
            word.findAll(s).map { it.value }.filter { it.lowercase() !in common }.maxByOrNull { it.length }?.let { s to it }
        }.distinctBy { it.second.lowercase() }
        if (picked.size < 4) return emptyList()
        val words = picked.map { it.second }
        return picked.shuffled().take(count).map { (sentence, answer) ->
            val wrong = words.filter { !it.equals(answer, true) }.shuffled().take(3)
            Question(sentence.replace(answer, "_____"), (wrong + answer).shuffled(), answer)
        }
    }
}
