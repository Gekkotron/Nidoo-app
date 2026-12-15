package com.gekkotron.nidoo.flows

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FlowsRepositoryTest {

    private class FakeClient : FlowsClient {
        val calls = mutableListOf<Pair<String, Boolean>>()
        val runs = mutableListOf<String>()
        var runGate: CompletableDeferred<Result<Unit>>? = null
        var gate: CompletableDeferred<Result<Unit>>? = null
        var result: Result<Unit> = Result.success(Unit)

        override suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> {
            calls += id to enabled
            return gate?.await() ?: result
        }

        val wakeUps = mutableListOf<List<Any>>()

        override suspend fun setWakeUp(id: String, hour: Int, minute: Int, days: List<Int>): Result<Unit> {
            wakeUps += listOf(id, hour, minute, days)
            return result
        }

        override suspend fun run(id: String): Result<Unit> {
            runs += id
            return runGate?.await() ?: result
        }

        val labelWrites = mutableListOf<Pair<String, List<String>>>()
        val switches = mutableListOf<Pair<String, LabelAction>>()
        var switchResult: Result<LabelSwitchResult>? = null

        override suspend fun setLabels(id: String, labels: List<String>): Result<Unit> {
            labelWrites += id to labels
            return result
        }

        val areaWrites = mutableListOf<Pair<String, String?>>()

        override suspend fun setArea(id: String, area: String?): Result<Unit> {
            areaWrites += id to area
            return result
        }

        val renames = mutableListOf<Pair<String, String>>()

        override suspend fun rename(id: String, name: String): Result<Unit> {
            renames += id to name
            return result
        }

        override suspend fun switchLabel(label: String, action: LabelAction): Result<LabelSwitchResult> {
            switches += label to action
            return switchResult ?: result.map { LabelSwitchResult(label, action.wire) }
        }
    }

    private fun payload(id: String, name: String = id, enabled: Boolean = true) =
        """{"id":"$id","name":"$name","enabled":$enabled}"""

    private fun TestScope.repo(client: FlowsClient = FakeClient()) =
        FlowsRepository(client, backgroundScope)

    @Test
    fun `retained message adds a flow`() = runTest {
        val r = repo()
        r.onRetained("a", payload("a", "Morning"))
        assertEquals(listOf(FlowDto("a", "Morning")), r.flows.value.flows)
    }

    @Test
    fun `flows are sorted by name case-insensitively then id`() = runTest {
        val r = repo()
        r.onRetained("z", payload("z", "alpha"))
        r.onRetained("b", payload("b", "Beta"))
        r.onRetained("a", payload("a", "Beta"))
        assertEquals(listOf("z", "a", "b"), r.flows.value.flows.map { it.id })
    }

    @Test
    fun `topic id wins over payload id`() = runTest {
        val r = repo()
        r.onRetained("topic", payload("other", "X"))
        assertEquals(listOf("topic"), r.flows.value.flows.map { it.id })
    }

    @Test
    fun `empty payload deletes the flow`() = runTest {
        val r = repo()
        r.onRetained("a", payload("a"))
        r.onRetained("a", "")
        assertTrue(r.flows.value.flows.isEmpty())
        r.onRetained("b", payload("b"))
        r.onRetained("b", null)
        assertTrue(r.flows.value.flows.isEmpty())
    }

    @Test
    fun `malformed payload is dropped and does not affect state`() = runTest {
        val r = repo()
        r.onRetained("a", payload("a"))
        val before = r.flows.value
        r.onRetained("a", "{not json")
        r.onRetained("b", """{"id":"b"}""")
        assertEquals(before, r.flows.value)
    }

    @Test
    fun `setEnabled optimistically updates then confirms on success`() = runTest {
        val client = FakeClient().apply { gate = CompletableDeferred() }
        val r = repo(client)
        r.onRetained("a", payload("a", enabled = true))
        val call = async { r.setEnabled("a", false) }
        runCurrent()
        assertFalse(r.flows.value.flows.single().enabled)
        assertEquals(setOf("a"), r.flows.value.inFlight)
        client.gate!!.complete(Result.success(Unit))
        assertTrue(call.await().isSuccess)
        assertFalse(r.flows.value.flows.single().enabled)
        assertTrue(r.flows.value.inFlight.isEmpty())
    }

    @Test
    fun `setEnabled reverts on client failure`() = runTest {
        val client = FakeClient().apply { result = Result.failure(RuntimeException("boom")) }
        val r = repo(client)
        r.onRetained("a", payload("a", enabled = true))
        assertTrue(r.setEnabled("a", false).isFailure)
        assertTrue(r.flows.value.flows.single().enabled)
        assertTrue(r.flows.value.inFlight.isEmpty())
    }

    @Test
    fun `cancelling the caller does not cancel the request`() = runTest {
        val client = FakeClient().apply { gate = CompletableDeferred() }
        val r = repo(client)
        r.onRetained("a", payload("a", enabled = true))
        val call = async { r.setEnabled("a", false) }
        runCurrent()
        call.cancel()
        runCurrent()
        assertEquals(setOf("a"), r.flows.value.inFlight)
        client.gate!!.complete(Result.success(Unit))
        runCurrent()
        assertTrue(r.flows.value.inFlight.isEmpty())
        assertFalse(r.flows.value.flows.single().enabled)
    }

    @Test
    fun `cancelling the caller then a failing request still reverts`() = runTest {
        val client = FakeClient().apply { gate = CompletableDeferred() }
        val r = repo(client)
        r.onRetained("a", payload("a", enabled = true))
        val call = async { r.setEnabled("a", false) }
        runCurrent()
        call.cancel()
        client.gate!!.complete(Result.failure(RuntimeException("boom")))
        runCurrent()
        assertTrue(r.flows.value.inFlight.isEmpty())
        assertTrue(r.flows.value.flows.single().enabled)
    }

    @Test
    fun `a throwing client reverts - clears in-flight and returns failure`() = runTest {
        val client = object : FlowsClient {
            override suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> = throw IllegalStateException("boom")
        }
        val r = repo(client)
        r.onRetained("a", payload("a", enabled = true))
        assertTrue(r.setEnabled("a", false).isFailure)
        assertTrue(r.flows.value.flows.single().enabled)
        assertTrue(r.flows.value.inFlight.isEmpty())
    }

    @Test
    fun `malformed payload is logged`() = runTest {
        val logged = mutableListOf<String>()
        val r = FlowsRepository(FakeClient(), backgroundScope, log = { logged += it })
        r.onRetained("a", "{not json")
        assertEquals(1, logged.size)
    }

    @Test
    fun `in-flight toggle ignores further setEnabled on the same id`() = runTest {
        val client = FakeClient().apply { gate = CompletableDeferred() }
        val r = repo(client)
        r.onRetained("a", payload("a", enabled = true))
        val first = async { r.setEnabled("a", false) }
        runCurrent()
        assertTrue(r.setEnabled("a", true).isSuccess)
        assertEquals(listOf("a" to false), client.calls)
        assertFalse(r.flows.value.flows.single().enabled)
        client.gate!!.complete(Result.success(Unit))
        first.await()
    }

    @Test
    fun `retained echo during in-flight toggle wins once request completes`() = runTest {
        val client = FakeClient().apply { gate = CompletableDeferred() }
        val r = repo(client)
        r.onRetained("a", payload("a", enabled = true))
        r.onRetained("b", payload("b", enabled = true))
        val call = async { r.setEnabled("a", false) }
        runCurrent()
        // Echo with a different server truth does not overwrite the optimistic value yet.
        r.onRetained("a", payload("a", enabled = true))
        assertFalse(r.flows.value.flows.first { it.id == "a" }.enabled)
        client.gate!!.complete(Result.success(Unit))
        call.await()
        assertTrue(r.flows.value.flows.first { it.id == "a" }.enabled)

        // Failure with an echo: echo still wins over the pre-toggle value.
        val client2 = FakeClient().apply { gate = CompletableDeferred() }
        val r2 = repo(client2)
        r2.onRetained("a", payload("a", enabled = true))
        val call2 = async { r2.setEnabled("a", false) }
        runCurrent()
        r2.onRetained("a", payload("a", name = "Renamed", enabled = false))
        client2.gate!!.complete(Result.failure(RuntimeException("x")))
        call2.await()
        assertEquals(FlowDto("a", "Renamed", null, false), r2.flows.value.flows.single())

        // A delete during the flight removes the row at completion, not before.
        val client3 = FakeClient().apply { gate = CompletableDeferred() }
        val r3 = repo(client3)
        r3.onRetained("a", payload("a"))
        val call3 = async { r3.setEnabled("a", false) }
        runCurrent()
        r3.onRetained("a", "")
        assertEquals(1, r3.flows.value.flows.size)
        client3.gate!!.complete(Result.success(Unit))
        call3.await()
        assertTrue(r3.flows.value.flows.isEmpty())
    }

    @Test
    fun `isSettled becomes true after settleAfter when no messages arrive`() = runTest {
        val r = repo()
        assertFalse(r.flows.value.isSettled)
        r.markLinkUp()
        advanceTimeBy(1_999)
        runCurrent()
        assertFalse(r.flows.value.isSettled)
        advanceTimeBy(2)
        runCurrent()
        assertTrue(r.flows.value.isSettled)
    }

    @Test
    fun `isSettled becomes true immediately on first retained message`() = runTest {
        val r = repo()
        r.markLinkUp()
        r.onRetained("a", payload("a"))
        assertTrue(r.flows.value.isSettled)
    }

    @Test
    fun `clear drops flows and settled state and cancels the timer`() = runTest {
        val r = repo()
        r.onRetained("a", payload("a"))
        r.clear()
        assertFalse(r.flows.value.isSettled)
        assertTrue(r.flows.value.flows.isEmpty())
        r.markLinkUp()
        r.clear()
        advanceTimeBy(5_000)
        runCurrent()
        assertFalse(r.flows.value.isSettled)
    }

    @Test
    fun `a flow not replayed after a reconnect is dropped once the confirm window ends`() = runTest {
        val r = repo()
        r.onRetained("kept", payload("kept"))
        r.onRetained("gone", payload("gone")) // deleted on the hub while the link was down
        r.markLinkUp()
        r.onRetained("kept", payload("kept")) // the broker's replay
        advanceTimeBy(4_999)
        runCurrent()
        assertEquals(listOf("gone", "kept"), r.flows.value.flows.map { it.id })
        advanceTimeBy(2)
        runCurrent()
        assertEquals(listOf("kept"), r.flows.value.flows.map { it.id })
    }

    @Test
    fun `a new link-up restarts the confirm window`() = runTest {
        val r = repo()
        r.onRetained("a", payload("a"))
        r.markLinkUp()
        advanceTimeBy(4_000)
        r.markLinkUp() // dropped and back before the replay came in
        advanceTimeBy(4_000)
        runCurrent()
        assertEquals(listOf("a"), r.flows.value.flows.map { it.id })
        r.onRetained("a", payload("a"))
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf("a"), r.flows.value.flows.map { it.id })
    }

    @Test
    fun `an unconfirmed flow with a toggle in flight is removed when the toggle completes`() = runTest {
        val client = FakeClient().apply { gate = CompletableDeferred() }
        val r = repo(client)
        r.onRetained("a", payload("a", enabled = true))
        r.markLinkUp()
        val call = async { r.setEnabled("a", false) }
        runCurrent()
        advanceTimeBy(5_001)
        runCurrent()
        assertEquals(listOf(FlowDto("a", "a", enabled = false)), r.flows.value.flows) // still showing the optimistic value
        client.gate!!.complete(Result.success(Unit))
        call.await()
        assertTrue(r.flows.value.flows.isEmpty())
        assertTrue(r.flows.value.inFlight.isEmpty())
    }

    @Test
    fun `clear cancels the confirm window`() = runTest {
        val r = repo()
        r.onRetained("a", payload("a"))
        r.markLinkUp()
        r.clear()
        r.onRetained("b", payload("b"))
        advanceTimeBy(6_000)
        runCurrent()
        assertEquals(listOf("b"), r.flows.value.flows.map { it.id })
    }

    @Test
    fun `repository run delegates to the client and survives caller cancellation`() = runTest {
        val client = FakeClient().apply { runGate = CompletableDeferred() }
        val r = repo(client)
        r.onRetained("a", payload("a"))
        val before = r.flows.value
        val call = async { r.run("a") }
        runCurrent()
        assertEquals(listOf("a"), client.runs)
        call.cancel()
        runCurrent()
        client.runGate!!.complete(Result.failure(RuntimeException("late")))
        runCurrent()
        assertEquals(before, r.flows.value)

        val ok = FakeClient()
        assertTrue(repo(ok).run("b").isSuccess)
        val boom = object : FlowsClient {
            override suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> = Result.success(Unit)
            override suspend fun run(id: String): Result<Unit> = throw IllegalStateException("boom")
        }
        assertTrue(repo(boom).run("b").isFailure)
    }

    @Test
    fun `a retained alarm with a malformed wake_up still appears in flows`() = runTest {
        val r = repo()
        r.onRetained("w", """{"id":"w","name":"Alarm","labels":["wake-up"],"wake_up":"x"}""")
        assertEquals(listOf("w"), r.flows.value.flows.map { it.id })
        assertTrue(r.flows.value.flows.single().isWakeUp)
    }

    @Test
    fun `setWakeUp forwards to the client and returns its result`() = runTest {
        val client = FakeClient()
        assertTrue(repo(client).setWakeUp("w", 6, 15, listOf(1, 5)).isSuccess)
        assertEquals(listOf<List<Any>>(listOf("w", 6, 15, listOf(1, 5))), client.wakeUps)
        client.result = Result.failure(RuntimeException("no"))
        assertTrue(repo(client).setWakeUp("w", 6, 15, listOf(1)).isFailure)
    }

    @Test
    fun `setWakeUp turns a client exception into a failure`() = runTest {
        val boom = object : FlowsClient {
            override suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> = Result.success(Unit)
            override suspend fun setWakeUp(id: String, hour: Int, minute: Int, days: List<Int>): Result<Unit> =
                throw IllegalStateException("boom")
        }
        assertTrue(repo(boom).setWakeUp("w", 6, 15, listOf(1)).isFailure)
    }

    @Test
    fun `setArea forwards to the client - changes no state - and turns an exception into a failure`() = runTest {
        val client = FakeClient()
        val r = repo(client)
        r.onRetained("a", payload("a"))
        val before = r.flows.value
        assertTrue(r.setArea("a", "kitchen").isSuccess)
        assertTrue(r.setArea("a", null).isSuccess)
        assertEquals(listOf<Pair<String, String?>>("a" to "kitchen", "a" to null), client.areaWrites)
        assertEquals(before, r.flows.value)
        val boom = object : FlowsClient {
            override suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> = Result.success(Unit)
            override suspend fun setArea(id: String, area: String?): Result<Unit> = throw IllegalStateException("boom")
        }
        assertTrue(repo(boom).setArea("a", "kitchen").isFailure)
    }

    @Test
    fun `a client without setArea fails it`() = runTest {
        val bare = object : FlowsClient {
            override suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> = Result.success(Unit)
        }
        assertTrue(repo(bare).setArea("a", "kitchen").isFailure)
    }

    @Test
    fun `rename forwards to the client - changes no state - and turns an exception into a failure`() = runTest {
        val client = FakeClient()
        val r = repo(client)
        r.onRetained("a", payload("a"))
        val before = r.flows.value
        assertTrue(r.rename("a", "Early").isSuccess)
        assertEquals(listOf("a" to "Early"), client.renames)
        assertEquals(before, r.flows.value)
        client.result = Result.failure(RuntimeException("no"))
        assertTrue(r.rename("a", "Late").isFailure)
        val boom = object : FlowsClient {
            override suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> = Result.success(Unit)
            override suspend fun rename(id: String, name: String): Result<Unit> = throw IllegalStateException("boom")
        }
        assertTrue(repo(boom).rename("a", "Early").isFailure)
    }

    @Test
    fun `a client without rename fails it`() = runTest {
        val bare = object : FlowsClient {
            override suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> = Result.success(Unit)
        }
        assertTrue(repo(bare).rename("a", "Early").isFailure)
    }

    private val catalogDoc =
        """{"labels":[{"id":"winter","name":"Winter","color":"blue","choice":"season"},{"id":"summer","name":"Summer","color":"amber","choice":"season"}],"choices":[{"id":"season","name":"Season","current":"winter"}]}"""

    @Test
    fun `the label catalog reaches the snapshot`() = runTest {
        val r = repo()
        assertTrue(r.flows.value.catalog.isEmpty)
        r.onLabels(catalogDoc)
        assertEquals(listOf("winter", "summer"), r.flows.value.catalog.labels.map { it.id })
        assertEquals("winter", r.flows.value.catalog.choices.single().current)
    }

    @Test
    fun `a deleted catalog is empty and a malformed one keeps the last good one`() = runTest {
        val logs = mutableListOf<String>()
        val r = FlowsRepository(FakeClient(), backgroundScope, log = { logs += it })
        r.onLabels(catalogDoc)
        r.onLabels("{")
        assertEquals(2, r.flows.value.catalog.labels.size)
        assertTrue(logs.single().contains("label catalog"))
        r.onLabels("")
        assertTrue(r.flows.value.catalog.isEmpty)
        r.onLabels(catalogDoc)
        r.onLabels(null)
        assertTrue(r.flows.value.catalog.isEmpty)
    }

    @Test
    fun `the catalog does not settle the flows and clear forgets it`() = runTest {
        val r = repo()
        r.onLabels(catalogDoc)
        assertFalse(r.flows.value.isSettled)
        r.clear()
        assertTrue(r.flows.value.catalog.isEmpty)
    }

    @Test
    fun `flow labels are read from the retained flow`() = runTest {
        val r = repo()
        r.onRetained("heat", """{"id":"heat","name":"Heat","labels":["winter"]}""")
        assertEquals(listOf("winter"), r.flows.value.flows.single().labels)
    }

    @Test
    fun `setLabels and switchLabel forward to the client`() = runTest {
        val client = FakeClient()
        val r = repo(client)
        assertTrue(r.setLabels("heat", listOf("winter")).isSuccess)
        assertEquals(listOf("heat" to listOf("winter")), client.labelWrites)
        client.switchResult = Result.success(LabelSwitchResult("summer", "pick", enabled = listOf("cool")))
        assertEquals(listOf("cool"), r.switchLabel("summer", LabelAction.Pick).getOrThrow().enabled)
        assertEquals(listOf("summer" to LabelAction.Pick), client.switches)
    }

    @Test
    fun `setLabels and switchLabel turn a client exception into a failure`() = runTest {
        val throwing = object : FlowsClient {
            override suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> = error("x")
            override suspend fun setLabels(id: String, labels: List<String>): Result<Unit> = error("boom")
            override suspend fun switchLabel(label: String, action: LabelAction): Result<LabelSwitchResult> = error("boom")
        }
        val r = repo(throwing)
        assertTrue(r.setLabels("a", emptyList()).isFailure)
        assertTrue(r.switchLabel("a", LabelAction.On).isFailure)
    }
}
