package com.gekkotron.nidoo

import com.gekkotron.nidoo.feature.settings.presentation.SettingsPage
import com.gekkotron.nidoo.shared.AppLink
import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
class DeepLinksTest {
    @Test
    fun `an alert link gives its id`() {
        assertEquals("frigate-front-1696", DeepLinks.alertId(Uri.parse("nidoo://alert/frigate-front-1696")))
    }

    @Test
    fun `an id with path characters survives the notification's own encoding`() {
        val built = Uri.Builder().scheme("nidoo").authority("alert").appendPath("a/b c").build()
        assertEquals("a/b c", DeepLinks.alertId(built))
    }

    @Test
    fun `other schemes, hosts and empty ids are not alert links`() {
        assertNull(DeepLinks.alertId(Uri.parse("https://alert/x")))
        assertNull(DeepLinks.alertId(Uri.parse("nidoo://reply/x")))
        assertNull(DeepLinks.alertId(Uri.parse("nidoo://alert")))
        assertNull(DeepLinks.alertId(Uri.parse("nidoo://alert/")))
        assertNull(DeepLinks.alertId(null))
    }

    private fun view(flags: Int = 0) = Intent(Intent.ACTION_VIEW, Uri.parse("nidoo://alert/a1")).addFlags(flags)

    @Test
    fun `a tap on a notification opens its alert`() {
        assertEquals("a1", DeepLinks.alertToOpen(view()))
    }

    @Test
    fun `a relaunch from Recents does not replay the old notification link`() {
        assertNull(DeepLinks.alertToOpen(view(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
        assertNull(DeepLinks.alertToOpen(null))
    }

    @Test
    fun `a widget history link names the entity`() {
        assertEquals(AppLink.History("0x01_temp"), DeepLinks.link(Uri.parse("nidoo://history/0x01_temp")))
    }

    @Test
    fun `a history link decodes its entity id`() {
        assertEquals(AppLink.History("a/b c"), DeepLinks.link(Uri.parse("nidoo://history/" + Uri.encode("a/b c"))))
    }

    @Test
    fun `the settings link`() {
        assertEquals(AppLink.Settings(), DeepLinks.link(Uri.parse("nidoo://settings")))
    }

    @Test
    fun `a settings link may name its page, an unknown page opens the list`() {
        assertEquals(AppLink.Settings(SettingsPage.CONNECTION), DeepLinks.link(Uri.parse("nidoo://settings/connection")))
        assertEquals(AppLink.Settings(SettingsPage.VOICE), DeepLinks.link(Uri.parse("nidoo://settings/voice")))
        assertEquals(AppLink.Settings(), DeepLinks.link(Uri.parse("nidoo://settings/nope")))
    }

    @Test
    fun `the alert link is still an alert`() {
        assertEquals(AppLink.Alert("42"), DeepLinks.link(Uri.parse("nidoo://alert/42")))
    }

    @Test
    fun `other links are ignored`() {
        assertNull(DeepLinks.link(Uri.parse("https://example.com/history/1")))
        assertNull(DeepLinks.link(Uri.parse("nidoo://history/")))
        assertNull(DeepLinks.link(Uri.parse("nidoo://unknown/x")))
    }
}
