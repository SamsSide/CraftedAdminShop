package net.samsside.craftedadminshop.purchase;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OwnershipTest {

    private static final String NODE = "cc.tag.wizard";

    @Test
    void wildcardDoesNotOwn() {
        assertFalse(Ownership.decide(NODE, true, "*"));
        assertFalse(Ownership.decide(NODE, true, "cc.*"));
        assertFalse(Ownership.decide(NODE, true, "cc.tag.*"));
    }

    @Test
    void exactNodeOwns() {
        assertTrue(Ownership.decide(NODE, true, "cc.tag.wizard"));
        assertTrue(Ownership.decide(NODE, true, "CC.Tag.Wizard"), "LuckPerms node keys are case-insensitive");
    }

    @Test
    void falseOrUndefinedNeverOwns() {
        assertFalse(Ownership.decide(NODE, false, "cc.tag.wizard"), "negated exact node");
        assertFalse(Ownership.decide(NODE, true, null), "no deciding node");
        assertFalse(Ownership.decide(NODE, true, ""));
        assertFalse(Ownership.decide(null, true, "cc.tag.wizard"));
        assertFalse(Ownership.decide(NODE, true, "cc.tag.wizard2"));
        assertFalse(Ownership.decide(NODE, true, "cc.tag.wizard "));
    }

    @Test
    void aWildcardConfiguredAsTheNodeNeverOwns() {
        assertFalse(Ownership.decide("*", true, "*"));
        assertFalse(Ownership.decide("cc.*", true, "cc.*"));
        assertFalse(Ownership.decide("", true, ""));
    }
}
