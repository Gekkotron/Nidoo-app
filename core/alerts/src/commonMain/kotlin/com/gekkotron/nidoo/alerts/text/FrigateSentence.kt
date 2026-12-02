package com.gekkotron.nidoo.alerts.text

import com.gekkotron.nidoo.alerts.Alert

/** The Frigate labels the app writes a sentence for (localized alerts spec §5.3); [raw] is the label on the wire. */
enum class FrigateLabel(val raw: String) {
    PERSON("person"),
    CAR("car"),
    TRUCK("truck"),
    BUS("bus"),
    MOTORCYCLE("motorcycle"),
    BICYCLE("bicycle"),
    DOG("dog"),
    CAT("cat"),
    BIRD("bird"),
    HORSE("horse"),
    PACKAGE("package"),
    FACE("face"),
    LICENSE_PLATE("license_plate"),
    AMAZON("amazon"),
    DHL("dhl"),
    DPD("dpd"),
    FEDEX("fedex"),
    GLS("gls"),
    UPS("ups"),
    USPS("usps"),
}

/** A `frigate.object` hint, parsed: what was seen, who it was (a recognized face or plate) and where. */
data class FrigateSentence(val label: FrigateLabel, val who: String?, val zone: String?)

/**
 * The Frigate sentence [alert] asks for, or null when it has none: no hint, another key, or a label that is not
 * exactly (lower case included) one of [FrigateLabel]. A blank `who` or `zone` counts as missing.
 */
fun frigateSentence(alert: Alert): FrigateSentence? {
    val loc = alert.loc ?: return null
    if (loc.key != "frigate.object") return null
    val label = FrigateLabel.entries.firstOrNull { it.raw == loc.args["label"] } ?: return null
    return FrigateSentence(
        label,
        who = loc.args["who"]?.takeIf { it.isNotBlank() },
        zone = loc.args["zone"]?.takeIf { it.isNotBlank() },
    )
}
