package io.github.pylypenko99.anitube

import io.github.pylypenko99.anitube.data.Episode
import io.github.pylypenko99.anitube.data.Group
import io.github.pylypenko99.anitube.data.Link
import io.github.pylypenko99.anitube.data.NextPage
import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.SiteParser
import io.github.pylypenko99.anitube.data.fieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun fixture(name: String): String =
    requireNotNull(object {}.javaClass.classLoader?.getResourceAsStream("fixtures/$name")) {
        "Missing fixture $name"
    }.bufferedReader().use { it.readText() }

class SiteParserTest {

    @Test
    fun `group labels and playable flags`() {
        val g = Group(
            path = listOf("СУБТИТРИ", "MrCrashFox", "ПЛЕЄР ASHDI"),
            episodes = listOf(Episode("1 серія", "https://ashdi.vip/vod/294356")),
        )
        assertEquals("СУБТИТРИ · MrCrashFox · ASHDI", g.label)
        assertEquals("ASHDI", g.player)
        assertTrue(g.playable)
        assertFalse(Group().playable)
    }

    @Test
    fun `catalog cards poster and pagination`() {
        val page = SiteParser.parseListing(fixture("catalog.html"))
        assertEquals(11, page.cards.size)
        val card = page.cards[0]
        assertEquals("Багряна маска", card.title)
        assertEquals("https://anitube.in.ua/6153-bagryana-maska.html", card.url)
        assertEquals(
            "https://anitube.in.ua/uploads/mini/full-news-poster/4/2b7b6929d3c204f4621d0812d58027.jpg",
            card.posterUrl,
        )
        assertEquals("2026", card.field("Рік"))
        assertEquals("5 з ХХ (23 хв.)", card.field("Серій"))
        assertEquals("Бойовик, Сейнен, Фентезі", card.field("Категорія"))
        assertEquals("MrCrashFox, Iceblood", card.field("Переклад"))
        assertEquals("9.5/10 (13)", card.rating)
        assertEquals("16+", card.age)
        assertTrue(card.added!!.startsWith("Додано 5 СУБ"))
        assertTrue(card.description.startsWith("Маска приносить лихо."))
        assertEquals(NextPage.Url("https://anitube.in.ua/anime/page/3/"), page.next)
        assertEquals(348, page.lastPage)
        assertNull(page.found)
    }

    @Test
    fun `header menus parse genres and years`() {
        val page = SiteParser.parseListing(fixture("catalog.html"))
        assertEquals(41, page.genres.size)
        assertEquals("Антиутопія", page.genres[0].name)
        assertEquals("https://anitube.in.ua/anime/dystopia/", page.genres[0].url)
        assertEquals("2026", page.years[0].name)
        assertEquals("1979", page.years.last().name)
        assertEquals("https://anitube.in.ua/xfsearch/year/2026/", page.years[0].url)
    }

    @Test
    fun `search results page through list submit`() {
        val page = SiteParser.parseListing(fixture("search.html"))
        assertEquals(10, page.cards.size)
        assertEquals("Наруто: Ураганні хроніки", page.cards[0].title)
        assertEquals(21, page.found)
        assertEquals(NextPage.Search(2), page.next)
        assertEquals(3, page.lastPage)
    }

    @Test
    fun `search v2 cards and pager`() {
        val page = SiteParser.parseListing(fixture("search_v2.html"))
        assertEquals(30, page.cards.size)
        val card = page.cards[0]
        assertEquals("Суперкнига (сезон 1)", card.title)
        assertTrue(card.url.startsWith("https://anitube.in.ua/"))
        assertTrue(card.fields.isNotEmpty())
        assertTrue(card.description.isNotEmpty() && !card.description.startsWith("Опис"))
        assertTrue(card.posterUrl!!.startsWith("https://anitube.in.ua/uploads/"))
        assertEquals(300, page.found)
        assertEquals(
            NextPage.Url("https://anitube.in.ua/index.php?do=search&subaction=search&story=%D1%81%D0%B5%D0%B7%D0%BE%D0%BD&page=2"),
            page.next,
        )
        assertEquals(10, page.lastPage)
    }

    @Test
    fun `search v2 empty has notice`() {
        val page = SiteParser.parseListing(fixture("search_v2_empty.html"))
        assertEquals(0, page.cards.size)
        assertNull(page.next)
        assertTrue(page.notice!!.contains("нічого не знайдено"))
    }

    @Test
    fun `anime title comes from h1 not the watch-online h2`() {
        val details = SiteParser.parseDetails(
            "<article class=\"story\"><h1 class=\"ft-title\"> Багряна маска <ul><li></li></ul></h1>" +
                "<div class=\"story_c_text\"><h2>Дивитися Багряна маска онлайн</h2></div></article>",
        )
        assertEquals("Багряна маска", details.title)
    }

    @Test
    fun `empty search has site notice`() {
        val page = SiteParser.parseListing(fixture("search_empty.html"))
        assertEquals(0, page.cards.size)
        assertNull(page.next)
        assertTrue(page.notice!!.startsWith("На жаль, пошук на сайті не дав жодних результатів"))
    }

    @Test
    fun `anime page details poster and keys`() {
        val details = SiteParser.parseDetails(fixture("anime.html"))
        assertEquals("Багряна маска", details.title)
        assertEquals(
            "https://anitube.in.ua/uploads/mini/full-news-poster/4/2b7b6929d3c204f4621d0812d58027.jpg",
            details.posterUrl,
        )
        assertEquals("6153", details.newsId)
        assertEquals("9a0777513db08628daaa8ad9557c5acf7016f3ee", details.userHash)
        assertEquals("Бойовик, Сейнен, Фентезі", details.fields.fieldValue("Жанр"))
        assertEquals("Tetsuaki Watanabe", details.fields.fieldValue("Режисер"))
        assertEquals("5 з ХХ (23 хв.)", details.fields.fieldValue("Серій"))
        assertTrue(details.description.startsWith("Маска приносить лихо."))
        assertEquals(1, details.franchise.size)
        assertEquals("6153", details.franchise[0].newsId)
        assertEquals("Багряна маска", details.franchise[0].title)
        assertEquals("D+S", details.franchise[0].dubSub)
        assertEquals("2026", details.franchise[0].year)
        assertEquals(Link("2026", "https://anitube.in.ua/xfsearch/year/2026/"), details.yearLink)
        assertEquals(
            listOf(
                Link("Бойовик", "https://anitube.in.ua/anime/action/"),
                Link("Сейнен", "https://anitube.in.ua/anime/seinen/"),
                Link("Фентезі", "https://anitube.in.ua/anime/fantasy/"),
            ),
            details.genreLinks,
        )
        assertEquals("https://www.youtube.com/watch?v=iX4N-Z5Hbxw", details.trailer?.url)
        assertEquals("https://img.youtube.com/vi/iX4N-Z5Hbxw/mqdefault.jpg", details.trailer?.thumbnailUrl)
        assertEquals(4, details.screenshots.size)
        assertEquals(
            "https://anitube.in.ua/uploads/posts/2026-10/1792347610_screenshot1.jpg",
            details.screenshots[0].fullUrl,
        )
        assertEquals(
            "https://anitube.in.ua/uploads/mini/scrins/b/840fe511a46ecd265eb62b2945a19b.jpg",
            details.screenshots[0].thumbUrl,
        )
    }

    @Test
    fun `franchise grid v2 lists all seasons with the current one`() {
        val details = SiteParser.parseDetails(fixture("anime_franchise_v2.html"))
        assertEquals(6, details.franchise.size)
        val s1 = details.franchise[0]
        assertEquals("Психопаспорт (1 сезон)", s1.title)
        assertEquals("https://anitube.in.ua/1873-psihopasport.html", s1.url)
        assertEquals("1873", s1.newsId)
        assertEquals("2012", s1.year)
        assertEquals("DUB", s1.dubSub)
        val s2 = details.franchise[1]
        assertEquals("Психопаспорт (2 сезон)", s2.title)
        assertEquals("https://anitube.in.ua/2059-psihopasport-2.html", s2.url)
        assertEquals("2059", s2.newsId)
        assertEquals("2014", s2.year)
        assertEquals("11 з 11", s2.episodes)
        assertEquals("https://anitube.in.ua/uploads/mini/short1/6/5298185c8f4880c1ba8d5025827fe5.jpg", s2.posterUrl)
    }

    @Test
    fun `multi season franchise cards are parsed in order`() {
        val html = """
            <div>
              <a href="https://anitube.in.ua/4740-s1.html">
                <article data-news-id="4740" class="news fran">
                  <img alt="Тайтл (1 сезон)" data-src="/uploads/mini/short1/3/s1.jpg">
                  <div class="news_r">
                    <div class="news_r_h"><span class="link">Тайтл (1 сезон)</span><div class="dubsub">D+S</div></div>
                    Рік випуску аніме: 2024
                    <br> Серій: 12 з 12 (23 хв.)
                    <div class="news_r_c">Опис 1</div>
                  </div>
                </article>
              </a>
              <a href="/5022-s2.html">
                <article data-news-id="5022" class="news fran">
                  <img alt="Тайтл (Сезон 2)" data-src="/uploads/mini/short1/a/s2.jpg">
                  <div class="news_r">
                    <div class="news_r_h"><span class="link">Тайтл (Сезон 2)</span><div class="ukr">DUB</div></div>
                    Рік випуску аніме: 2025
                    <br> Серій: 12 з 12 (23 хв.)
                  </div>
                </article>
              </a>
              <a href="https://anitube.in.ua/6071-s3.html">
                <article data-news-id="6071" class="news fran">
                  <img alt="Тайтл (3 сезон)" src="/uploads/mini/short1/1/s3.jpg">
                  <div class="news_r">
                    <div class="news_r_h"><span class="link">Тайтл (3 сезон)</span><div class="sub">SUB</div></div>
                    Рік випуску аніме: 2026
                    <br> Серій: 11 з 12 (24 хв.)
                  </div>
                </article>
              </a>
            </div>
        """.trimIndent()
        val details = SiteParser.parseDetails(html)
        assertEquals(3, details.franchise.size)

        val s1 = details.franchise[0]
        assertEquals("4740", s1.newsId)
        assertEquals("Тайтл (1 сезон)", s1.title)
        assertEquals("https://anitube.in.ua/4740-s1.html", s1.url)
        assertEquals("https://anitube.in.ua/uploads/mini/short1/3/s1.jpg", s1.posterUrl)
        assertEquals("2024", s1.year)
        assertEquals("12 з 12 (23 хв.)", s1.episodes)
        assertEquals("D+S", s1.dubSub)

        val s2 = details.franchise[1]
        assertEquals("5022", s2.newsId)
        assertEquals("https://anitube.in.ua/5022-s2.html", s2.url)
        assertEquals("2025", s2.year)
        assertEquals("DUB", s2.dubSub)

        val s3 = details.franchise[2]
        assertEquals("6071", s3.newsId)
        assertEquals("https://anitube.in.ua/uploads/mini/short1/1/s3.jpg", s3.posterUrl)
        assertEquals("2026", s3.year)
        assertEquals("11 з 12 (24 хв.)", s3.episodes)
        assertEquals("SUB", s3.dubSub)
    }

    @Test
    fun `guest and signed in whoami`() {
        val catalogWho = SiteParser.whoami(fixture("catalog.html"))
        assertFalse(catalogWho.loggedIn)
        assertNull(catalogWho.name)

        val guestWho = SiteParser.whoami("var dle_group = 5; <header><a href='/user/Someone/'>хтось</a></header>")
        assertFalse(guestWho.loggedIn)
        assertNull(guestWho.name)

        val signedIn = SiteParser.whoami(
            """<header><div class="header_login"><a href="/user/Lena+Zolotova/">Профіль</a></div></header>
            <script>var dle_group      = 4;</script>""",
        )
        assertTrue(signedIn.loggedIn)
        assertEquals("Lena Zolotova", signedIn.name)
        assertEquals("https://anitube.in.ua/user/Lena+Zolotova/", signedIn.profile)

        val cyrillic = SiteParser.whoami(
            """<header><a href="https://anitube.in.ua/user/%D0%86%D1%80%D0%B0/">Іра</a></header>
            var dle_group = 1;""",
        )
        assertEquals("Іра", cyrillic.name)

        val plain = SiteParser.whoami("var dle_group = 1;")
        assertTrue(plain.loggedIn)
        assertNull(plain.name)
        assertNull(plain.profile)
    }

    @Test
    fun `playlist groups follow tree labels`() {
        val groups = SiteParser.parsePlaylistResponse(fixture("playlist.json"))
        assertEquals(11, groups.size)
        val first = groups[0]
        assertEquals(listOf("СУБТИТРИ", "MrCrashFox", "ПЛЕЄР ASHDI"), first.path)
        assertEquals("СУБТИТРИ · MrCrashFox · ASHDI", first.label)
        assertEquals(5, first.episodes.size)
        assertEquals("1 серія", first.episodes[0].title)
        assertEquals("https://ashdi.vip/vod/294356", first.episodes[0].url)
        assertTrue(first.playable)
        assertEquals("MOON", groups[1].player)
        assertEquals(6, groups.count { it.path.firstOrNull() == "ОЗВУЧЕННЯ" })
    }

    @Test
    fun `playlist error message is reported`() {
        val err = runCatching {
            SiteParser.parsePlaylistResponse("""{"success":false,"message":"Помилка 200"}""")
        }.exceptionOrNull()
        assertTrue(err is SiteException)
        assertEquals("Помилка 200", err!!.message)
    }

    @Test
    fun `jsString skips non-string values`() {
        assertEquals(
            "https://example/video.mp4",
            SiteParser.jsString("var file = null; file: 'https://example/video.mp4';", "file"),
        )
        assertNull(SiteParser.jsString("file = 42;", "file"))
    }

    @Test
    fun `parseDetails supports smartphone playlists-ajax class selector`() {
        val html = """
            <div id="cinema" class="playlists-ajax" data-xfname="playlist" data-news_id="6153"></div>
        """.trimIndent()
        val details = SiteParser.parseDetails(html)
        assertEquals("6153", details.newsId)
    }

    @Test
    fun `desktopUserAgent rejects mobile and Android UAs`() {
        val fallback = io.github.pylypenko99.anitube.data.SiteConstants.USER_AGENT
        assertEquals(fallback, io.github.pylypenko99.anitube.data.SiteClient.desktopUserAgent(null))
        assertEquals(fallback, io.github.pylypenko99.anitube.data.SiteClient.desktopUserAgent(""))
        assertEquals(
            fallback,
            io.github.pylypenko99.anitube.data.SiteClient.desktopUserAgent(
                "Mozilla/5.0 (Linux; Android 15; SM-S931B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
            ),
        )
        val desktop = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/131.0.0.0 Safari/537.36"
        assertEquals(desktop, io.github.pylypenko99.anitube.data.SiteClient.desktopUserAgent(desktop))
    }
}
