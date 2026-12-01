package com.gekkotron.nidoo.alerts.sync

import com.gekkotron.nidoo.data.ConnectionProfile
import com.gekkotron.nidoo.data.LocalBroker
import com.gekkotron.nidoo.data.ProfileState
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
}
