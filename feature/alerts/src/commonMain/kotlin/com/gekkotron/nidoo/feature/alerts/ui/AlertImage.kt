package com.gekkotron.nidoo.feature.alerts.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.SubcomposeAsyncImage
import com.gekkotron.nidoo.alerts.AlertChannel
import com.gekkotron.nidoo.alerts.demo.DemoAlerts
import com.gekkotron.nidoo.alerts.media.AlertMedia
import com.gekkotron.nidoo.designsystem.NidooTheme
import com.gekkotron.nidoo.designsystem.icons.NidooGlyph
import com.gekkotron.nidoo.feature.alerts.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

internal fun demoImageRes(url: String): DrawableResource? = when (url) {
    DemoAlerts.FRONT_DOOR_IMAGE -> Res.drawable.demo_alert_front_door
    DemoAlerts.GARDEN_IMAGE -> Res.drawable.demo_alert_garden
    DemoAlerts.GARAGE_IMAGE -> Res.drawable.demo_alert_garage
    else -> null
}

/** Channel glyphs from the existing icon set: no new drawing for the alerts screens. */
fun AlertChannel.glyph(): NidooGlyph = when (this) {
    AlertChannel.ALARM -> NidooGlyph.SHIELD
    AlertChannel.SECURITY -> NidooGlyph.WALKER
    AlertChannel.CAMERA -> NidooGlyph.PLAY
    AlertChannel.ENERGY -> NidooGlyph.BOLT
    AlertChannel.CLIMATE -> NidooGlyph.THERMOMETER
    AlertChannel.SYSTEM -> NidooGlyph.GEAR
    AlertChannel.MISC -> NidooGlyph.DOT
}

/**
 * A picture of an alert. `demo://` urls are bundled drawables; everything else goes through Coil as an [AlertMedia],
 * the only request type the alert fetcher (and so the gateway) handles. [error] gets the failure to explain.
 */
@Composable
fun AlertImage(
    url: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    error: @Composable (Throwable?) -> Unit = {},
) {
    val demo = demoImageRes(url)
    if (demo != null) {
        Image(painterResource(demo), contentDescription, modifier, contentScale = ContentScale.Crop)
        return
    }
    SubcomposeAsyncImage(
        model = AlertMedia(url),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = ContentScale.Crop,
        loading = { Box(Modifier.fillMaxSize().background(NidooTheme.colors.card)) },
        error = { state -> error(state.result.throwable) },
    )
}
