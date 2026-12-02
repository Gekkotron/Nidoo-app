package com.gekkotron.nidoo.feature.alerts.presentation

import com.gekkotron.nidoo.model.Bindings
import com.gekkotron.nidoo.model.Capabilities
import com.gekkotron.nidoo.model.Entity
import com.gekkotron.nidoo.model.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EntityMatchTest {
    private object NoBindings : Bindings

    private fun entity(id: String, name: String = id) =
        Entity(id, null, name, Kind.BINARY_SENSOR, "door", null, null, Capabilities(), NoBindings)

    private val entities = listOf(entity("front_door", "Front door"), entity("0xa4c138", "Garage sensor")).associateBy { it.uniqueId }

    @Test
    fun theExactUniqueIdMatches() {
        assertEquals("0xa4c138", EntityMatch.find("0xa4c138", entities))
    }

    @Test
    fun anEntityIdMatchesOnItsObjectId() {
        assertEquals("front_door", EntityMatch.find("binary_sensor.front_door", entities))
    }

    @Test
    fun anEntityIdMatchesTheEntitysNameSlug() {
        assertEquals("0xa4c138", EntityMatch.find("binary_sensor.garage_sensor", entities))
    }

    @Test
    fun unknownBlankAndNullMatchNothing() {
        assertNull(EntityMatch.find("binary_sensor.window", entities))
        assertNull(EntityMatch.find("  ", entities))
        assertNull(EntityMatch.find(null, entities))
        assertNull(EntityMatch.find("binary_sensor.front_door", emptyMap()))
    }
}
