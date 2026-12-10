package com.gekkotron.nidoo.flows

/** Where the MQTT layer feeds retained flow payloads. May be called from any thread. */
interface FlowsSink {
    /** [payload] null or empty means the retained message was deleted. */
    fun onRetained(id: String, payload: String?)

    /** The retained label catalog (`nidoo/flow_labels`); [payload] null or empty means the hub has none. */
    fun onLabels(payload: String?) {}

    /** The MQTT link came up; starts the settle timer. */
    fun markLinkUp()

    /** Drops all flows, the label catalog and the settled state (a new MQTT source is attaching). */
    fun clear()
}
