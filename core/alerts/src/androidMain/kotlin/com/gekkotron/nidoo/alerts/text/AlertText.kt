package com.gekkotron.nidoo.alerts.text

import android.content.res.Resources
import com.gekkotron.nidoo.alerts.Alert
import com.gekkotron.nidoo.alerts.AlertLoc
import com.gekkotron.nidoo.alerts.R
import java.util.Locale

/**
 * The body an alert's notification shows (localized alerts spec §5.2): the sentence its [AlertLoc] names, in
 * [Resources]' language, or the server's English [Alert.body] whenever the hint is missing, unknown or incomplete.
 * The parsing is the common [frigateSentence] and [systemSentence]; the screens write the same sentences from CMP
 * resources.
 */
object AlertText {
    /** Frigate label → (noun, "detected" sentence). */
    internal val FRIGATE_LABELS: Map<FrigateLabel, Pair<Int, Int>> = mapOf(
        FrigateLabel.PERSON to (R.string.alert_frigate_person to R.string.alert_frigate_person_detected),
        FrigateLabel.CAR to (R.string.alert_frigate_car to R.string.alert_frigate_car_detected),
        FrigateLabel.TRUCK to (R.string.alert_frigate_truck to R.string.alert_frigate_truck_detected),
        FrigateLabel.BUS to (R.string.alert_frigate_bus to R.string.alert_frigate_bus_detected),
        FrigateLabel.MOTORCYCLE to (R.string.alert_frigate_motorcycle to R.string.alert_frigate_motorcycle_detected),
        FrigateLabel.BICYCLE to (R.string.alert_frigate_bicycle to R.string.alert_frigate_bicycle_detected),
        FrigateLabel.DOG to (R.string.alert_frigate_dog to R.string.alert_frigate_dog_detected),
        FrigateLabel.CAT to (R.string.alert_frigate_cat to R.string.alert_frigate_cat_detected),
        FrigateLabel.BIRD to (R.string.alert_frigate_bird to R.string.alert_frigate_bird_detected),
        FrigateLabel.HORSE to (R.string.alert_frigate_horse to R.string.alert_frigate_horse_detected),
        FrigateLabel.PACKAGE to (R.string.alert_frigate_package to R.string.alert_frigate_package_detected),
        FrigateLabel.FACE to (R.string.alert_frigate_face to R.string.alert_frigate_face_detected),
        FrigateLabel.LICENSE_PLATE to (R.string.alert_frigate_license_plate to R.string.alert_frigate_license_plate_detected),
        FrigateLabel.AMAZON to (R.string.alert_frigate_amazon to R.string.alert_frigate_amazon_detected),
        FrigateLabel.DHL to (R.string.alert_frigate_dhl to R.string.alert_frigate_dhl_detected),
        FrigateLabel.DPD to (R.string.alert_frigate_dpd to R.string.alert_frigate_dpd_detected),
        FrigateLabel.FEDEX to (R.string.alert_frigate_fedex to R.string.alert_frigate_fedex_detected),
        FrigateLabel.GLS to (R.string.alert_frigate_gls to R.string.alert_frigate_gls_detected),
        FrigateLabel.UPS to (R.string.alert_frigate_ups to R.string.alert_frigate_ups_detected),
        FrigateLabel.USPS to (R.string.alert_frigate_usps to R.string.alert_frigate_usps_detected),
    )

    /** Hub service → its name; a service missing here reads as `alert_service_other`. */
    internal val SERVICE_NAMES: Map<HubService, Int> = mapOf(
        HubService.BROKER to R.string.alert_service_broker,
        HubService.ZIGBEE2MQTT to R.string.alert_service_zigbee2mqtt,
        HubService.DATABASE to R.string.alert_service_database,
        HubService.WEATHER to R.string.alert_service_weather,
        HubService.SOLAR to R.string.alert_service_solar,
    )

    fun body(alert: Alert, resources: Resources): String =
        frigateSentence(alert)?.let { render(it, resources) }
            ?: systemSentence(alert)?.let { render(it, resources) }
            ?: alert.body

    private fun render(sentence: SystemSentence, resources: Resources): String = when (sentence) {
        is SystemSentence.HubRestarted -> sentence.minutes
            ?.let { resources.getString(R.string.alert_hub_restarted, durationText(it)) }
            ?: resources.getString(R.string.alert_hub_restarted_unknown)
        is SystemSentence.ServiceUnreachable -> {
            val name = serviceName(sentence.known, sentence.service, resources)
            val text = sentence.minutes
                ?.let { resources.getString(R.string.alert_service_unreachable, name, durationText(it)) }
                ?: resources.getString(R.string.alert_service_unreachable_now, name)
            sentence.reason?.let { resources.getString(R.string.alert_service_reason, text, it) } ?: text
        }
        is SystemSentence.ServiceBack -> {
            val name = serviceName(sentence.known, sentence.service, resources)
            sentence.minutes
                ?.let { resources.getString(R.string.alert_service_back, name, durationText(it)) }
                ?: resources.getString(R.string.alert_service_back_now, name)
        }
    }

    private fun serviceName(known: HubService?, raw: String, resources: Resources): String =
        known?.let { resources.getString(SERVICE_NAMES.getValue(it)) } ?: resources.getString(R.string.alert_service_other, raw)

    private fun render(sentence: FrigateSentence, resources: Resources): String {
        val (noun, detected) = FRIGATE_LABELS.getValue(sentence.label)
        val (_, who, zone) = sentence
        val subject = when {
            who != null -> resources.getString(R.string.alert_frigate_who, who, resources.getString(noun).lowercase(locale(resources)))
            zone != null -> resources.getString(noun)
            else -> return resources.getString(detected)
        }
        return if (zone != null) resources.getString(R.string.alert_frigate_in, subject, zone) else subject
    }

    private fun locale(resources: Resources): Locale = resources.configuration.locales[0] ?: Locale.getDefault()
}
