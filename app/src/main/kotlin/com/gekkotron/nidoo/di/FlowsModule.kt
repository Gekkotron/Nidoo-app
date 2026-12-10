package com.gekkotron.nidoo.di

import android.util.Log
import com.gekkotron.nidoo.alerts.media.MediaRoutes
import com.gekkotron.nidoo.data.ConnectionProfile
import com.gekkotron.nidoo.data.ProfileRepository
import com.gekkotron.nidoo.data.ProfileState
import com.gekkotron.nidoo.data.effectiveHistoryUrl
import com.gekkotron.nidoo.data.isLikelyLocalHost
import com.gekkotron.nidoo.flows.DemoFlowsClient
import com.gekkotron.nidoo.flows.FlowsRepository
import com.gekkotron.nidoo.flows.HttpFlowsClient
import com.gekkotron.nidoo.flows.RoutingFlowsClient
import com.gekkotron.nidoo.transport.LanOrGatewayGet
import com.gekkotron.nidoo.transport.MqttTransport
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object FlowsModule {
    /**
     * The hub's flows: writes go to the same host as the hub's history API (the profile's history URL), over the LAN or
     * the gateway. The demo house has no hub: its writes are applied by [DemoFlowsClient] on the demo broker. No
     * profile has no hub either, so the client fails without a request.
     */
    @Provides
    @Singleton
    fun flowsRepository(
        profiles: ProfileRepository,
        routes: MediaRoutes,
        http: OkHttpClient,
        transport: MqttTransport,
        @ApplicationScope scope: CoroutineScope,
    ): FlowsRepository {
        val lanOrGateway = LanOrGatewayGet(routes, http, ::isLikelyLocalHost, log = { Log.w("NidooFlows", it) })
        suspend fun profile() = (profiles.state.first { it !is ProfileState.Loading } as? ProfileState.Ready)?.profile
        val hub = HttpFlowsClient(
            baseUrl = { (profile() as? ConnectionProfile.Direct)?.effectiveHistoryUrl() },
            post = { url, json -> lanOrGateway.post(url, json) },
        )
        lateinit var repository: FlowsRepository
        val demo = DemoFlowsClient({ repository.flows.value }, transport)
        val client = RoutingFlowsClient { if (profile() == ConnectionProfile.Demo) demo else hub }
        repository = FlowsRepository(client, scope, log = { Log.w("NidooFlows", it) })
        return repository
    }
}
