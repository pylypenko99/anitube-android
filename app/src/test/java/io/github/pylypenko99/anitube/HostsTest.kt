package io.github.pylypenko99.anitube

import io.github.pylypenko99.anitube.data.SiteException
import io.github.pylypenko99.anitube.data.hosts.AshdiHost
import io.github.pylypenko99.anitube.data.hosts.FenixHost
import io.github.pylypenko99.anitube.data.hosts.FourSharedHost
import io.github.pylypenko99.anitube.data.hosts.GdriveHost
import io.github.pylypenko99.anitube.data.hosts.Hosts
import io.github.pylypenko99.anitube.data.hosts.MegaHost
import io.github.pylypenko99.anitube.data.hosts.MonstroHost
import io.github.pylypenko99.anitube.data.hosts.MoonHost
import io.github.pylypenko99.anitube.data.hosts.Mp4UploadHost
import io.github.pylypenko99.anitube.data.hosts.PeerTubeHost
import io.github.pylypenko99.anitube.data.hosts.SibnetHost
import io.github.pylypenko99.anitube.data.hosts.TortugaHost
import io.github.pylypenko99.anitube.data.hosts.UfdubHost
import io.github.pylypenko99.anitube.data.hosts.UnimayHost
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun fixture(name: String): String =
    requireNotNull(object {}.javaClass.classLoader?.getResourceAsStream("fixtures/$name")) {
        "Missing fixture $name"
    }.bufferedReader().use { it.readText() }

private fun hexToBytes(hex: String): ByteArray =
    ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

class HostsTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun `host is matched by domain and subdomains`() {
        assertEquals(Hosts.Host.ASHDI, Hosts.hostOf("https://ashdi.vip/vod/294356"))
        assertEquals(Hosts.Host.ASHDI, Hosts.hostOf("https://cdn.ashdi.vip/vod/1"))
        assertNull(Hosts.hostOf("https://notashdi.vip/vod/1"))
        assertNull(Hosts.hostOf("https://example.com/?u=https://ashdi.vip/"))
        assertNull(Hosts.hostOf("ashdi.vip/vod/1"))
        assertEquals(
            Hosts.Host.PEER_TUBE,
            Hosts.hostOf("https://peertube.in.ua/videos/embed/eaRtWbc1AjSYv6u77fQN88"),
        )
        assertEquals("домен припарковано, відео більше немає", Hosts.dead("https://sblona.com/x"))
        assertNull(Hosts.dead("https://ashdi.vip/vod/1"))
    }

    @Test
    fun `playerjs list and best quality`() {
        val list = Hosts.playerjsList("[360p] https://x/a , [1080p]https://x/c,[720p] https://x/b, https://x/d")
        assertEquals(4, list.size)
        assertEquals("1080p", list[1].label)
        assertEquals("https://x/d", list[3].url)
        assertEquals("https://x/c", Hosts.bestQuality(list))
        assertEquals("https://x/a", Hosts.bestQuality(list.take(1)))
        assertNull(Hosts.bestQuality(emptyList()))
    }

    @Test
    fun `ashdi gives hls url`() {
        val stream = AshdiHost.parseHtml(fixture("ashdi.html"))!!
        assertEquals(
            "https://ashdi.vip/video09/1/new/bagryana_maska/s01/s01ep01_294356/hls/DK6Xi3WMjuRZmhH+Bow=/index.m3u8",
            stream.url,
        )
    }

    @Test
    fun `moon gives hls url and decodes js vars`() {
        val stream = MoonHost.parse(fixture("moon.html"))
        assertEquals(
            "https://s.moonanime.net/content/stream/anime/36/oy5xmvaxl4ehp2/hls/video:rh_sub_psyren_s01e01_s1_e1_x_55520/hls:manifest.m3u8?expires=1794255987&b=0af37b1e6e&sig=d08f38c4ef2cc8a2",
            stream.url,
        )
        assertEquals(0, stream.subtitles.size)

        val script = """
            function _0xd(e){var k="ab";return e}
            var rawVideo = _0xd("OlNRWlESPAo=");
            var rawSubtitle = "[Укр]https://x.test/a.vtt";
            var empty = ""
        """.trimIndent()
        val fn = MoonHost.keyFunction(script)!!
        assertEquals("_0xd", fn.name)
        assertEquals("ab", fn.key)
        assertEquals("[1080p]h", MoonHost.jsVar(script, "rawVideo", fn.name, fn.key))
        assertEquals("[Укр]https://x.test/a.vtt", MoonHost.jsVar(script, "rawSubtitle", fn.name, fn.key))
        assertEquals("", MoonHost.jsVar(script, "empty", fn.name, fn.key))
        assertNull(MoonHost.jsVar(script, "missing", fn.name, fn.key))
    }

    @Test
    fun `fenix claims tokens tracks and subtitles`() {
        val c = FenixHost.claims(
            "https://fenixplay.xyz/vod/eyJ0Ijoidm9kIiwicyI6ImJhaHJ5YW5hLW1hc2thIiwiZSI6MSwidiI6InR2IiwibCI6Ilx1MDQxZVx1MDQ0MFx1MDQzOFx1MDQzM1x1MDQ1Nlx1MDQzZFx1MDQzMFx1MDQzYiJ9.YEBJE2R8KV0UqsHmg-6MdFkMapFICszzwgbBcDTFVHQ",
        )!!
        assertEquals(1L, c.episode)
        assertEquals("tv", c.edition)
        assertEquals("Оригінал", c.label)
        assertNull(FenixHost.claims("https://fenixplay.xyz/vod/not-base64.sig"))

        val access = FenixHost.accessOf(fixture("fenix.html"))!!
        assertEquals("https://media.fenixplay.xyz", access.mediaOrigin)
        assertEquals("krislo-tank", access.slug)
        assertTrue(access.mediaToken.startsWith("eyJ"))
        assertTrue(access.playbackToken.startsWith("eyJ"))

        val testAccess = FenixHost.Access(
            mediaOrigin = "https://media.fenixplay.xyz",
            mediaToken = "JWT",
            slug = "ranma-1-2-sezon-3",
            playbackToken = "PB",
        )
        val epObj = json.parseToJsonElement(fixture("fenix_episode.json")).jsonObject["episode"]!!.jsonObject

        val fanvox = FenixHost.stream(epObj, "FanVoxUa", testAccess)!!
        assertTrue(fanvox.url.contains("/ep001/audio/8cc303e4b7eb40fa8f84469111ae4117_stream_1/"))
        assertTrue(fanvox.url.endsWith("&token=JWT"))
        assertTrue(fanvox.subtitles.isEmpty())

        val kaizoku = FenixHost.stream(epObj, "Clan Kaizoku", testAccess)!!
        assertEquals(1, kaizoku.subtitles.size)
        assertTrue(kaizoku.subtitles[0].contains("/01_uk.vtt?"))
        assertTrue(kaizoku.subtitles[0].endsWith("&token=JWT"))
        assertEquals(66L, kaizoku.subtitleDelayMs)

        val orig = FenixHost.stream(epObj, "Оригінал", testAccess)!!
        assertTrue(orig.url.contains("/ep001/releases/"))
        assertEquals(1, orig.subtitles.size)
        assertTrue(orig.subtitles[0].contains("import_33348ca1-be03-45ad-95cf-4b35aece893b/subtitles/00_uk.vtt"))
        assertEquals(66L, orig.subtitleDelayMs)

        val fallback = FenixHost.stream(epObj, "Немає такої", testAccess)!!
        assertTrue(fallback.url.contains("/ep001/audio/6a03de0e14dc4529889e47e7669505cc_stream_1/"))

        assertEquals(
            "https://media.fenixplay.xyz/a/master.m3u8?token=JWT",
            FenixHost.authorize("https://media.fenixplay.xyz/a/master.m3u8", testAccess),
        )
        assertEquals(
            "https://media.fenixplay.xyz.evil/a.m3u8",
            FenixHost.authorize("https://media.fenixplay.xyz.evil/a.m3u8", testAccess),
        )
        assertEquals(
            "https://fenixmedia-backup.b-cdn.net/a.m3u8?v=1",
            FenixHost.authorize("https://fenixmedia-backup.b-cdn.net/a.m3u8?v=1", testAccess),
        )
    }

    @Test
    fun `tortuga stream subtitles and removed video`() {
        val stream = TortugaHost.parse(fixture("tortuga.html"))
        assertEquals(
            "https://calypso.tortuga.tw/t/Rujg6xejg4VogXs4FcNjaEMdWTPJRlSlIYxXnV1zDLeDA1mwoAZUuPX6ibNycowZ0blsNzVVcPDngDxWV4A9jT2T0TGnA9rXz38/CnOIHsGV4jXjzY6zJIE0vZY-bIAIuBa08S3Ck1Dy4s2_Q29swo_QqUysM4fts7Ow7xzjq-A9z__FXz3lyd7PjzSHcZA/index.m3u8",
            stream.url,
        )
        assertEquals(0, stream.subtitles.size)

        val subStream = TortugaHost.parse(fixture("tortuga_subtitles.html"))
        assertTrue(subStream.url.endsWith("/index.m3u8"))
        assertEquals(listOf("https://tortuga.tw/player/subtitle/103821_ua.vtt"), subStream.subtitles)

        val err = runCatching {
            TortugaHost.parse("""<center style="color:#31c469">File not found</center>""")
        }.exceptionOrNull()
        assertTrue(err is SiteException)
        assertEquals("відео видалено з хостингу", err!!.message)

        val fields = TortugaHost.stringFields("""{ id:"v1", n: 3, ok:true, skin:'dark', file:"a,b}" }) rest""")
        assertEquals(3, fields.size)
        assertEquals("id", fields[0].key)
        assertEquals("v1", fields[0].value)
        assertEquals("skin", fields[1].key)
        assertEquals("dark", fields[1].value)
        assertEquals("file", fields[2].key)
        assertEquals("a,b}", fields[2].value)
    }

    @Test
    fun `monstro secvideo best quality and videoId`() {
        assertEquals("696010", MonstroHost.videoId("https://monstro.online/embed/696010/"))
        assertNull(MonstroHost.videoId("https://monstro.online/embed/abc/"))
        val stream = MonstroHost.parseHtml(fixture("secvideo.html"))!!
        assertEquals(
            "https://www.secvideo1.online/get_file/11/ae8a4366103d3587d93c9d2d746c321e4c7324111d/696000/696756/696756.mp4/",
            stream.url,
        )
    }

    @Test
    fun `mega links ranges errors and aes ctr test vector`() {
        val parsed = MegaHost.link("https://mega.nz/embed/xmwyjZwS#24X7aXx8UNqGY3eOFmtGrjMfenzD3nsB6ywSYewytXU")!!
        assertEquals("xmwyjZwS", parsed.handle)
        val old = MegaHost.link("https://mega.nz/#!xmwyjZwS!24X7aXx8UNqGY3eOFmtGrjMfenzD3nsB6ywSYewytXU")!!
        assertEquals(parsed.handle, old.handle)
        assertArrayEquals(parsed.key.aes, old.key.aes)
        assertArrayEquals(parsed.key.iv, old.key.iv)
        assertNull(MegaHost.link("https://mega.nz/embed/xmwyjZwS"))
        assertNull(MegaHost.link("https://mega.nz/embed/xmwyjZwS#short"))

        assertEquals(MegaHost.ByteRange(0, 999), MegaHost.byteRange("bytes=0-", 1000))
        assertEquals(MegaHost.ByteRange(100, 199), MegaHost.byteRange("bytes=100-199", 1000))
        assertEquals(MegaHost.ByteRange(900, 999), MegaHost.byteRange("bytes=900-5000", 1000))
        assertEquals(MegaHost.ByteRange(900, 999), MegaHost.byteRange("bytes=-100", 1000))
        assertEquals(MegaHost.ByteRange(0, 999), MegaHost.byteRange("bytes=-5000", 1000))
        assertNull(MegaHost.byteRange("bytes=1000-", 1000))
        assertNull(MegaHost.byteRange("bytes=5-1", 1000))
        assertNull(MegaHost.byteRange("bytes=0-", 0))
        assertNull(MegaHost.byteRange("items=0-1", 1000))

        val err9 = runCatching { MegaHost.download("[-9]") }.exceptionOrNull()
        assertEquals("файл видалено або посилання недійсне", err9!!.message)
        val err17 = runCatching { MegaHost.download("-17") }.exceptionOrNull()
        assertEquals("вичерпано ліміт завантаження MEGA, спробуйте пізніше", err17!!.message)

        val dl = MegaHost.download("""[{"s": 42, "g": "https://gfs.userstorage.mega.co.nz/dl/x"}]""")
        assertEquals("https://gfs.userstorage.mega.co.nz/dl/x", dl.url)
        assertEquals(42L, dl.size)

        // Known AES-128-CTR vector from mega.zig: 16 bytes of 0x2a, zero IV
        val fileKey = MegaHost.FileKey(
            aes = ByteArray(16) { 0x2a.toByte() },
            iv = ByteArray(16),
        )
        val data = ByteArray(64)
        fileKey.cipher(0L).apply(data)
        val expected = hexToBytes(
            "0f9aa26d2d58fd7c063b32e804de35053558e62b10c129c216684cf194c4d057" +
                "f122099e57cbd04fe3fff1e910a2ac9aaefcebcb06d01787a77f37f77763ae05",
        )
        assertArrayEquals(expected, data)

        val tail = ByteArray(32)
        fileKey.cipher(8L).apply(tail)
        val expectedTail = hexToBytes("063b32e804de35053558e62b10c129c216684cf194c4d057f122099e57cbd04f")
        assertArrayEquals(expectedTail, tail)
    }

    @Test
    fun `mp4upload 4shared sibnet gdrive ufdub unimay`() {
        val mp4 = Mp4UploadHost.parseHtml(fixture("mp4upload.html"))
        assertEquals(
            "https://a4.mp4upload.com:183/d/xkx3cqnlz3b4quuog2sb4p2xcjbcillnxzq7ayx73yezs2xpa2ayayoaae2b64mqbu6f2u22/video.mp4",
            mp4.url,
        )
        assertEquals("https://www.mp4upload.com/", mp4.headers["Referer"])
        val mp4Del = runCatching { Mp4UploadHost.parseHtml("File was deleted") }.exceptionOrNull()
        assertEquals("файл видалено з хостингу", mp4Del!!.message)

        val four = FourSharedHost.parseHtml(fixture("4shared.html"))
        assertTrue(four.url.startsWith("https://dc570.4shared.com/img/XS8nbwSMea/"))
        assertTrue(four.url.endsWith("/preview.mp4"))
        val fourErr = runCatching {
            FourSharedHost.parseHtml("""<body><div class="error4shared">Missing</div></body>""")
        }.exceptionOrNull()
        assertEquals("файл видалено з хостингу", fourErr!!.message)

        assertEquals(
            "/v/abc123/1234.mp4",
            SibnetHost.parseHtml("""player.src([{src: "/v/abc123/1234.mp4", type: "video/mp4"}])"""),
        )
        assertNull(SibnetHost.parseHtml("""player.src([{src: "/v/abc", type: "video/mp4"}])"""))

        assertEquals(
            "1ijMTPplqF-_Hpdf6Mgb3sDKI_AJeitg9",
            GdriveHost.fileId("https://drive.google.com/file/d/1ijMTPplqF-_Hpdf6Mgb3sDKI_AJeitg9/preview"),
        )
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1ijMTPplqF&export=download&confirm=t",
            GdriveHost.downloadUrl("1ijMTPplqF"),
        )

        val ufdub = UfdubHost.parseHtml(fixture("ufdub.html"))!!
        assertEquals(14, ufdub.size)
        assertEquals("Серія 1", ufdub[0].title)
        assertEquals(
            "https://ufdub.com/video/VIDEOS.php?ID=2281&TAB=Основа&Seriya=Серія 1&POS=1",
            ufdub[0].url,
        )
        assertEquals("OVA 2", ufdub[13].title)
        assertEquals(
            0,
            UfdubHost.parseHtml("var a = [['Назва','mp4'],['Інша','mp4','https://x/1']];")!!.size,
        )

        assertEquals(
            "c0fba9d2-a810-478e-bac8-d744b85f1585",
            UnimayHost.uuid("https://api.unimay.media/api/player/anitube/c0fba9d2-a810-478e-bac8-d744b85f1585"),
        )
        val uniErr = runCatching { UnimayHost.parseHtml(fixture("unimay_missing.html")) }.exceptionOrNull()
        assertEquals("файл не знайдено", uniErr!!.message)
    }

    @Test
    fun `peertube muxed split audio and file fallback`() {
        val embed = Hosts.peerTubeVideo("https://peertube.in.ua/videos/embed/eaRtWbc1AjSYv6u77fQN88")!!
        assertEquals("https://peertube.in.ua", embed.origin)
        assertEquals("eaRtWbc1AjSYv6u77fQN88", embed.id)
        val watch = Hosts.peerTubeVideo("https://videos.shmalls.pw/videos/watch/qQ1D7XRUZFB8pHP4siuK4w?start=10")!!
        assertEquals("https://videos.shmalls.pw", watch.origin)
        assertEquals("qQ1D7XRUZFB8pHP4siuK4w", watch.id)

        val muxed = PeerTubeHost.variant(
            fixture("peertube_master.m3u8"),
            "https://videos.shmalls.pw/static/streaming-playlists/hls/x/master.m3u8",
        )!!
        assertEquals(
            "https://videos.shmalls.pw/static/streaming-playlists/hls/x/834a0d33-1210-4def-ab9f-47003d6e121d-1080.m3u8",
            muxed.url,
        )
        assertTrue(muxed.audio.isEmpty())

        val split = PeerTubeHost.variant(
            fixture("peertube_master_audio.m3u8"),
            "https://media.peertube.in.ua/streaming-playlists/hls/x/master.m3u8",
        )!!
        assertTrue(split.url.endsWith("db324504-0156-4d56-abc1-c84ec6fa7170-1040.m3u8"))
        assertEquals(
            listOf("https://media.peertube.in.ua/streaming-playlists/hls/x/486a01eb-2eec-4fbc-91c0-3c3fcfc40c41-0.m3u8"),
            split.audio,
        )

        val blankLines = PeerTubeHost.variant(
            "#EXTM3U\n#EXT-X-STREAM-INF:RESOLUTION=640x360\n   \nhttps://pt.example/360.m3u8\n",
            "https://pt.example/master.m3u8",
        )!!
        assertEquals("https://pt.example/360.m3u8", blankLines.url)

        val apiObj = json.parseToJsonElement(
            """{"streamingPlaylists": [], "files": [
              {"resolution": {"id": 480}, "fileUrl": "https://pt.example/480.mp4"},
              {"resolution": {"id": 1080}, "fileUrl": "https://pt.example/1080.mp4"},
              {"resolution": {"id": 720}, "fileUrl": "https://pt.example/720.mp4"}
            ]}""",
        ).jsonObject
        assertEquals("https://pt.example/1080.mp4", PeerTubeHost.bestFile(apiObj))
    }

    @Test
    fun `moon wrapped page (AES-GCM + deflate) gives hls url`() {
        val stream = MoonHost.parse(fixture("moon_v2.html"))
        assertTrue(stream.url.startsWith("https://") && stream.url.contains(".m3u8"))
    }

    @Test
    fun `mp4upload vjs10 page gives mp4 from video tag`() {
        val stream = Mp4UploadHost.parseHtml(fixture("mp4upload_v2.html"))
        assertEquals(
            "https://a3.mp4upload.com:183/d/xsxr4knlz3b4quuogssbeoswcuv3wa5ozslclwffeehdbzrcsugcempei2dickqhpev7dqip/video.mp4",
            stream.url,
        )
    }
}
