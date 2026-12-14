package net.samsside.craftedadminshop.menu;

/**
 * The shared menu sound set (one sound per click; a result sound replaces the click sound; filler and empty slots
 * are silent). What each event sounds like is configured elsewhere ({@link MenuSounds}).
 */
public enum SoundEvent {
    /** A shop menu opened (from {@code /cas open}, an NPC …). */
    OPEN,
    /** A button: a category tab, preview, try-on. */
    CLICK,
    /** Close, cancel, back. */
    BACK,
    /** Previous or next page. */
    PAGE,
    /** A purchase went through. */
    SUCCESS,
    /** A big purchase went through. */
    BIG_REWARD,
    /** Refused. */
    ERROR,
    /** A setting switched on. */
    TOGGLE_ON,
    /** A setting switched off. */
    TOGGLE_OFF,
    /** The "Are you sure?" screen opened. */
    CONFIRM
}
