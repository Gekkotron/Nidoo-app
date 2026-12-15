package com.gekkotron.nidoo.flows

import com.gekkotron.nidoo.transport.HttpPostResult
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HttpFlowsClientTest {
    private val posts = mutableListOf<Pair<String, String>>()
    private var answer: HttpPostResult = HttpPostResult.Response(204, emptyMap())

    private fun client(base: String? = "http://192.168.1.91:8081", post: (suspend (String, String) -> HttpPostResult)? = null) =
        HttpFlowsClient(baseUrl = { base }, post = post ?: { url, json -> posts += url to json; answer })

    @Test
    fun `enabling posts the json body to the flow's enabled route`(): Unit = runBlocking {
        assertTrue(client().setEnabled("night", true).isSuccess)
        assertEquals("http://192.168.1.91:8081/api/v1/flows/night/enabled" to """{"enabled":true}""", posts.single())
    }

    @Test
    fun `setWakeUp posts hour minute and days to the wake-up route`(): Unit = runBlocking {
        assertTrue(client().setWakeUp("wake-up-1", 6, 15, listOf(1, 5)).isSuccess)
        assertEquals(
            "http://192.168.1.91:8081/api/v1/flows/wake-up-1/wake-up" to """{"hour":6,"minute":15,"days":[1,5]}""",
            posts.single(),
        )
    }

    @Test
    fun `setWakeUp answered 404 is a FlowsHttpError`(): Unit = runBlocking {
        answer = HttpPostResult.Response(404, emptyMap())
        val e = assertIs<FlowsHttpError>(client().setWakeUp("w", 6, 15, listOf(1)).exceptionOrNull())
        assertEquals(404, e.status)
    }

    @Test
    fun `disabling posts enabled false`(): Unit = runBlocking {
        assertTrue(client().setEnabled("night", false).isSuccess)
        assertEquals("""{"enabled":false}""", posts.single().second)
    }

    @Test
    fun `flow id is url encoded and base url trailing slash is not doubled`(): Unit = runBlocking {
        client("http://192.168.1.91:8081/").setEnabled("evening light/dim", true)
        assertEquals("http://192.168.1.91:8081/api/v1/flows/evening%20light%2Fdim/enabled", posts.single().first)
    }

    @Test
    fun `a non 2xx answer is a FlowsHttpError carrying the status`(): Unit = runBlocking {
        answer = HttpPostResult.Response(404, emptyMap())
        val e = assertIs<FlowsHttpError>(client().setEnabled("night", true).exceptionOrNull())
        assertEquals(404, e.status)
    }

    @Test
    fun `not allowed and unavailable are failures`(): Unit = runBlocking {
        answer = HttpPostResult.NotAllowed
        assertTrue(client().setEnabled("night", true).isFailure)
        answer = HttpPostResult.Unavailable("no route")
        assertTrue(client().setEnabled("night", true).isFailure)
    }

    @Test
    fun `no base url fails without posting`(): Unit = runBlocking {
        assertTrue(client(base = null).setEnabled("night", true).isFailure)
        assertTrue(posts.isEmpty())
    }

    @Test
    fun `a thrown io exception is a failure`(): Unit = runBlocking {
        val r = client(post = { _, _ -> throw IOException("boom") }).setEnabled("night", true)
        assertIs<IOException>(r.exceptionOrNull())
    }

    @Test
    fun `cancellation propagates`() {
        assertFailsWith<CancellationException> {
            runBlocking { client(post = { _, _ -> throw CancellationException("stop") }).setEnabled("night", true) }
        }
    }

    @Test
    fun `run posts to the run route`(): Unit = runBlocking {
        answer = HttpPostResult.Response(202, emptyMap())
        assertTrue(client("http://hub:8090").run("a b").isSuccess)
        assertEquals("http://hub:8090/api/v1/flows/a%20b/run" to "{}", posts.single())
    }

    @Test
    fun `run maps 202 to success and 422 to FlowsHttpError`(): Unit = runBlocking {
        answer = HttpPostResult.Response(202, emptyMap())
        assertTrue(client().run("a").isSuccess)
        answer = HttpPostResult.Response(422, emptyMap())
        assertEquals(422, (client().run("a").exceptionOrNull() as FlowsHttpError).status)
        answer = HttpPostResult.NotAllowed
        assertTrue(client().run("a").isFailure)
        answer = HttpPostResult.Unavailable("x")
        assertTrue(client().run("a").isFailure)
    }

    @Test
    fun `setLabels posts the label ids to the flow's labels route`(): Unit = runBlocking {
        answer = HttpPostResult.Response(200, emptyMap(), """{"id":"heat"}""")
        assertTrue(client().setLabels("heat", listOf("winter", "holidays")).isSuccess)
        assertEquals(
            "http://192.168.1.91:8081/api/v1/flows/heat/labels" to """{"labels":["winter","holidays"]}""",
            posts.single(),
        )
    }

    @Test
    fun `setLabels answered 422 or 404 is a FlowsHttpError`(): Unit = runBlocking {
        answer = HttpPostResult.Response(404, emptyMap())
        assertEquals(404, (client().setLabels("heat", emptyList()).exceptionOrNull() as FlowsHttpError).status)
        answer = HttpPostResult.Response(422, emptyMap())
        assertEquals(422, (client().setLabels("heat", emptyList()).exceptionOrNull() as FlowsHttpError).status)
    }

    @Test
    fun `switchLabel posts the action and reads the hub's answer`(): Unit = runBlocking {
        answer = HttpPostResult.Response(
            200,
            emptyMap(),
            """{"label":"ete","action":"pick","enabled":["cool"],"disabled":["heat","heat2"],"skipped":[{"id":"old","name":"Old heater","reason":"invalid"}]}""",
        )
        val result = client().switchLabel("été x", LabelAction.Pick).getOrThrow()
        assertEquals("http://192.168.1.91:8081/api/v1/flow-labels/%C3%A9t%C3%A9%20x/switch" to """{"action":"pick"}""", posts.single())
        assertEquals(
            LabelSwitchResult("ete", "pick", listOf("cool"), listOf("heat", "heat2"), listOf(SkippedFlow("old", "Old heater", "invalid"))),
            result,
        )
    }

    @Test
    fun `switchLabel with an unreadable answer still succeeds, with nothing listed`(): Unit = runBlocking {
        answer = HttpPostResult.Response(200, emptyMap(), "")
        assertEquals(LabelSwitchResult("ete", "off"), client().switchLabel("ete", LabelAction.Off).getOrThrow())
    }

    @Test
    fun `switchLabel answered 422 is a FlowsHttpError`(): Unit = runBlocking {
        answer = HttpPostResult.Response(422, emptyMap())
        assertEquals(422, (client().switchLabel("ete", LabelAction.On).exceptionOrNull() as FlowsHttpError).status)
        assertEquals("""{"action":"on"}""", posts.single().second)
    }

    @Test
    fun `setArea posts the room id to the flow's area route`(): Unit = runBlocking {
        answer = HttpPostResult.Response(200, emptyMap(), """{"id":"heat"}""")
        assertTrue(client().setArea("heat", "living room").isSuccess)
        assertEquals("http://192.168.1.91:8081/api/v1/flows/heat/area" to """{"area":"living room"}""", posts.single())
    }

    @Test
    fun `setArea with no room sends an explicit null`(): Unit = runBlocking {
        assertTrue(client().setArea("heat", null).isSuccess)
        assertEquals("""{"area":null}""", posts.single().second)
    }

    @Test
    fun `setArea answered 404 or 422 is a FlowsHttpError`(): Unit = runBlocking {
        answer = HttpPostResult.Response(404, emptyMap())
        assertEquals(404, (client().setArea("heat", "kitchen").exceptionOrNull() as FlowsHttpError).status)
        answer = HttpPostResult.Response(422, emptyMap())
        assertEquals(422, (client().setArea("heat", "ghost").exceptionOrNull() as FlowsHttpError).status)
    }

    @Test
    fun `rename posts the new name to the flow's name route`(): Unit = runBlocking {
        answer = HttpPostResult.Response(200, emptyMap(), """{"id":"wake-up-1"}""")
        assertTrue(client().rename("wake-up-1", "Weekdays \"early\"").isSuccess)
        assertEquals(
            "http://192.168.1.91:8081/api/v1/flows/wake-up-1/name" to """{"name":"Weekdays \"early\""}""",
            posts.single(),
        )
    }

    @Test
    fun `rename answered 404 or 422 is a FlowsHttpError`(): Unit = runBlocking {
        answer = HttpPostResult.Response(404, emptyMap())
        assertEquals(404, assertIs<FlowsHttpError>(client().rename("w", "Early").exceptionOrNull()).status)
        answer = HttpPostResult.Response(422, emptyMap())
        assertEquals(422, assertIs<FlowsHttpError>(client().rename("w", "").exceptionOrNull()).status)
    }
}
