package com.gekkotron.nidoo.designsystem.icons

import kotlin.test.Test
import kotlin.test.assertEquals

class RoomIconTest {
    @Test
    fun `a known Area icon key wins over the name`() = assertEquals(RoomIcon.GARAGE, RoomIcon.of("garage", "Salon"))

    @Test
    fun `an unknown Area icon key falls back to the name`() = assertEquals(RoomIcon.LIVING_ROOM, RoomIcon.of("mdi:sofa", "Salon"))

    @Test
    fun `names match in English and French - whatever the case and accents`() {
        mapOf(
            "Living room" to RoomIcon.LIVING_ROOM, "SALON" to RoomIcon.LIVING_ROOM, "Cuisine" to RoomIcon.KITCHEN, "Kitchen" to RoomIcon.KITCHEN,
            "Chambre parents" to RoomIcon.BEDROOM, "Kids bedroom" to RoomIcon.BEDROOM, "Salle de bain" to RoomIcon.BATHROOM, "Bathroom" to RoomIcon.BATHROOM,
            "Bureau" to RoomIcon.OFFICE, "Office" to RoomIcon.OFFICE, "Garage" to RoomIcon.GARAGE, "Jardin" to RoomIcon.GARDEN, "Garden" to RoomIcon.GARDEN,
            "Entrée" to RoomIcon.ENTRANCE, "Entrance" to RoomIcon.ENTRANCE, "Buanderie" to RoomIcon.LAUNDRY, "Laundry" to RoomIcon.LAUNDRY,
            "WC" to RoomIcon.TOILET, "Toilettes" to RoomIcon.TOILET,
        ).forEach { (name, icon) -> assertEquals(icon, RoomIcon.of(null, name), name) }
    }

    @Test
    fun `anything else is generic`() {
        assertEquals(RoomIcon.GENERIC, RoomIcon.of(null, "Mezzanine"))
        assertEquals(RoomIcon.GENERIC, RoomIcon.of(null, null))
    }

    @Test
    fun `each room draws its own glyph and an unknown room the house`() {
        assertEquals(NidooGlyph.SOFA, RoomIcon.LIVING_ROOM.glyph)
        assertEquals(NidooGlyph.HOUSE, RoomIcon.GENERIC.glyph)
        assertEquals(RoomIcon.entries.size, RoomIcon.entries.map { it.glyph }.toSet().size)
    }
}
