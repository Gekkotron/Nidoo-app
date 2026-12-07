package com.gekkotron.nidoo.feature.widget

import com.gekkotron.nidoo.model.Area
import com.gekkotron.nidoo.model.Command
import com.gekkotron.nidoo.model.Entity
import com.gekkotron.nidoo.model.EntityState
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

enum class Failure { OFFLINE, AUTH_FAILED, NOT_CONFIGURED }

sealed interface RefreshResult {
    /** [complete]: discovery settled, so an id missing from [entities] is really gone. */
    data class Ok(val entities: Map<String, Entity>, val states: Map<String, EntityState>, val complete: Boolean, val historyEnabled: Boolean, val areas: List<Area> = emptyList()) : RefreshResult

    data class Failed(val reason: Failure) : RefreshResult

    /** A tap took the session over: nothing was learned, change nothing. */
    data object Preempted : RefreshResult
}

/**
 * Time limits of a direct try from a tap. [sendBy]: the publish is claimed by then, else [SendResult.NotSent].
 * [total]: a hard bound on [WidgetEntities.send], the closing of its connection included.
 */
data class SendLimits(val sendBy: Duration, val total: Duration) {
    companion object {
        /** Sized so the whole tap fits inside the broadcast's limit: see [TapSender.BOUND]. */
        val TAP = SendLimits(sendBy = 4.seconds, total = 6.seconds)
    }
}

sealed interface SendResult {
    data class Confirmed(val entity: Entity, val state: EntityState, val historyEnabled: Boolean) : SendResult

    data object NotConfirmed : SendResult

    data class Failed(val reason: Failure) : SendResult

    /** Gave up before publishing: nothing went out, so sending again is safe. Only returned when limits were given. */
    data object NotSent : SendResult

    /** Published, but the limits ran out before the confirmation. Never send again. Only returned when limits were given. */
    data object Sent : SendResult
}

sealed interface CatalogResult {
    data class Ok(val entities: List<Entity>, val areas: List<Area>) : CatalogResult

    data class Failed(val reason: Failure) : CatalogResult
}

/** The widget's only door to the house (widgets spec §3.2); `:app` implements it, so this module never touches a transport. */
interface WidgetEntities {
    suspend fun refresh(ids: Set<String>): RefreshResult

    /**
     * With [limits] (a tap sent from the tap itself), returns within [SendLimits.total] and may also answer
     * [SendResult.NotSent] or [SendResult.Sent].
     * [beforePublish] runs at most once, just before the publish is claimed, and never when nothing could go out; a send
     * given up during it still answers [SendResult.NotSent] and publishes nothing.
     */
    suspend fun send(id: String, command: Command, limits: SendLimits? = null, beforePublish: suspend () -> Unit = {}): SendResult

    /** Every entity, for the picker: live, else fresh from the broker, else from the cache when offline. */
    suspend fun catalog(): CatalogResult
}
