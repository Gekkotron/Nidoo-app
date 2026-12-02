package com.gekkotron.nidoo.feature.widget.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.gekkotron.nidoo.feature.widget.Failure
import com.gekkotron.nidoo.feature.widget.RefreshResult
import com.gekkotron.nidoo.feature.widget.WidgetRefresher
import com.gekkotron.nidoo.feature.widget.model.WidgetConfig
import com.gekkotron.nidoo.feature.widget.testing.FakeWidgetEntities
import com.gekkotron.nidoo.feature.widget.testing.MemConfigs
import com.gekkotron.nidoo.feature.widget.testing.MemSnapshots
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetRefreshWorkerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun worker(result: RefreshResult): WidgetRefreshWorker {
        val refresher = WidgetRefresher(FakeWidgetEntities(refresh = result), MemConfigs(mutableMapOf(1 to WidgetConfig(listOf("s")))), MemSnapshots(), {})
        return TestListenableWorkerBuilder<WidgetRefreshWorker>(context).setWorkerFactory(WidgetWorkerFactory { refresher }).build()
    }

    @Test
    fun an_unreachable_house_is_still_a_success() = runBlocking {
        assertEquals(ListenableWorker.Result.success(), worker(RefreshResult.Failed(Failure.OFFLINE)).doWork())
    }

    @Test
    fun a_refresh_a_tap_took_over_is_retried() = runBlocking {
        assertEquals(ListenableWorker.Result.retry(), worker(RefreshResult.Preempted).doWork())
    }
}
