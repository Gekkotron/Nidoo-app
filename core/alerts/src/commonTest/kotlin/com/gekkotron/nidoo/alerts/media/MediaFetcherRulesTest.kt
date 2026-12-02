package com.gekkotron.nidoo.alerts.media

import com.gekkotron.nidoo.transport.HttpGetResult
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class MediaFetcherRulesTest {
    private val calls = mutableListOf<Map<String, String>>()
    private val url = "http://nvr/x.jpg"

    private fun fetcher(auth: MediaAuth? = null, vararg answers: HttpGetResult): MediaFetcher {
        val queue = answers.toMutableList()
        return MediaFetcher(get = { _, _, _, headers -> calls += headers; queue.removeAt(0) }, auth = auth)
    }

    private fun failure(r: Result<Media>): MediaFailure = (r.exceptionOrNull() as MediaException).failure

    private fun ok(status: Int) = HttpGetResult.Response(status, "b".encodeToByteArray(), "image/jpeg")

    @Test
    fun notFoundIsGone() = runTest {
        assertEquals(MediaFailure.Gone, failure(fetcher(null, ok(404)).bytes(url, 10)))
    }

    @Test
    fun goneIsGone() = runTest {
        assertEquals(MediaFailure.Gone, failure(fetcher(null, ok(410)).bytes(url, 10)))
    }

    @Test
    fun tooLargeIsUnavailable() = runTest {
        assertEquals(MediaFailure.Unavailable("too large"), failure(fetcher(null, HttpGetResult.TooLarge).bytes(url, 10)))
    }

    @Test
    fun noRouteIsNoRouteToTheMedia() = runTest {
        val r = fetcher(null, HttpGetResult.Unavailable("no route")).bytes(url, 10)
        assertEquals(MediaFailure.Unavailable("no route to the media"), failure(r))
    }

    @Test
    fun a401WithAuthRenewsOnceAndRetries() = runTest {
        val a = mapOf("Cookie" to "frigate_token=a")
        val b = mapOf("Cookie" to "frigate_token=b")
        val auth = object : MediaAuth {
            override suspend fun headersFor(url: String) = AuthHeaders.Ready(a)
            override suspend fun renew(url: String, rejected: Map<String, String>) = AuthHeaders.Ready(b)
        }
        val media = fetcher(auth, ok(401), ok(200)).bytes(url, 10).getOrThrow()
        assertEquals("image/jpeg", media.contentType)
        assertEquals(listOf(a, b), calls)
    }

    @Test
    fun a401WithoutAuthIsUnavailable() = runTest {
        assertEquals(MediaFailure.Unavailable("http 401"), failure(fetcher(null, ok(401)).bytes(url, 10)))
        assertEquals(1, calls.size)
    }
}
