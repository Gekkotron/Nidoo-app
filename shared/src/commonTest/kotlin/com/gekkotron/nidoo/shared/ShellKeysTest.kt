package com.gekkotron.nidoo.shared

import androidx.navigation3.runtime.NavKey
import com.gekkotron.nidoo.feature.settings.presentation.SettingsPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json

class ShellKeysTest {
    @Test
    fun everyKeySurvivesSaveAndRestore() {
        val json = Json { serializersModule = shellSavedState.serializersModule }
        val serializer = PolymorphicSerializer(NavKey::class)
        val keys: List<NavKey> = listOf(
            OnboardingKey, RoomsKey, HomeKey, SettingsKey, SettingsPageKey(SettingsPage.VOICE), RoomOrderKey, EnergyKey,
            SecurityKey, AutomationsKey, HistoryKey("entity:t"), AlertsKey, NotificationsKey, LicencesKey, AlertDetailKey("a1"),
        )
        keys.forEach { key ->
            assertEquals(key, json.decodeFromString(serializer, json.encodeToString(serializer, key)))
        }
    }
}
