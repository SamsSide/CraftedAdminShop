package net.samsside.craftedadminshop.purchase;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandSafetyTest {

    private static final UUID ID = UUID.fromString("0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0");

    @Test
    void refusesInjection() {
        assertFalse(CommandSafety.safeName("a b"));
        assertFalse(CommandSafety.safeName("a;b"));
        assertFalse(CommandSafety.safeName("§a"));
        assertFalse(CommandSafety.safeName("abcdefghijklmnopq"), "17 characters");
        assertFalse(CommandSafety.safeName("Steve\n"), "trailing newline");
        assertFalse(CommandSafety.safeName("Steve\nop Steve"));
        assertFalse(CommandSafety.safeName(""));
        assertFalse(CommandSafety.safeName(null));
        assertFalse(CommandSafety.safeName("."));
        assertFalse(CommandSafety.safeName("..Steve"));
        assertFalse(CommandSafety.safeName("Ste.ve"));
        assertFalse(CommandSafety.safeName("{uuid}"));
        assertFalse(CommandSafety.safeName("Stéve"));
        assertFalse(CommandSafety.safeName("Ste١ve"), "non-ASCII digit");
    }

    @Test
    void acceptsFloodgateDot() {
        assertTrue(CommandSafety.safeName(".Steve"));
        assertTrue(CommandSafety.safeName(".abcdefghijklmnop"), "dot plus 16");
        assertTrue(CommandSafety.safeName("Steve_123"));
        assertTrue(CommandSafety.safeName("abcdefghijklmnop"), "16 characters");
        assertTrue(CommandSafety.safeName("a"));
    }

    @Test
    void fillReplacesEveryPlaceholder() {
        assertEquals("lp user .Steve permission set cc.tag.x true # " + ID + " .Steve",
                CommandSafety.fill("lp user {player} permission set cc.tag.x true # {uuid} {player}", ".Steve", ID));
        assertEquals("say hi", CommandSafety.fill("say hi", "Steve", ID));
    }

    @Test
    void fillRefusesAnUnsafeName() {
        assertThrows(IllegalArgumentException.class, () -> CommandSafety.fill("give {player} x", "a;op b", ID));
        assertThrows(IllegalArgumentException.class, () -> CommandSafety.fill("give {player} x", null, ID));
        assertThrows(IllegalArgumentException.class, () -> CommandSafety.fill(null, "Steve", ID));
        assertThrows(IllegalArgumentException.class, () -> CommandSafety.fill("give {uuid}", "Steve", null));
    }
}
