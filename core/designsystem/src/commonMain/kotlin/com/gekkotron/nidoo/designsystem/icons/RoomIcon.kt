package com.gekkotron.nidoo.designsystem.icons

import com.gekkotron.nidoo.format.stripMarks

/**
 * A room's icon (rooms design §6.2): the area's own key when known, else guessed from its name. Shared by Home's room
 * cards and the Routines room picker.
 */
enum class RoomIcon(private vararg val keywords: String) {
    // Order matters: the first keyword found in the name wins ("salle de bain" before anything shorter).
    BATHROOM("salle de bain", "salle d'eau", "bath", "douche", "shower"),
    TOILET("wc", "toilet"),
    BEDROOM("chambre", "bedroom"),
    LIVING_ROOM("salon", "sejour", "living", "lounge"),
    KITCHEN("cuisine", "kitchen"),
    OFFICE("bureau", "office", "study"),
    GARAGE("garage"),
    GARDEN("jardin", "garden", "terrasse", "terrace"),
    ENTRANCE("entree", "entrance", "hall"),
    LAUNDRY("buanderie", "laundry"),
    GENERIC,
    ;

    val key: String get() = name.lowercase()

    /** The glyph Home's room cards and the Routines room picker draw. */
    val glyph: NidooGlyph
        get() = when (this) {
            LIVING_ROOM -> NidooGlyph.SOFA
            KITCHEN -> NidooGlyph.POT
            BEDROOM -> NidooGlyph.BED
            BATHROOM -> NidooGlyph.BATH
            OFFICE -> NidooGlyph.DESK
            GARAGE -> NidooGlyph.CAR
            GARDEN -> NidooGlyph.LEAF
            ENTRANCE -> NidooGlyph.ENTRY_DOOR
            LAUNDRY -> NidooGlyph.WASHER
            TOILET -> NidooGlyph.TOILET
            GENERIC -> NidooGlyph.HOUSE
        }

    companion object {
        fun of(areaIcon: String?, areaName: String?): RoomIcon {
            entries.firstOrNull { it != GENERIC && it.key == areaIcon }?.let { return it }
            val name = areaName?.let { stripMarks(it.lowercase()) } ?: return GENERIC
            return entries.firstOrNull { icon -> icon.keywords.any { it in name } } ?: GENERIC
        }
    }
}
