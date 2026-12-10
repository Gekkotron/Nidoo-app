package com.gekkotron.nidoo.feature.alerts.ui

import androidx.compose.runtime.Composable
import com.gekkotron.nidoo.alerts.Alert
import com.gekkotron.nidoo.alerts.text.FrigateLabel
import com.gekkotron.nidoo.alerts.text.HubService
import com.gekkotron.nidoo.alerts.text.SystemSentence
import com.gekkotron.nidoo.alerts.text.durationText
import com.gekkotron.nidoo.alerts.text.frigateSentence
import com.gekkotron.nidoo.alerts.text.systemSentence
import com.gekkotron.nidoo.feature.alerts.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The alert's body in the current language (localized alerts spec §5.4): the sentence its Frigate or system-health
 * hint names, or the server's [Alert.body] when there is none. Notifications write the same sentences from
 * `:core:alerts`' `AlertText`.
 */
@Composable
internal fun alertBody(alert: Alert): String {
    val sentence = frigateSentence(alert) ?: return systemSentence(alert)?.let { systemBody(it) } ?: alert.body
    val (noun, detected) = sentence.label.strings()
    val who = sentence.who
    val zone = sentence.zone
    if (who == null && zone == null) return stringResource(detected)
    val nounText = stringResource(noun)
    val subject = who?.let { stringResource(Res.string.alert_frigate_who, it, nounText.lowercase()) } ?: nounText
    return zone?.let { stringResource(Res.string.alert_frigate_in, subject, it) } ?: subject
}

@Composable
private fun systemBody(sentence: SystemSentence): String = when (sentence) {
    is SystemSentence.HubRestarted -> sentence.minutes
        ?.let { stringResource(Res.string.alert_hub_restarted, durationText(it)) }
        ?: stringResource(Res.string.alert_hub_restarted_unknown)
    is SystemSentence.ServiceUnreachable -> {
        val name = serviceName(sentence.known, sentence.service)
        val text = sentence.minutes
            ?.let { stringResource(Res.string.alert_service_unreachable, name, durationText(it)) }
            ?: stringResource(Res.string.alert_service_unreachable_now, name)
        sentence.reason?.let { stringResource(Res.string.alert_service_reason, text, it) } ?: text
    }
    is SystemSentence.ServiceBack -> {
        val name = serviceName(sentence.known, sentence.service)
        sentence.minutes
            ?.let { stringResource(Res.string.alert_service_back, name, durationText(it)) }
            ?: stringResource(Res.string.alert_service_back_now, name)
    }
}

@Composable
private fun serviceName(known: HubService?, raw: String): String = when (known) {
    HubService.BROKER -> stringResource(Res.string.alert_service_broker)
    HubService.ZIGBEE2MQTT -> stringResource(Res.string.alert_service_zigbee2mqtt)
    HubService.DATABASE -> stringResource(Res.string.alert_service_database)
    HubService.WEATHER -> stringResource(Res.string.alert_service_weather)
    HubService.SOLAR -> stringResource(Res.string.alert_service_solar)
    null -> stringResource(Res.string.alert_service_other, raw)
}

/** The label's noun and its "detected" sentence (the French one agrees with the noun's gender). */
private fun FrigateLabel.strings(): Pair<StringResource, StringResource> = when (this) {
    FrigateLabel.PERSON -> Res.string.alert_frigate_person to Res.string.alert_frigate_person_detected
    FrigateLabel.CAR -> Res.string.alert_frigate_car to Res.string.alert_frigate_car_detected
    FrigateLabel.TRUCK -> Res.string.alert_frigate_truck to Res.string.alert_frigate_truck_detected
    FrigateLabel.BUS -> Res.string.alert_frigate_bus to Res.string.alert_frigate_bus_detected
    FrigateLabel.MOTORCYCLE -> Res.string.alert_frigate_motorcycle to Res.string.alert_frigate_motorcycle_detected
    FrigateLabel.BICYCLE -> Res.string.alert_frigate_bicycle to Res.string.alert_frigate_bicycle_detected
    FrigateLabel.DOG -> Res.string.alert_frigate_dog to Res.string.alert_frigate_dog_detected
    FrigateLabel.CAT -> Res.string.alert_frigate_cat to Res.string.alert_frigate_cat_detected
    FrigateLabel.BIRD -> Res.string.alert_frigate_bird to Res.string.alert_frigate_bird_detected
    FrigateLabel.HORSE -> Res.string.alert_frigate_horse to Res.string.alert_frigate_horse_detected
    FrigateLabel.PACKAGE -> Res.string.alert_frigate_package to Res.string.alert_frigate_package_detected
    FrigateLabel.FACE -> Res.string.alert_frigate_face to Res.string.alert_frigate_face_detected
    FrigateLabel.LICENSE_PLATE -> Res.string.alert_frigate_license_plate to Res.string.alert_frigate_license_plate_detected
    FrigateLabel.AMAZON -> Res.string.alert_frigate_amazon to Res.string.alert_frigate_amazon_detected
    FrigateLabel.DHL -> Res.string.alert_frigate_dhl to Res.string.alert_frigate_dhl_detected
    FrigateLabel.DPD -> Res.string.alert_frigate_dpd to Res.string.alert_frigate_dpd_detected
    FrigateLabel.FEDEX -> Res.string.alert_frigate_fedex to Res.string.alert_frigate_fedex_detected
    FrigateLabel.GLS -> Res.string.alert_frigate_gls to Res.string.alert_frigate_gls_detected
    FrigateLabel.UPS -> Res.string.alert_frigate_ups to Res.string.alert_frigate_ups_detected
    FrigateLabel.USPS -> Res.string.alert_frigate_usps to Res.string.alert_frigate_usps_detected
}
