package com.gekkotron.nidoo.feature.home

import com.gekkotron.nidoo.history.DailyTotals
import com.gekkotron.nidoo.history.EnergyScale
import com.gekkotron.nidoo.history.HistoryClient
import com.gekkotron.nidoo.history.HistoryPoint
import com.gekkotron.nidoo.history.HistoryRange
import com.gekkotron.nidoo.history.HistoryRef
import com.gekkotron.nidoo.history.HistoryResult
import com.gekkotron.nidoo.history.Series
import kotlinx.coroutines.flow.MutableStateFlow

/** Answers every series request with [points]; records what was asked. */
class SeriesHistoryClient(private val points: List<HistoryPoint>) : HistoryClient {
    override val available = MutableStateFlow(true)
    val asked = mutableListOf<Pair<HistoryRef, HistoryRange>>()

    override suspend fun series(ref: HistoryRef, range: HistoryRange): HistoryResult<Series> {
        asked += ref to range
        return HistoryResult.Ok(Series(600, points))
    }
    override suspend fun daily(ref: HistoryRef, days: Int, scale: EnergyScale): HistoryResult<DailyTotals> = HistoryResult.Unavailable("unused")
    override suspend fun today(ref: HistoryRef, scale: EnergyScale): HistoryResult<Double?> = HistoryResult.Unavailable("unused")
}
