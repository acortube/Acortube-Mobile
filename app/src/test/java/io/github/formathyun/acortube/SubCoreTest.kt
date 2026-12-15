package io.github.formathyun.acortube

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubCoreTest {

    @Test
    fun classifiesChannelAndPlaylistLinks() {
        assertEquals("channel" to "https://www.youtube.com/@NASA/videos", SubCore.classify("https://www.youtube.com/@NASA"))
        assertEquals("channel" to "https://www.youtube.com/@NASA/videos", SubCore.classify("youtube.com/@NASA/featured"))
        assertEquals("channel" to "https://www.youtube.com/@NASA/shorts", SubCore.classify("https://m.youtube.com/@NASA/shorts/"))
        assertEquals(
            "channel" to "https://www.youtube.com/channel/UC123/videos",
            SubCore.classify("https://www.youtube.com/channel/UC123"),
        )
        assertEquals(
            "playlist" to "https://www.youtube.com/playlist?list=PLabc",
            SubCore.classify("https://www.youtube.com/watch?v=x&list=PLabc&index=2"),
        )
        assertEquals(
            "playlist" to "https://www.youtube.com/playlist?list=PLabc",
            SubCore.classify("https://music.youtube.com/playlist?list=PLabc"),
        )
    }

    @Test
    fun rejectsVideosMixesAndOtherSites() {
        assertNull(SubCore.classify("https://www.youtube.com/watch?v=abc").first)
        assertNull(SubCore.classify("https://youtu.be/abc").first)
        assertNull(SubCore.classify("https://www.youtube.com/watch?v=a&list=RDabc").first)
        assertNull(SubCore.classify("https://www.youtube.com/playlist?list=WL").first)
        assertNull(SubCore.classify("https://example.com/@NASA").first)
        assertNull(SubCore.classify("").first)
    }

    private val channelJson = """
        {"title": "NASA - Videos", "entries": [
          {"id": "n3", "title": "Newest", "url": "https://www.youtube.com/watch?v=n3"},
          {"id": "s1", "title": "A short", "url": "https://www.youtube.com/shorts/s1"},
          {"id": "l1", "title": "Upcoming", "url": "https://www.youtube.com/watch?v=l1", "live_status": "is_upcoming"},
          {"id": "w1", "title": "Was live", "url": "https://www.youtube.com/watch?v=w1", "live_status": "was_live"},
          {"id": "p1", "title": "[Private video]", "url": "https://www.youtube.com/watch?v=p1"},
          {"id": "n2", "title": "Middle"},
          {"id": "n1", "title": "Oldest", "url": "https://www.youtube.com/watch?v=n1"}
        ]}
    """.trimIndent()

    @Test
    fun parsesEntriesAndCleansTitle() {
        val (title, entries) = SubCore.parseEntries(JSONObject(channelJson))
        assertEquals("NASA", title)
        assertEquals(listOf("n3", "s1", "l1", "w1", "n2", "n1"), entries.map { it.id })
        assertTrue(entries.first { it.id == "s1" }.isShort)
        assertEquals("https://www.youtube.com/watch?v=n2", entries.first { it.id == "n2" }.url)
    }

    @Test
    fun firstCheckFollowsInitialMode() {
        val (_, entries) = SubCore.parseEntries(JSONObject(channelJson))
        val base = Subscription(url = "u", kind = "channel")

        val (future, f) = SubCore.selectNew(base, entries)
        assertTrue(future.isEmpty())
        assertTrue(f.initialized)
        // 아직 시작 안 한 라이브는 '본 것'으로 기록하지 않는다
        assertEquals(setOf("n3", "s1", "w1", "n2", "n1"), f.seen.toSet())

        val (recent, _) = SubCore.selectNew(base.copy(initial = SubCore.INITIAL_RECENT), entries)
        // 쇼츠·라이브 빼고 최근 것들, 받는 순서는 오래된 것부터
        assertEquals(listOf("n1", "n2", "n3"), recent.map { it.id })

        val (all, _) = SubCore.selectNew(
            base.copy(initial = SubCore.INITIAL_ALL, skipShorts = false, skipLive = false), entries,
        )
        assertEquals(listOf("n1", "n2", "w1", "s1", "n3"), all.map { it.id })
    }

    @Test
    fun laterChecksOnlyPickUnseenVideos() {
        val sub = Subscription(url = "u", kind = "channel", initialized = true, seen = listOf("n1", "n2"))
        val entries = listOf(
            FoundEntry("n4", "https://www.youtube.com/watch?v=n4", "4"),
            FoundEntry("n3", "https://www.youtube.com/watch?v=n3", "3"),
            FoundEntry("n2", "https://www.youtube.com/watch?v=n2", "2"),
        )
        val (picked, updated) = SubCore.selectNew(sub, entries)
        assertEquals(listOf("n3", "n4"), picked.map { it.id })
        val (again, _) = SubCore.selectNew(updated, entries)
        assertTrue(again.isEmpty())
    }

    @Test
    fun playlistRecentTakesTheEnd() {
        val entries = (1..8).map { FoundEntry("v$it", "https://www.youtube.com/watch?v=v$it", "$it") }
        val sub = Subscription(url = "u", kind = "playlist", initial = SubCore.INITIAL_RECENT)
        val (picked, _) = SubCore.selectNew(sub, entries)
        assertEquals(listOf("v4", "v5", "v6", "v7", "v8"), picked.map { it.id })
    }

    @Test
    fun seenListIsCapped() {
        val sub = Subscription(url = "u", kind = "playlist", initialized = true, seen = (1..SubCore.SEEN_LIMIT).map { "old$it" })
        val (_, updated) = SubCore.selectNew(sub, listOf(FoundEntry("new", "x", "new")))
        assertEquals(SubCore.SEEN_LIMIT, updated.seen.size)
        assertEquals("new", updated.seen.last())
    }

    @Test
    fun subscriptionJsonRoundTrip() {
        val sub = Subscription(
            url = "https://www.youtube.com/@NASA/videos", kind = "channel", title = "NASA",
            options = DownloadOptions(mode = "audio", audioFormat = "m4a"),
            seen = listOf("a", "b"), lastNew = 2, lastError = "x",
        )
        val back = Subscription.fromJson(JSONObject(sub.toJson().toString()))
        assertEquals(sub, back)
        assertEquals("NASA", back.folderName())
    }

    @Test
    fun channelCheckOnlyReadsRecentVideos() {
        val a = SubCore.checkArgs(Subscription(url = "u", kind = "channel"))
        assertEquals(SubCore.CHANNEL_RECENT.toString(), a[a.indexOf("--playlist-end") + 1])
        assertTrue("--flat-playlist" in a)
        assertTrue("--playlist-end" !in SubCore.checkArgs(Subscription(url = "u", kind = "playlist")))
    }
}
