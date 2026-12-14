package net.samsside.craftedadminshop.integration;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemRefTest {

    @Test
    void parsesBothForms() {
        assertEquals(Optional.of(new ItemRef.ItemsAdderRef("myitems:ruby")), ItemRef.parse("itemsadder:myitems:ruby"));
        assertEquals(Optional.of(new ItemRef.ItemsAdderRef("my_pack.v2:gem-red/big")),
                ItemRef.parse("itemsadder:my_pack.v2:gem-red/big"));
        assertEquals(Optional.of(new ItemRef.ItemsAdderRef("myitems:ruby")), ItemRef.parse(" ItemsAdder:MyItems:Ruby "));
        assertEquals(Optional.of(new ItemRef.MaterialRef(Material.DIAMOND)), ItemRef.parse("material:DIAMOND"));
        assertEquals(Optional.of(new ItemRef.MaterialRef(Material.EMERALD)), ItemRef.parse("material:emerald"));
    }

    @Test
    void rejectsGarbage() {
        for (String raw : new String[]{null, "", "   ", "DIAMOND", "minecraft:diamond", "itemsadder:", "itemsadder:ruby",
                "itemsadder:ns:", "itemsadder::id", "itemsadder:ns:id:extra", "itemsadder:n s:id", "material:",
                "material:NOT_A_THING", "material:AIR", "material:CAVE_AIR", "material:diamond sword",
                "material:LEGACY_DIAMOND"}) {
            assertTrue(ItemRef.parse(raw).isEmpty(), "should reject: " + raw);
        }
    }
}
