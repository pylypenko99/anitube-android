package io.github.pylypenko99.anitube.data

import java.net.URLDecoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

object SiteParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val whitespaceRegex = Regex("\\s+")
    private val yearRegex = Regex("""Рік[^:]*:\s*(\d{4})""")
    private val episodesRegex = Regex("""Серій:\s*(.+)$""")

    fun absolute(href: String): String {
        val h = href.trim()
        return when {
            UrlUtils.isHttp(h) -> h
            h.startsWith("//") -> "https:${h}"
            h.startsWith("/") -> "${SiteConstants.BASE}$h"
            else -> "${SiteConstants.BASE}/$h"
        }
    }

    fun parseListing(html: String): ListingPage {
        val doc = Jsoup.parse(html)
        // `article.story` — каталог; `.news_2` — новий шаблон пошуку (грудень 2026).
        val cards = doc.select("article.story, .news_2").mapNotNull(::parseCard)
        return ListingPage(
            cards = cards,
            next = nextPage(doc),
            lastPage = lastPage(doc),
            found = foundCount(doc, html),
            notice = siteNotice(doc),
            genres = genres(doc),
            years = years(doc),
            loggedIn = whoami(html, doc).loggedIn,
        )
    }

    private fun parseCard(story: Element): Card? {
        val link = story.selectFirst("h2 a[href], .title2 a[href]") ?: return null
        val title = squash(link.text())
        if (title.isEmpty()) return null
        val href = link.attr("href")
        if (href.isEmpty()) return null
        return Card(
            title = title,
            url = absolute(href),
            posterUrl = posterFrom(story),
            age = firstText(story, ".story_age"),
            rating = rating(firstText(story, ".lexington-box")),
            // Без нових серій тут стоїть кнопка «Перегляд» — це не «Додано …».
            added = firstText(story, ".story_link")?.takeIf { it.startsWith("Додано") },
            fields = story.selectFirst(".story_infa, .news_2_infa")?.let(::infoFields).orEmpty(),
            description = firstText(story, ".story_c_text, .news_2_c_text")
                ?.let { it.removePrefix("Опис:").trimStart() }
                .orEmpty(),
        )
    }

    private fun posterFrom(scope: Element): String? {
        val img = scope.selectFirst(".story_post img, .news_post img") ?: return null
        val raw = img.attr("data-src").ifBlank { img.attr("src") }.trim()
        if (raw.isEmpty() || raw.contains("spacer.gif") || raw.startsWith("data:", ignoreCase = true)) {
            return null
        }
        return absolute(raw)
    }

    private fun rating(value: String?): String? =
        value?.takeIf { it.contains('/') }

    private fun firstText(scope: Element, selector: String): String? {
        val found = scope.selectFirst(selector) ?: return null
        val text = squash(found.text())
        return text.ifEmpty { null }
    }

    private fun nextPage(doc: Document): NextPage? {
        // Новий пошук: звичайні посилання `…&page=N` з rel="next".
        doc.selectFirst(".as-pager a[rel=next][href]")?.let { return NextPage.Url(absolute(it.attr("href"))) }
        for (a in doc.select(".navigation a")) {
            if (squash(a.text()) != "Наступна") continue
            val href = a.attr("href").trim()
            if (href.isNotEmpty() && href != "#") {
                return NextPage.Url(absolute(href))
            }
            val onclick = a.attr("onclick")
            val marker = "list_submit("
            val idx = onclick.indexOf(marker)
            if (idx >= 0) {
                val tail = onclick.substring(idx + marker.length)
                val digits = tail.takeWhile { it.isDigit() }
                val n = digits.toIntOrNull()
                if (n != null) return NextPage.Search(n)
            }
            return null
        }
        return null
    }

    private fun lastPage(doc: Document): Int? {
        var max: Int? = null
        for (e in doc.select(".navigation .navi_pages > *, .as-pager > *")) {
            val n = squash(e.text()).toIntOrNull() ?: continue
            if (max == null || n > max) max = n
        }
        return max
    }

    private fun foundCount(doc: Document, source: String): Int? {
        // Новий пошук: «Знайдено <b>21</b> аніме за запитом …».
        doc.selectFirst(".as-found b")?.let { b -> squash(b.text()).toIntOrNull()?.let { return it } }
        val mark = "За Вашим запитом знайдено"
        val i = source.indexOf(mark)
        if (i < 0) return null
        val rest = source.substring(i + mark.length).trimStart()
        val digits = rest.takeWhile { it.isDigit() }
        return digits.toIntOrNull()
    }

    private fun siteNotice(doc: Document): String? {
        doc.selectFirst(".as-empty")?.let { e -> squash(e.text()).ifEmpty { null }?.let { return it } }
        val info = doc.selectFirst(".info_c") ?: return null
        var message = squash(info.text())
        if (message.startsWith("Інформація")) {
            message = message.removePrefix("Інформація").trimStart()
        }
        return message.ifEmpty { null }
    }

    private fun genres(doc: Document): List<Link> {
        val out = mutableListOf<Link>()
        val seenUrls = HashSet<String>()
        for (a in doc.select(".case a[href]")) {
            val href = a.attr("href").trim()
            if (href.isEmpty()) continue
            val path = href.removePrefix(SiteConstants.BASE)
            val slug = path.removePrefix("/anime/").removeSuffix("/")
            if (slug.isEmpty() || slug.contains('/')) continue
            val name = squash(a.text())
            if (name.isEmpty()) continue
            val url = absolute(path)
            if (seenUrls.add(url)) {
                out.add(Link(name = name, url = url))
            }
        }
        return out
    }

    private fun years(doc: Document): List<Link> {
        val mark = "/xfsearch/year/"
        val values = HashSet<Int>()
        for (a in doc.select("a[href*='$mark']")) {
            val href = a.attr("href")
            val i = href.indexOf(mark)
            if (i < 0) continue
            val tail = href.substring(i + mark.length)
            val first = tail.split('/', '?', '#').firstOrNull() ?: continue
            first.toIntOrNull()?.let { values.add(it) }
        }
        return values.sortedDescending().map { year ->
            Link(name = year.toString(), url = "${SiteConstants.BASE}$mark$year/")
        }
    }

    fun parseDetails(html: String): Details {
        val doc = Jsoup.parse(html)
        var title = ""
        var posterUrl: String? = null
        var fields: List<Field> = emptyList()
        var description = ""
        var yearLink: Link? = null
        var genreLinks: List<Link> = emptyList()
        var trailer: Trailer? = null
        var screenshots: List<Screenshot> = emptyList()

        val story = doc.selectFirst("article.story")
        if (story != null) {
            // Назва — у `h1.ft-title` (з грудня 2026), раніше — у першому `h2`;
            // нині перший `h2` — це «Дивитися … онлайн» над описом.
            for (tag in listOf("h1", "h2")) {
                val t = story.selectFirst(tag)?.let { squash(it.ownText()) }.orEmpty()
                if (t.isNotEmpty()) {
                    title = t
                    break
                }
            }
            posterUrl = posterFrom(story)
            for (e in story.select(".story_c_r")) {
                if (e.selectFirst("strong") != null) {
                    fields = infoFields(e)
                    yearLink = e.selectFirst("a[href*='/xfsearch/year/']")?.let { a ->
                        val name = squash(a.text())
                        val href = a.attr("href").trim()
                        if (name.isNotEmpty() && href.isNotEmpty()) Link(name, absolute(href)) else null
                    }
                    val seenGenres = HashSet<String>()
                    genreLinks = e.select("a[href*='/anime/']").mapNotNull { a ->
                        val href = a.attr("href").trim()
                        val path = href.removePrefix(SiteConstants.BASE)
                        val slug = path.removePrefix("/anime/").removeSuffix("/")
                        val name = squash(a.text())
                        if (slug.isEmpty() || slug.contains('/') || name.isEmpty()) {
                            null
                        } else {
                            val absUrl = absolute(path)
                            if (seenGenres.add(absUrl)) Link(name, absUrl) else null
                        }
                    }
                    break
                }
            }
            trailer = story.selectFirst(".trailer_preview")?.let { preview ->
                val href = preview.closest("a[href]")?.attr("href")?.trim().orEmpty()
                if (href.isEmpty()) {
                    null
                } else {
                    val img = preview.selectFirst("img")
                    val rawThumb = img?.let { it.attr("src").ifBlank { it.attr("data-src") } }?.trim().orEmpty()
                    Trailer(
                        url = absolute(href),
                        thumbnailUrl = rawThumb.takeIf { it.isNotEmpty() }?.let(::absolute),
                    )
                }
            }
            screenshots = story.select(".story_screens a[href]").mapNotNull { a ->
                val href = a.attr("href").trim()
                if (href.isEmpty()) return@mapNotNull null
                val fullUrl = absolute(href)
                val img = a.selectFirst("img")
                val rawThumb = img?.let { it.attr("data-src").ifBlank { it.attr("src") } }?.trim().orEmpty()
                val thumbUrl = if (
                    rawThumb.isNotEmpty() &&
                    !rawThumb.contains("spacer.gif") &&
                    !rawThumb.startsWith("data:", ignoreCase = true)
                ) {
                    absolute(rawThumb)
                } else {
                    fullUrl
                }
                Screenshot(thumbUrl = thumbUrl, fullUrl = fullUrl)
            }
            description = firstText(story, ".story_c_text .my-text")
                ?: firstText(story, ".story_c_text")
                ?: ""
        }
        if (title.isEmpty()) {
            doc.selectFirst("meta[property='og:title']")?.attr("content")?.let {
                title = squash(it)
            }
        }
        if (posterUrl == null) {
            doc.selectFirst("meta[property='og:image']")?.attr("content")?.trim()?.let {
                if (it.isNotEmpty()) posterUrl = absolute(it)
            }
        }
        val newsId = (doc.selectFirst("#playlists-ajax") ?: doc.selectFirst(".playlists-ajax[data-news_id]"))
            ?.attr("data-news_id")
            ?.takeIf { it.isNotEmpty() }
        val userHash = jsString(html, "dle_login_hash")
        return Details(
            title = title,
            posterUrl = posterUrl,
            fields = fields,
            description = description,
            newsId = newsId,
            userHash = userHash,
            franchise = parseFranchise(doc),
            yearLink = yearLink,
            genreLinks = genreLinks,
            trailer = trailer,
            screenshots = screenshots,
        )
    }

    internal fun parseFranchise(doc: Document): List<FranchiseItem> {
        val out = mutableListOf<FranchiseItem>()
        val seenUrls = HashSet<String>()
        for (article in doc.select("article.news.fran")) {
            val href = article.closest("a[href]")?.attr("href")?.trim().orEmpty()
            if (href.isEmpty()) continue
            val url = absolute(href)
            if (!seenUrls.add(url)) continue

            val img = article.selectFirst("img")
            val title = article.selectFirst(".news_r_h .link")?.text()?.let(::squash).orEmpty()
                .ifEmpty { img?.attr("alt")?.let(::squash).orEmpty() }
            if (title.isEmpty()) continue

            val rawPoster = img?.let { it.attr("data-src").ifBlank { it.attr("src") } }?.trim().orEmpty()
            val posterUrl = if (
                rawPoster.isNotEmpty() &&
                !rawPoster.contains("spacer.gif") &&
                !rawPoster.startsWith("data:", ignoreCase = true)
            ) {
                absolute(rawPoster)
            } else {
                null
            }

            val newsId = article.attr("data-news-id").trim().takeIf { it.isNotEmpty() }
            val dubSub = article.selectFirst(".news_r_h .dubsub, .news_r_h .ukr, .news_r_h .sub")
                ?.text()
                ?.let(::squash)
                ?.takeIf { it.isNotEmpty() }
            val metaText = article.selectFirst(".news_r")?.ownText()?.let(::squash).orEmpty()
            val year = yearRegex.find(metaText)?.groupValues?.get(1)
            val episodes = episodesRegex.find(metaText)?.groupValues?.get(1)?.let(::squash)?.takeIf { it.isNotEmpty() }

            out.add(
                FranchiseItem(
                    newsId = newsId,
                    title = title,
                    url = url,
                    posterUrl = posterUrl,
                    year = year,
                    episodes = episodes,
                    dubSub = dubSub,
                ),
            )
        }
        return out.ifEmpty { parseFranchiseGrid(doc) }
    }

    private val newsIdFromUrl = Regex("""/(\d+)-[^/]*\.html""")

    /**
     * Новий блок франшизи (грудень 2026): `.afc-grid .afc`. Поточний сезон (`afc--cur`) — без
     * посилання: для нього беремо canonical-адресу і `news_id` сторінки.
     */
    private fun parseFranchiseGrid(doc: Document): List<FranchiseItem> {
        val out = mutableListOf<FranchiseItem>()
        val seenUrls = HashSet<String>()
        val pageNewsId = doc.selectFirst("#playlists-ajax[data-news_id], .playlists-ajax[data-news_id]")
            ?.attr("data-news_id")?.trim()?.takeIf { it.isNotEmpty() }
        val canonical = doc.selectFirst("link[rel=canonical][href]")?.attr("href")?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: doc.selectFirst("meta[property=og:url][content]")?.attr("content")?.trim()
        for (card in doc.select(".afc-grid .afc")) {
            val current = card.hasClass("afc--cur")
            val href = card.selectFirst("a.afc-a[href]")?.attr("href")?.trim().orEmpty()
            val url = when {
                href.isNotEmpty() -> absolute(href)
                current && !canonical.isNullOrEmpty() -> absolute(canonical)
                else -> continue
            }
            if (!seenUrls.add(url)) continue
            val img = card.selectFirst(".afc-poster img")
            val title = card.selectFirst(".afc-title")?.text()?.let(::squash).orEmpty()
                .ifEmpty { img?.attr("alt")?.let(::squash).orEmpty() }
            if (title.isEmpty()) continue
            val rawPoster = img?.let { it.attr("data-src").ifBlank { it.attr("src") } }?.trim().orEmpty()
            val posterUrl = rawPoster.takeIf {
                it.isNotEmpty() && !it.contains("spacer.gif") && !it.startsWith("data:", ignoreCase = true)
            }?.let(::absolute)
            // «ТБ-серіал · 2014 · 11 з 11 сер. · по 45 хв»
            val meta = card.selectFirst(".afc-meta")?.text()?.let(::squash).orEmpty()
                .split('·').map { it.trim() }
            val year = meta.firstOrNull { it.matches(Regex("""\d{4}""")) }
            val episodes = meta.firstOrNull { it.endsWith("сер.") }
                ?.removeSuffix("сер.")?.trim()?.takeIf { it.isNotEmpty() }
            out.add(
                FranchiseItem(
                    newsId = if (current) pageNewsId else newsIdFromUrl.find(url)?.groupValues?.get(1),
                    title = title,
                    url = url,
                    posterUrl = posterUrl,
                    year = year,
                    episodes = episodes,
                    dubSub = card.selectFirst(".afc-v")?.text()?.let(::squash)?.takeIf { it.isNotEmpty() },
                ),
            )
        }
        return out
    }

    fun whoami(html: String, parsedDoc: Document? = null): Who {
        val group = jsNumber(html, "dle_group")
        val loggedIn = group != null && group != 5
        if (!loggedIn) return Who(loggedIn = false)

        val doc = parsedDoc ?: Jsoup.parse(html)
        val link = doc.selectFirst("header a[href*='/user/']")
        val href = link?.attr("href")?.takeIf { it.isNotEmpty() }
        val profile = href?.let(::absolute)
        var name: String? = null
        if (href != null) {
            val idx = href.indexOf("/user/")
            if (idx >= 0) {
                val raw = href.substring(idx + "/user/".length).trimEnd('/')
                if (raw.isNotEmpty()) {
                    name = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
                }
            }
        }
        return Who(loggedIn = true, name = name, profile = profile)
    }

    fun parsePlaylistResponse(body: String): List<Group> {
        val root = try {
            json.parseToJsonElement(body).jsonObject
        } catch (_: Exception) {
            throw SiteException("незрозуміла відповідь сайту")
        }
        val success = root["success"]?.jsonPrimitive?.booleanOrNull == true
        if (!success) {
            val message = root["message"]?.jsonPrimitive?.content ?: "сайт не віддав список серій"
            throw SiteException(message)
        }
        val responseHtml = root["response"]?.jsonPrimitive?.content.orEmpty()
        return parsePlaylistHtml(responseHtml)
    }

    fun parsePlaylistHtml(htmlText: String): List<Group> {
        val doc = Jsoup.parseBodyFragment(htmlText)
        val labels = HashMap<String, String>()
        for (li in doc.select(".playlists-lists li[data-id]")) {
            val id = li.attr("data-id")
            if (id.isNotEmpty()) {
                labels[id] = squash(li.text())
            }
        }

        val groupOrder = mutableListOf<String>()
        val groupPaths = HashMap<String, List<String>>()
        val groupEpisodes = HashMap<String, MutableList<Episode>>()

        for (li in doc.select(".playlists-videos li[data-file]")) {
            val file = li.attr("data-file").trim()
            if (file.isEmpty()) continue
            val id = li.attr("data-id")
            if (id.isEmpty()) continue
            val episode = Episode(
                title = squash(li.text()),
                url = absolute(file),
            )
            val existing = groupEpisodes[id]
            if (existing != null) {
                existing.add(episode)
                continue
            }
            val parts = id.split('_')
            val path = mutableListOf<String>()
            for (n in 1..parts.size) {
                val prefix = parts.subList(0, n).joinToString("_")
                labels[prefix]?.let { path.add(it) }
            }
            groupOrder.add(id)
            groupPaths[id] = path
            groupEpisodes[id] = mutableListOf(episode)
        }

        return groupOrder.map { id ->
            Group(
                path = groupPaths[id].orEmpty(),
                episodes = groupEpisodes[id].orEmpty(),
            )
        }
    }

    fun infoFields(container: Element): List<Field> {
        val fields = mutableListOf<Field>()
        var currentName: String? = null
        var currentValue: StringBuilder? = null

        fun flush() {
            val name = currentName ?: return
            val value = squash(currentValue?.toString().orEmpty())
            currentName = null
            currentValue = null
            if (name.isNotEmpty() && value.isNotEmpty()) {
                fields.add(Field(name = name, value = value))
            }
        }

        for (node in container.childNodes()) {
            when (node) {
                is TextNode -> currentValue?.append(node.wholeText)
                is Element -> {
                    val tag = node.tagName().lowercase()
                    if (tag == "dt" || tag == "strong") {
                        flush()
                        val label = squash(node.text()).trimEnd(':').trim()
                        currentName = label
                        currentValue = StringBuilder()
                    } else if (tag == "hr" || tag == "br" || tag == "div") {
                        flush()
                    } else {
                        currentValue?.append(node.text())
                    }
                }
            }
        }
        flush()
        return fields
    }

    /** Parses `key = '…'` or `key: "…"`; skips non-string values and keeps searching. */
    fun jsString(src: String, key: String): String? {
        var from = 0
        while (true) {
            val pos = src.indexOf(key, startIndex = from)
            if (pos < 0) return null
            from = pos + key.length
            if (pos > 0) {
                val before = src[pos - 1]
                val standalone = before.code < 0x80 &&
                    !(before.isLetterOrDigit() || before == '_' || before == '.')
                if (!standalone) continue
            }
            var i = from
            while (i < src.length && src[i].isWhitespace()) i++
            if (i >= src.length || (src[i] != '=' && src[i] != ':')) continue
            i++
            while (i < src.length && src[i].isWhitespace()) i++
            if (i >= src.length) continue
            val quote = src[i]
            if (quote != '\'' && quote != '"') continue
            val start = i + 1
            val end = src.indexOf(quote, startIndex = start)
            if (end < 0) return null
            return src.substring(start, end)
        }
    }

    /** Parses `var dle_group = 5;`. */
    fun jsNumber(src: String, key: String): Int? {
        var from = 0
        while (true) {
            val pos = src.indexOf(key, startIndex = from)
            if (pos < 0) return null
            from = pos + key.length
            if (pos > 0) {
                val before = src[pos - 1]
                val standalone = before.code < 0x80 &&
                    !(before.isLetterOrDigit() || before == '_' || before == '.')
                if (!standalone) continue
            }
            var i = from
            while (i < src.length && src[i].isWhitespace()) i++
            if (i >= src.length || src[i] != '=') continue
            i++
            while (i < src.length && src[i].isWhitespace()) i++
            val digits = src.substring(i).takeWhile { it.isDigit() }
            if (digits.isEmpty()) return null
            return digits.toIntOrNull()
        }
    }

    fun squash(text: String): String =
        text.replace(whitespaceRegex, " ").trim()
}
