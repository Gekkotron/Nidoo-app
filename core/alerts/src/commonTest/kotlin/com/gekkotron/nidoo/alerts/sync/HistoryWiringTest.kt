package com.gekkotron.nidoo.alerts.sync

import com.gekkotron.nidoo.alerts.AlertRepository
import com.gekkotron.nidoo.alerts.PushTopics
import com.gekkotron.nidoo.alerts.db.AlertDao
import com.gekkotron.nidoo.alerts.db.AlertEntity
import com.gekkotron.nidoo.alerts.db.MetaEntity
import com.gekkotron.nidoo.data.ConnectionProfile
import com.gekkotron.nidoo.data.LocalBroker
import com.gekkotron.nidoo.data.ProfileState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryWiringTest {
    @Test
    fun aDirectProfileSubscribesToTheHistoryTopic() {
        assertEquals(setOf("nidoo/push/history"), historyFilters(ProfileState.Ready(ConnectionProfile.Direct(LocalBroker("192.168.1.91")))))
    }

    @Test
    fun theDemoNoProfileAndALockedOneSubscribeToNothing() {
        for (state in listOf(ProfileState.Ready(ConnectionProfile.Demo), ProfileState.None, ProfileState.Locked, ProfileState.Loading)) {
            assertEquals(emptySet(), historyFilters(state), state.toString())
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun startTwiceCollectsOnce() = runTest {
        val states = MutableStateFlow<ProfileState>(ProfileState.Ready(ConnectionProfile.Direct(LocalBroker("192.168.1.91"))))
        val extras = mutableListOf<Set<String>>()
        val wiring = HistoryWiring(states, { extras += it }, HistorySync(emptyFlow(), AlertRepository(UnusedDao)), backgroundScope)
        wiring.start()
        wiring.start()
        runCurrent()
        // Two collectors would each pass the one state on.
        assertEquals(listOf(setOf(PushTopics.HISTORY)), extras)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun wiringActivatesTheSyncBeforeSubscribing() = runTest {
        val states = MutableStateFlow<ProfileState>(ProfileState.Ready(ConnectionProfile.Direct(LocalBroker("192.168.1.91"))))
        val calls = mutableListOf<String>()
        val wiring = HistoryWiring(
            states, { calls += "extra($it)" }, HistorySync(emptyFlow(), AlertRepository(UnusedDao)), backgroundScope,
            setActive = { calls += "active($it)" },
        )
        wiring.start()
        runCurrent()
        states.value = ProfileState.None
        runCurrent()
        assertEquals(listOf("active(true)", "extra([${PushTopics.HISTORY}])", "active(false)", "extra([])"), calls)
    }

    /** The sync above reads no message, so it never touches the store. */
    private object UnusedDao : AlertDao() {
        override suspend fun receivedAtOf(id: String): Long? = error("unused")
        override suspend fun insert(entity: AlertEntity) = error("unused")
        override suspend fun markResolved(id: String) = error("unused")
        override suspend fun trim(keep: Int) = error("unused")
        override fun recent(channels: List<String>, limit: Int): Flow<List<AlertEntity>> = error("unused")
        override fun all(channel: String?): Flow<List<AlertEntity>> = error("unused")
        override fun byId(id: String): Flow<AlertEntity?> = error("unused")
        override suspend fun deleteAll() = error("unused")
        override suspend fun meta(key: String): Long? = error("unused")
        override suspend fun putMeta(meta: MetaEntity) = error("unused")
        override suspend fun deleteMeta(key: String) = error("unused")
    }
}
