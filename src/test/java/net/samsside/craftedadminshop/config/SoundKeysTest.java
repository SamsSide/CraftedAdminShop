package net.samsside.craftedadminshop.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SoundKeysTest {

    @Test
    void convertsLegacyEnumNames() {
        assertEquals("block.note_block.pling", SoundKeys.fromLegacy("BLOCK_NOTE_BLOCK_PLING"));
        assertEquals("entity.player.levelup", SoundKeys.fromLegacy("ENTITY_PLAYER_LEVELUP"));
        assertEquals("entity.experience_orb.pickup", SoundKeys.fromLegacy("ENTITY_EXPERIENCE_ORB_PICKUP"));
        assertEquals("ui.button.click", SoundKeys.fromLegacy("UI_BUTTON_CLICK"));
    }

    @Test
    void dottedKeysPassThroughLowerCased() {
        assertEquals("entity.villager.no", SoundKeys.fromLegacy("Entity.Villager.No"));
        assertEquals("minecraft:entity.villager.no", SoundKeys.parse("minecraft:entity.villager.no").orElseThrow().asString());
    }

    @Test
    void blankAndGarbageAreEmpty() {
        assertTrue(SoundKeys.parse("").isEmpty());
        assertTrue(SoundKeys.parse(null).isEmpty());
        assertTrue(SoundKeys.parse("two words.here!").isEmpty());
    }
}
