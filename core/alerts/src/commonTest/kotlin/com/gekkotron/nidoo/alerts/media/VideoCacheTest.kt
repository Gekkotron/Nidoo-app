package com.gekkotron.nidoo.alerts.media

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class VideoCacheTest {
    private val fs = FileSystem.SYSTEM
    private val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "video-cache-test-${kotlin.random.Random.nextLong().toULong()}"

    @AfterTest
    fun cleanup() {
        fs.deleteRecursively(root)
    }

    private class FakeSource : MediaSource {
        var calls = 0
        var limit: Long? = null
        var delayMs = 0L
        var answer: (String) -> Result<Media> = { Result.success(Media(ByteArray(4) { 7 }, "video/mp4")) }
        override suspend fun bytes(url: String, maxBytes: Long, onProgress: (Long, Long?) -> Unit): Result<Media> {
            calls++
            limit = maxBytes
            onProgress(2, 4)
            if (delayMs > 0) delay(delayMs)
            return answer(url)
        }
    }

    private val source = FakeSource()
    private fun dir(name: String): Path = (root / name).also { fs.createDirectories(it) }
    private fun cache(cap: Long = 1_000, dir: Path = dir("video")) = VideoCache(dir, source, capBytes = cap)

    private suspend fun VideoCache.ready(id: String, url: String) = file(id, url).toList().last().let { assertIs<VideoState.Ready>(it).path }

    private fun Path.modified() = FileSystem.SYSTEM.metadata(this).lastModifiedAtMillis!!

    @Test
    fun `a miss downloads with progress and a hit does not download again`() = runTest {
        val cache = cache()
        val states = cache.file("a1", "http://h/c.mp4").toList()
        assertEquals(VideoState.Downloading(0, null), states.first())
        assertTrue(VideoState.Downloading(2, 4) in states)
        val path = assertIs<VideoState.Ready>(states.last()).path
        assertEquals(4L, fs.metadata(path).size)
        assertEquals(VideoState.Ready(path), cache.file("a1", "http://h/c.mp4").first())
        assertEquals(1, source.calls)
    }

    @Test
    fun clipFileNameIsUnchanged() = runTest {
        val dir = dir("video-name")
        val ready = cache(dir = dir).file("a1", "http://nvr:5000/api/events/abc/clip.mp4").toList().last()
        assertEquals(VideoState.Ready(dir / "a1-f82233eb.mp4"), ready)
    }

    @Test
    fun `the clip cap is 25 MB`() = runTest {
        cache().ready("a1", "http://h/c.mp4")
        assertEquals(25L * 1024 * 1024, source.limit)
    }

    @Test
    fun `fraction is read over total and unknown without a total`() {
        assertEquals(0.5f, VideoState.Downloading(2, 4).fraction)
        assertEquals(null, VideoState.Downloading(2, null).fraction)
        assertEquals(null, VideoState.Downloading(2, 0).fraction)
    }

    @Test
    fun `a failure is reported and leaves no file behind`() = runTest {
        source.answer = { Result.failure(MediaException(MediaFailure.Gone)) }
        val dir = dir("video2")
        val last = cache(dir = dir).file("a1", "http://h/c.mp4").toList().last()
        assertEquals(VideoState.Failed(MediaFailure.Gone), last)
        assertEquals(emptyList(), fs.list(dir))
    }

    @Test
    fun `the same alert id with a new clip url plays the new clip`() = runTest {
        val cache = cache()
        val old = cache.ready("a1", "http://h/old.mp4")
        val new = cache.ready("a1", "http://h/new.mp4")
        assertNotEquals(old, new)
        assertEquals(2, source.calls)
    }

    @Test
    fun `an alert id with path characters stays inside the cache directory`() = runTest {
        val dir = dir("video3")
        val path = cache(dir = dir).ready("../../etc/x/1", "http://h/c.mp4")
        assertEquals(dir, path.parent)
        assertTrue(path.name.endsWith(".mp4"))
    }

    @Test
    fun `the least recently used clip goes first when the cap is exceeded`() = runTest {
        val dir = dir("video4")
        val cache = cache(cap = 10, dir = dir)
        val a = cache.ready("a", "http://h/a.mp4").also { setLastModified(it, 1_000) }
        val b = cache.ready("b", "http://h/b.mp4").also { setLastModified(it, 2_000) }
        // 8 bytes now; a third clip makes 12 over the cap of 10: the oldest (a) is evicted, the new one stays.
        val c = cache.ready("c", "http://h/c.mp4")
        assertFalse(fs.exists(a))
        assertTrue(fs.exists(b))
        assertTrue(fs.exists(c))
    }

    @Test
    fun `a hit refreshes the access time`() = runTest {
        val cache = cache()
        val a = cache.ready("a", "http://h/a.mp4").also { setLastModified(it, 1_000) }
        cache.ready("a", "http://h/a.mp4")
        assertTrue(a.modified() > 1_000)
    }

    @Test
    fun `clear empties the directory`() = runTest {
        val dir = dir("video5")
        val cache = cache(dir = dir)
        cache.ready("a", "http://h/a.mp4")
        cache.clear()
        assertEquals(0, fs.list(dir).size)
    }

    @Test
    fun `a store failure is reported as Failed and does not throw`() = runTest {
        // The cache directory is a regular file, so the clip cannot be written under it.
        fs.createDirectories(root)
        val notADir = root / "not-a-dir"
        fs.write(notADir) { writeUtf8("x") }
        val last = VideoCache(notADir, source).file("a1", "http://h/c.mp4").toList().last()
        assertIs<VideoState.Failed>(last)
        assertIs<MediaFailure.Unavailable>(last.failure)
    }

    @Test
    fun `two concurrent collectors of the same clip end with one complete file`() = runTest {
        source.delayMs = 100
        val cache = cache()
        val paths = (1..2).map { async { cache.ready("a1", "http://h/c.mp4") } }.awaitAll()
        assertEquals(paths[0], paths[1])
        assertEquals(listOf<Byte>(7, 7, 7, 7), fs.read(paths[0]) { readByteArray() }.toList())
        assertEquals(1, source.calls)
    }
}
