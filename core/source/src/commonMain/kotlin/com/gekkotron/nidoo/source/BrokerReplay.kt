package com.gekkotron.nidoo.source

import com.gekkotron.nidoo.source.MqttDiscoverySource.Companion.SETTLE_MAX
import com.gekkotron.nidoo.source.MqttDiscoverySource.Companion.SETTLE_QUIET
import com.gekkotron.nidoo.transport.LinkState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Returns once the broker's retained replay has started and then gone quiet, on a link that stayed
 * up. Without live traffic nothing is settled: a stalled link must not prune the cached house.
 * [liveMessages] counts every live message, [newLiveTopics] the topics received live for the first time.
 */
internal suspend fun awaitReplayed(link: StateFlow<LinkState>, liveMessages: StateFlow<Long>, newLiveTopics: StateFlow<Long>) {
    while (true) {
        link.first { it is LinkState.Connected }
        val before = liveMessages.value
        combine(link, liveMessages) { l, n -> l !is LinkState.Connected || n != before }.first { it }
        if (link.value is LinkState.Connected && replayWentQuiet(link, newLiveTopics)) break
    }
}

/** True once no new topic arrived for [SETTLE_QUIET] (or [SETTLE_MAX] passed); false if the link dropped. */
private suspend fun replayWentQuiet(link: StateFlow<LinkState>, newLiveTopics: StateFlow<Long>): Boolean {
    val maxRounds = SETTLE_MAX.inWholeMilliseconds / SETTLE_QUIET.inWholeMilliseconds
    var rounds = 0L
    do {
        val seen = newLiveTopics.value
        delay(SETTLE_QUIET)
        rounds++
        if (link.value !is LinkState.Connected) return false
    } while (newLiveTopics.value != seen && rounds < maxRounds)
    return true
}

/** Runs [action] each time [link] comes up (connected after not being so). */
internal fun CoroutineScope.onEachLinkUp(link: StateFlow<LinkState>, action: () -> Unit) {
    launch {
        link.map { it is LinkState.Connected }.distinctUntilChanged().filter { it }.collect { action() }
    }
}
