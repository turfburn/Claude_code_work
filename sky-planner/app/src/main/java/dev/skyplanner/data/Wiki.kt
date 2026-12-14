package dev.skyplanner.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Background, history and story for each target, from the English Wikipedia article
 * (text is CC BY-SA 4.0, attributed in the UI with a link to the article).
 *
 * Article titles are fixed per target in assets/wiki.json (built by tools/wiki_titles.py,
 * every title checked to exist). Fetched on demand and cached on disk.
 */
object Wiki {
    const val LICENSE = "CC BY-SA 4.0"

    enum class Group(val label: String) { HISTORY("History"), STORY("Names & story"), OBSERVING("Observing"), SCIENCE("The science") }

    data class Para(val text: String, val subheading: Boolean = false)
    data class Section(val title: String, val group: Group, val paras: List<Para>)
    data class Article(val title: String, val lead: List<String>, val sections: List<Section>) {
        val url: String get() = "https://en.wikipedia.org/wiki/" + URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("%2F", "/")
        fun group(g: Group) = sections.filter { it.group == g }
    }

    private val SKIP = Regex("^(see also|notes|references|external links|gallery|further reading|sources|bibliography|footnotes|citations|explanatory notes|images|notes and references)$", RegexOption.IGNORE_CASE)
    private val HISTORY = Regex("histor|discover|identif|cataloguing|cataloging", RegexOption.IGNORE_CASE)
    private val STORY = Regex("name|mytholog|folklore|legend|cultur|antiquity|religio|fiction|literature|tradition|etymolog|\\bart\\b|in popular|symbol", RegexOption.IGNORE_CASE)
    private val OBSERVING = Regex("amateur|observ|visib|viewing|locat|finding|apparition", RegexOption.IGNORE_CASE)
    private val HEADING = Regex("^(=+)\\s*(.*?)\\s*=+$")

    fun groupOf(title: String): Group = when {
        HISTORY.containsMatchIn(title) -> Group.HISTORY
        STORY.containsMatchIn(title) -> Group.STORY
        OBSERVING.containsMatchIn(title) -> Group.OBSERVING
        else -> Group.SCIENCE
    }

    /** Splits a plain-text extract (exsectionformat=wiki) into lead + top-level sections. */
    fun parse(title: String, extract: String): Article {
        val lead = mutableListOf<String>()
        val sections = mutableListOf<Section>()
        var cur: String? = null
        var paras = mutableListOf<Para>()
        var skipping = false
        fun flush() {
            val c = cur
            if (c != null && !skipping) {
                // Drop sub-headings that ended up with no text under them.
                val cleaned = paras.filterIndexed { i, p -> !p.subheading || paras.getOrNull(i + 1)?.subheading == false }
                if (cleaned.any { !it.subheading }) sections += Section(c, groupOf(c), cleaned)
            }
            paras = mutableListOf()
        }
        for (raw in extract.lines()) {
            val line = raw.trim()
            if (line.isEmpty() || line.contains("\\displaystyle") || line.startsWith("{\\")) continue
            val h = HEADING.matchEntire(line)
            if (h != null) {
                val level = h.groupValues[1].length
                val name = h.groupValues[2]
                if (level <= 2) {
                    flush(); cur = name; skipping = SKIP.matches(name)
                } else if (!skipping) paras += Para(name, subheading = true)
                continue
            }
            if (cur == null) lead += line else if (!skipping) paras += Para(line)
        }
        flush()
        return Article(title, lead, sections)
    }

    private var titles: Map<String, String>? = null

    fun titleFor(context: Context, id: String): String? {
        val t = titles ?: Json.parseToJsonElement(context.assets.open("wiki.json").bufferedReader().use { it.readText() })
            .jsonObject.mapValues { it.value.jsonPrimitive.content }.also { titles = it }
        return t[id]
    }

    private fun file(context: Context, id: String) = File(File(context.filesDir, "wiki").apply { mkdirs() }, "$id.txt")

    fun isCached(context: Context, id: String) = file(context, id).let { it.exists() && it.length() > 0 }

    fun apiUrl(title: String) = "https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2" +
        "&prop=extracts&explaintext=1&exsectionformat=wiki&redirects=1&titles=" + URLEncoder.encode(title, "UTF-8")

    /** Pulls title + extract out of the API response. */
    fun extractFrom(json: String): Pair<String, String>? {
        val page = Json.parseToJsonElement(json).jsonObject["query"]?.jsonObject?.get("pages")?.jsonArray?.firstOrNull()?.jsonObject ?: return null
        val t = page["title"]?.jsonPrimitive?.contentOrNull ?: return null
        val e = page["extract"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        return t to e
    }

    /** Blocking; call on Dispatchers.IO. Disk cache first (line 1 = title), then the network. */
    fun load(context: Context, id: String): Result<Article> = runCatching {
        val f = file(context, id)
        if (f.exists() && f.length() > 0) {
            val text = f.readText()
            val nl = text.indexOf('\n')
            return@runCatching parse(text.substring(0, nl), text.substring(nl + 1))
        }
        val title = titleFor(context, id) ?: error("No article for this target")
        val c = URL(apiUrl(title)).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        // Wikimedia asks API clients to identify themselves.
        c.setRequestProperty("User-Agent", "SkyPlannerApp/0.5 (Android astronomy planner)")
        try {
            if (c.responseCode != 200) error(if (c.responseCode == 429) "Wikipedia is busy, try again shortly" else "Wikipedia HTTP ${c.responseCode}")
            val (t, e) = extractFrom(c.inputStream.bufferedReader().use { it.readText() }) ?: error("Article not found")
            f.writeText(t + "\n" + e)
            parse(t, e)
        } finally { c.disconnect() }
    }
}
