package io.github.pylypenko99.anitube

import io.github.pylypenko99.anitube.data.BookmarkStatus
import io.github.pylypenko99.anitube.data.BookmarkStore
import io.github.pylypenko99.anitube.data.Cookie
import io.github.pylypenko99.anitube.data.Episode
import io.github.pylypenko99.anitube.data.Group
import io.github.pylypenko99.anitube.data.HistoryStore
import io.github.pylypenko99.anitube.data.Session
import io.github.pylypenko99.anitube.data.SessionStore
import io.github.pylypenko99.anitube.data.hosts.VttShifter
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryAndAuthTest {

    @Test
    fun `history survives file round trip and resume logic`() {
        val dir = Files.createTempDirectory("anitube-hist-").toFile()
        try {
            val file = File(dir, "history.json")
            val groups = listOf(
                Group(
                    path = listOf("ОЗВУЧЕННЯ", "Glass Moon", "ПЛЕЄР ASHDI"),
                    episodes = listOf(
                        Episode("1 серія", "https://ashdi.vip/vod/1"),
                        Episode("2 серія", "https://ashdi.vip/vod/2"),
                        Episode("3 серія", "https://ashdi.vip/vod/3"),
                    ),
                ),
                Group(
                    path = listOf("ОЗВУЧЕННЯ", "Glass Moon", "ПЛЕЄР MOON"),
                    episodes = listOf(
                        Episode("1 серія", "https://moonanime.net/1"),
                        Episode("2 серія", "https://moonanime.net/2"),
                    ),
                ),
            )
            val store = HistoryStore(file)
            store.started(
                animeUrl = "https://anitube.in.ua/6153-bagryana-maska.html",
                title = "Багряна маска",
                posterUrl = "https://anitube.in.ua/poster.jpg",
                groupPath = groups[0].path,
                episode = groups[0].episodes[0],
                total = 3,
                nowSeconds = 100L,
            )
            store.updatePosition(
                "https://anitube.in.ua/6153-bagryana-maska.html",
                groups[0].episodes[0],
                600.0,
                1400.0,
            )
            store.started(
                animeUrl = "https://anitube.in.ua/2.html",
                title = "Інше",
                posterUrl = null,
                groupPath = groups[1].path,
                episode = groups[1].episodes[0],
                total = 2,
                nowSeconds = 200L,
            )
            store.finished("https://anitube.in.ua/2.html", "1 серія")

            val reloaded = HistoryStore(file)
            assertEquals(2, reloaded.entries.value.size)
            assertEquals("Інше", reloaded.entries.value[0].title)
            assertEquals("Багряна маска", reloaded.entries.value[1].title)

            val maska = reloaded.get("https://anitube.in.ua/6153-bagryana-maska.html")!!
            assertEquals(600.0, maska.resume.position!!, 0.01)
            assertEquals("https://anitube.in.ua/poster.jpg", maska.posterUrl)
            assertTrue(reloaded.get("https://anitube.in.ua/2.html")!!.isWatched(groups[1].episodes[0]))

            // Resume next episode after finishing
            reloaded.started(
                "https://anitube.in.ua/a.html",
                "А",
                null,
                groups[0].path,
                groups[0].episodes[1],
                3,
                nowSeconds = 300L,
            )
            assertEquals(1, reloaded.get("https://anitube.in.ua/a.html")!!.resumeIn(groups)!!.episodeIndex)
            reloaded.updatePosition("https://anitube.in.ua/a.html", groups[0].episodes[1], 754.4, 1430.0)
            val aEntry = reloaded.get("https://anitube.in.ua/a.html")!!
            assertEquals("▶ 2 серія · 12:34", aEntry.progress())
            assertEquals("зупинилися на «2 серія» · 12:34 / 23:50", aEntry.summary())

            reloaded.finished("https://anitube.in.ua/a.html", "2 серія")
            val aAfter = reloaded.get("https://anitube.in.ua/a.html")!!
            assertEquals(2, aAfter.resumeIn(groups)!!.episodeIndex)
            assertEquals("переглянуто 1 з 3", aAfter.summary())
            assertEquals("✓ 1 з 3", aAfter.progress())
            assertTrue(aAfter.isWatched(groups[1].episodes[1]))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `corrupt history file is moved aside`() {
        val dir = Files.createTempDirectory("anitube-hist-bad-").toFile()
        try {
            val file = File(dir, "history.json")
            file.writeText("not json")
            val store = HistoryStore(file)
            assertTrue(store.entries.value.isEmpty())
            assertTrue(File(dir, "history.json.bad").exists())
            assertFalse(file.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `near end matches 10 percent and 3 minutes rule`() {
        assertTrue(HistoryStore.nearEnd(1280.0, 1400.0)) // 120s left (< 180s), 91.4% (>= 90%)
        assertFalse(HistoryStore.nearEnd(1200.0, 1400.0)) // 200s left (> 180s)
        assertFalse(HistoryStore.nearEnd(1000.0, 1400.0)) // 71% (< 90%)
        assertFalse(HistoryStore.nearEnd(0.0, 0.0))
    }

    @Test
    fun `session serialization and irrelevant cookies`() {
        val dir = Files.createTempDirectory("anitube-sess-").toFile()
        try {
            val file = File(dir, "session.json")
            val store = SessionStore(file)
            val session = Session(
                name = "andriy",
                profile = "https://anitube.in.ua/user/andriy/",
                userAgent = "Mozilla/5.0 (test)",
                cookies = listOf(Cookie("PHPSESSID", "abc")),
            )
            store.save(session)
            val reloaded = SessionStore(file)
            assertNotNull(reloaded.session.value)
            assertEquals("andriy", reloaded.session.value!!.name)
            assertEquals("abc", reloaded.session.value!!.cookies[0].value)
            reloaded.forget()
            assertNull(reloaded.session.value)
            assertFalse(file.exists())
        } finally {
            dir.deleteRecursively()
        }

        for (name in listOf("_ga", "_ga_ZVBHZVEFPN", "_gid", "__cf_bm", "cf_clearance")) {
            assertTrue(Session.isIrrelevantCookie(name))
        }
        for (name in listOf("dle_user_id", "dle_password", "PHPSESSID", "cfdomain", "gadget")) {
            assertFalse(Session.isIrrelevantCookie(name))
        }
        val parsed = Session.parseCookieString("_ga=1; dle_user_id=42; cf_clearance=xyz; PHPSESSID=abc")
        assertEquals(listOf(Cookie("dle_user_id", "42"), Cookie("PHPSESSID", "abc")), parsed)
    }

    @Test
    fun `vtt shifter adjusts timestamps cleanly`() {
        val input = """
            WEBVTT

            00:01.000 --> 00:03.500
            Привіт

            00:01:02.000 --> 00:01:05.250 align:start
            Світ
        """.trimIndent()
        val shifted = VttShifter.shift(input, 66L)
        assertTrue(shifted.contains("00:00:01.066 --> 00:00:03.566"))
        assertTrue(shifted.contains("00:01:02.066 --> 00:01:05.316 align:start"))
        val clamped = VttShifter.shift("00:00.500 --> 00:02.000", -1000L)
        assertEquals("00:00:00.000 --> 00:00:01.000", clamped)
    }

    @Test
    fun `mark previous watched and import export merge zig history`() {
        val dir = Files.createTempDirectory("anitube-import-").toFile()
        try {
            val store = HistoryStore(File(dir, "history.json"))
            val eps = listOf(
                Episode("1 серія", "https://ashdi.vip/vod/1"),
                Episode("2 серія", "https://ashdi.vip/vod/2"),
                Episode("3 серія", "https://ashdi.vip/vod/3"),
                Episode("4 серія", "https://ashdi.vip/vod/4"),
            )
            store.started("https://anitube.in.ua/a.html", "Аніме А", "https://poster/a.jpg", listOf("ОЗВ"), eps[0], 4, 100L)
            store.markPreviousWatched("https://anitube.in.ua/a.html", "Аніме А", "https://poster/a.jpg", listOf("ОЗВ"), eps, 3, 150L)
            val entry = store.get("https://anitube.in.ua/a.html")!!
            assertEquals(listOf("1 серія", "2 серія", "3 серія"), entry.watched)

            val zigExport = """
                {"anime":[
                  {"url":"https://anitube.in.ua/a.html","title":"Аніме А (Zig)","updated":200,"total":4,"group":["ОЗВ"],"resume":{"title":"4 серія","url":"https://ashdi.vip/vod/4","position":42.0,"duration":1400.0},"watched":["3 серія","4 серія"]},
                  {"url":"https://anitube.in.ua/b.html","title":"Аніме Б","updated":50,"total":12,"group":["СУБ"],"resume":{"title":"1 серія","url":"u","position":null,"duration":null},"watched":["1 серія"]}
                ]}
            """.trimIndent()
            val importedCount = store.importJson(zigExport)
            assertEquals(2, importedCount)
            assertEquals(2, store.entries.value.size)

            val mergedA = store.get("https://anitube.in.ua/a.html")!!
            assertEquals("Аніме А (Zig)", mergedA.title)
            assertEquals("https://poster/a.jpg", mergedA.posterUrl)
            assertEquals(listOf("1 серія", "2 серія", "3 серія", "4 серія"), mergedA.watched)
            assertEquals(42.0, mergedA.resume.position!!, 0.01)

            val exported = store.exportJson()
            val store2 = HistoryStore(File(dir, "history2.json"))
            assertEquals(2, store2.importJson(exported))
            assertEquals(2, store2.entries.value.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `bookmark store round trip and episode snapshot`() {
        val dir = Files.createTempDirectory("anitube-bm-").toFile()
        try {
            val file = File(dir, "bookmarks.json")
            val store = BookmarkStore(file)
            store.setStatus(
                url = "https://anitube.in.ua/1.html",
                title = "Тайтл 1",
                posterUrl = "https://p/1.jpg",
                status = BookmarkStatus.WATCHING,
                episodeCount = 5,
                lastEpisodeTitle = "5 серія",
                nowSeconds = 100L,
            )
            store.updateEpisodeSnapshot("https://anitube.in.ua/1.html", 6, "6 серія")

            val reloaded = BookmarkStore(file)
            assertEquals(1, reloaded.entries.value.size)
            val b = reloaded.get("https://anitube.in.ua/1.html")!!
            assertEquals(BookmarkStatus.WATCHING, b.status)
            assertEquals(6, b.lastKnownEpisodes)
            assertEquals("6 серія", b.lastEpisodeTitle)
            reloaded.remove("https://anitube.in.ua/1.html")
            assertTrue(reloaded.entries.value.isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
