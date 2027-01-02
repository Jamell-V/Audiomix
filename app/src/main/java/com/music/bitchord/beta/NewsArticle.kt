package com.music.bitchord.beta

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.net.URL

/** A run of bold ('b'), italic ('i') or a link ('a') inside a paragraph, as the publisher wrote it. */
data class Span(val start: Int, val end: Int, val style: Char, val url: String = "")

/** One part of a story: words ("p", "h", "li", "quote", "tweet") or a picture with its caption. */
data class Block(
    val text: String,
    val picture: String?,
    val kind: String = "p",
    val spans: List<Span> = emptyList(),
    val caption: String = "",
)

class Article(val lead: String?, val blocks: List<Block>, val writer: String = "", val caption: String = "")

/** Reads a publisher's page into blocks: their words, their styling and their pictures, without the adverts. */
internal object ArticlePage {
    private val bodies = listOf(
        "#storytext", ".text-content", ".text-block", ".td-post-content", ".entry-content", ".wysiwyg", ".article__text",
        "[itemprop=articleBody]", ".post-content", ".article-body", "article",
    )
    private val unwanted = Regex(
        "(?i)(^|[\\s_-])(ad|ads|adv|advert\\w*|adsbygoogle|banner\\w*|sponsor\\w*|promo\\w*|related|relatedposts|newsletter|subscribe|" +
            "share|sharing|sharedaddy|social|comments?|sidebar|widget|recommend\\w*|outbrain|taboola|mgid|code-block|g-single|a-single|" +
            "more-on|more-stories|author|byline)($|[\\s_-])",
    )
    private val adName = Regex("(?i)(banner|advert|sponsor|promo|[-_/]ads?[-_./]|300x250|336x280|728x90|320x50|320x100|300x600|160x600|970x250|970x90)")
    private val notPictures = listOf("logo", "icon", "avatar", "gravatar", "sprite", "pixel", "placeholder", "emoji", ".svg", ".gif")

    /** What tells one picture from another, whatever size or server it is asked from. */
    fun key(url: String): String {
        val inner = Regex("[?&]url=([^&]+)").find(url)?.groupValues?.get(1)
            ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
        val path = (inner ?: url).substringBefore('?')
        val file = path.trimEnd('/').substringAfterLast('/').replace(Regex("-\\d+x\\d+(?=\\.)"), "")
        // Some newsrooms (ABC) name a picture by a long number alone and ask for each crop of it after the "?".
        val named = file.contains('.') || (file.length >= 16 && file.any { it.isDigit() } && file.all { it.isLetterOrDigit() })
        return if (named) file else inner ?: url
    }

    private val emoji = Regex("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{2B00}-\\x{2BFF}\\x{FE0F}\\x{200D}\u2022\u25AA\u25CF]")
    private val quoted = Regex("[\u201C\"][^\u201C\u201D\"]{25,}[\u201D\"]")

    /** A story's words without the little pictures and dots some newsrooms sprinkle in. */
    fun clean(text: String) = emoji.replace(text, "")

    fun isAdvert(url: String) = adName.containsMatchIn(url.substringBefore('?'))

    fun read(html: String, base: String): List<Block> = runCatching {
        val doc = Jsoup.parse(html, base)
        val body = bodies.firstNotNullOfOrNull { sel -> doc.select(sel).maxByOrNull { it.select("p").size }?.takeIf { it.select("p").size >= 2 } }
            ?: doc.body()
        body.select("script,style,nav,footer,aside,header,form,noscript,button,svg,iframe,ins,select").remove()
        body.select("[class],[id]").toList().filter { it !== body && unwanted.containsMatchIn(it.className() + " " + it.id()) }.forEach { it.remove() }
        // Menus are boxes made almost wholly of links.
        body.select("ul,ol,div,section,menu").toList().filter { box ->
            val links = box.select("a")
            links.size >= 4 && links.sumOf { it.text().length } > box.text().length * 0.7f
        }.forEach { it.remove() }
        val tass = "tass.com" in base
        if (tass) body.select("[class*=menu],[class*=Menu],[class*=nav],[class*=Nav],[class*=header],[class*=Header],[class*=footer],[class*=Footer]")
            .toList().filter { it !== body }.forEach { it.remove() }
        val out = ArrayList<Block>()
        val seen = HashSet<String>()
        // A picture's caption goes under the picture, not into the story as a paragraph.
        val used = ArrayList<Element>()
        body.select("img").forEach { img ->
            val said = captionOf(img) ?: return@forEach
            used.add(said)
            img.attr("data-said", words(said))
        }
        used.forEach { it.remove() }
        body.select("figcaption, .wp-caption-text, .credit-caption, .caption-wrap").remove()
        body.childNodes().forEach { walk(it, base, out, seen) }
        // Advert pictures sit after the story ends: a picture there is kept only if it has a caption.
        if (tass) out.removeAll { it.picture == null && (it.kind == "li" || it.kind == "h" || "Into section" in it.text || (it.text.length < 60 && !it.text.trimEnd().endsWith('.'))) }
        val last = out.indexOfLast { it.picture == null }
        out.filterIndexed { i, b -> b.picture == null || i < last || b.caption.isNotBlank() }
    }.getOrDefault(emptyList())

    /** The line a publisher prints under this picture: in its own box, never one shared with another picture. */
    private fun captionOf(img: Element): Element? {
        for (box in img.parents().take(4)) {
            if (box.tagName() == "body" || box.select("img").map { key(it.attr("src")) }.distinct().size > 1) return null
            box.select("figcaption, .wp-caption-text, [class*=caption], [class*=Caption]")
                .firstOrNull { it !== box && it.selectFirst("img") == null && words(it).length in 3..500 }?.let { return it }
        }
        return null
    }

    private fun words(caption: Element): String = clean(caption.clone().also { it.select(".hide-caption, .toggle-caption, button").remove() }.text()).trim()

    /** The caption of the picture at the head of a page, which often sits outside the story's own box. */
    fun captionFor(html: String, base: String, picture: String): String = runCatching {
        Jsoup.parse(html, base).select("img").firstNotNullOfOrNull { img ->
            val at = listOf("data-src", "src").map { img.absUrl(it) }.firstOrNull { it.startsWith("http") }
            if (at != null && key(at) == key(picture)) captionOf(img)?.let(::words) else null
        }.orEmpty()
    }.getOrDefault("")

    /** One picture in a place: each has words between it and the next, and none shows twice. */
    fun spread(blocks: List<Block>, headed: Boolean): List<Block> {
        val out = ArrayList<Block>()
        val waiting = ArrayDeque<Block>()
        val seen = HashSet<String>()
        var since = if (headed) 0 else 2
        for (b in blocks) {
            val picture = b.picture
            if (picture != null) {
                if (!seen.add(key(picture))) continue
                if (since >= 2 && waiting.isEmpty()) { out.add(b); since = 0 } else waiting.add(b)
            } else {
                out.add(b)
                since++
                if (since >= 2 && b.kind != "h" && waiting.isNotEmpty()) { out.add(waiting.removeFirst()); since = 0 }
            }
        }
        // More pictures than the spacing allows: put them after any paragraph that has none beside it.
        var i = 1
        while (waiting.isNotEmpty() && i <= out.size) {
            if (out[i - 1].picture == null && out[i - 1].kind != "h" && out.getOrNull(i)?.picture == null) out.add(i++, waiting.removeFirst())
            i++
        }
        return out + waiting.filter { it.caption.isNotBlank() }
    }

    private fun walk(node: Node, base: String, out: ArrayList<Block>, seen: HashSet<String>) {
        val e = node as? Element ?: return
        when (e.tagName()) {
            "img" -> picture(e, base, "", out, seen)
            "figure" -> e.childNodes().forEach { walk(it, base, out, seen) }
            "picture" -> e.selectFirst("img")?.let { picture(it, base, "", out, seen) }
            "blockquote" -> {
                val tweet = e.hasClass("twitter-tweet") || e.select("a[href*=twitter.com], a[href*=//x.com]").isNotEmpty()
                val parts = if (e.select("p").isNotEmpty()) e.select("p").toList() else listOf(e)
                parts.forEach { words(it, if (tweet) "tweet" else "quote", out) }
                // Who posted it follows the words of a tweet.
                if (tweet) e.ownText().trim().takeIf { it.length > 3 }?.let { out.add(Block(it, null, "tweet")) }
            }
            "h2", "h3", "h4" -> words(e, "h", out)
            "li" -> words(e, "li", out)
            "p" -> {
                words(e, "p", out)
                e.select("img").forEach { picture(it, base, "", out, seen) }
            }
            else -> {
                e.childNodes().forEach { walk(it, base, out, seen) }
                // Some sites put a paragraph's words straight into a box.
                if (e.tagName() == "div" && e.children().all { !it.tag().isBlock } && e.ownText().length > 80) words(e, "p", out)
            }
        }
    }

    private val elsewhere = Regex("(?i)(twitter|x|facebook|instagram|youtube|youtu|tiktok|linkedin|whatsapp|t)\\.(com|be|me)$")
    private val listing = Regex("(?i)/(author|authors|tag|tags|topic|topics|category|profile|people|subscribe|newsletters?)(/|$)")

    /** The address when a link leads to another story, not to a person, a topic list or a social page. */
    private fun story(url: String): String? = runCatching {
        val u = URL(url)
        url.takeIf {
            u.protocol.startsWith("http") && u.path.length > 8 && !listing.containsMatchIn(u.path) &&
                !elsewhere.containsMatchIn(u.host.removePrefix("www.")) && !u.path.matches(Regex("(?i).*\\.(jpe?g|png|webp|gif|mp4)$"))
        }
    }.getOrNull()

    private val junk = listOf("subscribe", "sign up", "newsletter", "cookie", "all rights reserved", "hide caption", "toggle caption", "follow us", "appeared first on", "you can share this story", "advertisement")

    private fun words(e: Element, kind: String, out: ArrayList<Block>) {
        val text = StringBuilder()
        val spans = ArrayList<Span>()
        fun add(node: Node) {
            when (node) {
                is TextNode -> {
                    var t = clean(node.wholeText).replace(Regex("\\s+"), " ")
                    if (text.isEmpty() || text.last() == ' ') t = t.trimStart()
                    text.append(t)
                }
                is Element -> {
                    if (node.tagName() == "br") { if (text.isNotEmpty() && text.last() != ' ') text.append(' '); return }
                    val from = text.length
                    node.childNodes().forEach { add(it) }
                    val css = node.attr("style").replace(" ", "").lowercase()
                    if (text.length > from) {
                        if (node.tagName() in listOf("em", "i", "cite", "q") || "font-style:italic" in css) spans.add(Span(from, text.length, 'i'))
                        if (node.tagName() == "a") story(node.absUrl("href"))?.let { spans.add(Span(from, text.length, 'a', it)) }
                        if (node.tagName() in listOf("strong", "b") || "font-weight:bold" in css || "font-weight:700" in css) spans.add(Span(from, text.length, 'b'))
                    }
                }
            }
        }
        e.childNodes().forEach { add(it) }
        val done = text.toString().trimEnd()
        val least = if (kind == "p") 25 else 3
        if (done.length < least || junk.any { done.length < 220 && done.contains(it, true) }) return
        if (out.lastOrNull()?.text == done) return
        // What somebody is quoted as saying reads in italics.
        quoted.findAll(done).forEach { spans.add(Span(it.range.first, it.range.last + 1, 'i')) }
        out.add(Block(done, null, kind, spans.map { Span(it.start.coerceAtMost(done.length), it.end.coerceAtMost(done.length), it.style, it.url) }))
    }

    private fun picture(img: Element, base: String, caption: String, out: ArrayList<Block>, seen: HashSet<String>) {
        if (out.count { it.picture != null } >= 40) return
        val set = img.attr("data-srcset").ifBlank { img.attr("srcset") }
            .ifBlank { img.parent()?.takeIf { it.tagName() == "picture" }?.selectFirst("source[srcset]")?.attr("srcset").orEmpty() }
        val src = (listOf("data-src", "data-lazy-src", "data-original", "src").map { img.attr(it) } + set.split(", ").last().trim().substringBefore(' '))
            .firstOrNull { it.isNotBlank() && !it.startsWith("data:") && !it.contains('{') } ?: return
        val full = runCatching { URL(URL(base), src).toString() }.getOrNull() ?: return
        if (notPictures.any { full.contains(it, true) } || isAdvert(full) || adName.containsMatchIn(img.attr("alt"))) return
        val w = img.attr("width").toIntOrNull()
        val h = img.attr("height").toIntOrNull()
        if (w != null && w < 200) return
        if (w != null && h != null && (w to h) in listOf(300 to 250, 336 to 280, 728 to 90, 320 to 50, 300 to 600, 160 to 600, 970 to 250, 468 to 60)) return
        // A picture that is a link to somebody else's site is an advert.
        val link = img.parents().firstOrNull { it.tagName() == "a" }?.absUrl("href").orEmpty()
        if (link.startsWith("http") && !link.substringBefore('?').matches(Regex("(?i).*\\.(jpe?g|png|webp)")) && site(link) != site(base)) return
        if (seen.add(key(full))) out.add(Block("", full, caption = img.attr("data-said").ifBlank { caption }))
    }

    private fun site(url: String) = runCatching { URL(url).host.split('.').takeLast(2).joinToString(".") }.getOrDefault("")

    fun save(article: Article): String {
        val rows = JSONArray()
        article.blocks.forEach { b ->
            rows.put(JSONObject().put("text", b.text).put("picture", b.picture.orEmpty()).put("kind", b.kind).put("caption", b.caption)
                .put("spans", b.spans.joinToString(";") { "${it.start},${it.end},${it.style},${java.net.URLEncoder.encode(it.url, "UTF-8")}" }))
        }
        return JSONObject().put("writer", article.writer).put("caption", article.caption).put("lead", article.lead.orEmpty()).put("blocks", rows).toString()
    }

    fun restore(text: String): Article {
        val json = JSONObject(text)
        val rows = json.getJSONArray("blocks")
        return Article(
            json.optString("lead").ifEmpty { null },
            (0 until rows.length()).map { i ->
                val o = rows.getJSONObject(i)
                Block(
                    o.optString("text"), o.optString("picture").ifEmpty { null }, o.optString("kind", "p"),
                    o.optString("spans").split(';').mapNotNull { s ->
                        val p = s.split(',')
                        if (p.size == 4) Span(p[0].toInt(), p[1].toInt(), p[2][0], java.net.URLDecoder.decode(p[3], "UTF-8")) else null
                    },
                    o.optString("caption"),
                )
            },
            json.optString("writer"),
            json.optString("caption"),
        )
    }

    private val written = Regex("\"author\"\\s*:\\s*\\[?\\s*\\{[^{}]*?\"name\"\\s*:\\s*\"([^\"\\\\]{3,60})\"")

    /** Who the page says wrote it; empty when it names no person. */
    fun writer(html: String, source: String): String = runCatching {
        val doc = Jsoup.parse(html)
        val name = sequenceOf(
            { written.find(html)?.groupValues?.get(1) },
            { doc.selectFirst("meta[name=author]")?.attr("content") },
            { doc.selectFirst("[rel=author], .author-name, .byline__name")?.text() },
        ).mapNotNull { it()?.let(::clean)?.trim()?.removePrefix("By ")?.removePrefix("by ") }
            .firstOrNull { n ->
                n.length in 3..60 && "http" !in n && "@" !in n && !n.equals(source.substringBefore(" \u00B7 "), true) &&
                    n.lowercase() !in listOf("admin", "administrator", "editor", "staff", "news editor", "webmaster")
            }
        name.orEmpty()
    }.getOrDefault("")

    /** A line that signs the story, at its start or end. */
    val signature = Regex("^\\s*((By|BY|Written by|Edited by|Reported by) |(Editor|Writer|Author|Reporter)\\s*[:\u2013-]\\s*)\\p{Lu}[^!?,]{1,50}[^.!?,]$")
}
