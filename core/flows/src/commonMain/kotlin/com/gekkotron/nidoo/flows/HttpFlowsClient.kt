package com.gekkotron.nidoo.flows

import com.gekkotron.nidoo.transport.HttpPostResult
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
private class EnabledBody(val enabled: Boolean)

@Serializable
private class WakeUpBody(val hour: Int, val minute: Int, val days: List<Int>)

@Serializable
private class NameBody(val name: String)

/** [area] has no default, so a null is sent as `"area":null` (the hub refuses `{}`). */
@Serializable
private class AreaBody(val area: String?)

@Serializable
private class LabelsBody(val labels: List<String>)

@Serializable
private class SwitchBody(val action: String)

/** Over the hub's `POST /api/v1/flows/<id>/{enabled,run,wake-up,name,area,labels}` and `/api/v1/flow-labels/<id>/switch` routes. */
class HttpFlowsClient(
    private val baseUrl: suspend () -> String?,
    private val post: suspend (url: String, json: String) -> HttpPostResult,
) : FlowsClient {
    override suspend fun setEnabled(id: String, enabled: Boolean): Result<Unit> =
        postTo(id, "enabled", flowsJson.encodeToString(EnabledBody(enabled)))

    override suspend fun run(id: String): Result<Unit> = postTo(id, "run", "{}")

    override suspend fun setWakeUp(id: String, hour: Int, minute: Int, days: List<Int>): Result<Unit> =
        postTo(id, "wake-up", flowsJson.encodeToString(WakeUpBody(hour, minute, days)))

    override suspend fun rename(id: String, name: String): Result<Unit> =
        postTo(id, "name", flowsJson.encodeToString(NameBody(name)))

    override suspend fun setArea(id: String, area: String?): Result<Unit> =
        postTo(id, "area", flowsJson.encodeToString(AreaBody(area)))

    override suspend fun setLabels(id: String, labels: List<String>): Result<Unit> =
        postTo(id, "labels", flowsJson.encodeToString(LabelsBody(labels)))

    override suspend fun switchLabel(label: String, action: LabelAction): Result<LabelSwitchResult> =
        request("api/v1/flow-labels/${encodePathPart(label)}/switch", flowsJson.encodeToString(SwitchBody(action.wire)))
            .map { body ->
                // The switch happened even when its answer can't be read: report it with nothing listed.
                runCatching { flowsJson.decodeFromString<LabelSwitchResult>(body) }.getOrNull()
                    ?: LabelSwitchResult(label, action.wire)
            }

    private suspend fun postTo(id: String, action: String, body: String): Result<Unit> =
        request("api/v1/flows/${encodePathPart(id)}/$action", body).map { }

    /** POSTs [body] to [path] under the hub's base URL; the answer's body on a 2xx. */
    private suspend fun request(path: String, body: String): Result<String> {
        val base = baseUrl() ?: return Result.failure(IllegalStateException("no hub url"))
        val url = "${base.trimEnd('/')}/$path"
        return try {
            when (val r = post(url, body)) {
                is HttpPostResult.Response ->
                    if (r.status in 200..299) Result.success(r.body) else Result.failure(FlowsHttpError(r.status))
                HttpPostResult.NotAllowed -> Result.failure(IllegalStateException("the gateway refused the hub"))
                is HttpPostResult.Unavailable -> Result.failure(IllegalStateException("hub unavailable: ${r.reason}"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
