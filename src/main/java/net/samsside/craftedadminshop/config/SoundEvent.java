package net.samsside.craftedadminshop.config;

/**
 * The shared menu sound set (one sound per click; a result sound replaces the click sound; filler and empty slots
 * are silent). Each event has a {@code sounds.<config-key>} section in {@code config.yml}; the defaults here are
 * Sam's network-wide set (14 Dec 2026) and match the bundled file. Lives in {@code config} so the menus and the
 * purchase pipeline can both use it without depending on each other.
 */
public enum SoundEvent {
    /** A shop menu opened (from {@code /cas open}, an NPC ...). */
    OPEN("open", "item.book.page_turn", 0.6f, 1.0f),
    /** A button: a category tab, preview, try-on. */
    CLICK("click", "ui.button.click", 0.4f, 1.0f),
    /** Close, cancel, back. */
    BACK("back", "ui.button.click", 0.4f, 0.8f),
    /** Previous or next page. */
    PAGE("page", "item.book.page_turn", 0.6f, 1.3f),
    /** A purchase went through. */
    SUCCESS("success", "entity.experience_orb.pickup", 0.7f, 1.2f),
    /** A big reward (level-up, rare win, prize). */
    BIG_REWARD("big-reward", "entity.player.levelup", 0.7f, 1.0f),
    /** Refused: no money, no permission, locked, sold out. */
    ERROR("error", "block.note_block.bass", 0.8f, 0.6f),
    /** A setting switched on. */
    TOGGLE_ON("toggle-on", "block.note_block.pling", 0.6f, 1.6f),
    /** A setting switched off. */
    TOGGLE_OFF("toggle-off", "block.note_block.pling", 0.6f, 0.8f),
    /** The "Are you sure?" screen opened. */
    CONFIRM("confirm", "block.note_block.chime", 0.6f, 1.0f);

    private final String configKey;
    private final String defaultSound;
    private final float defaultVolume;
    private final float defaultPitch;

    SoundEvent(String configKey, String defaultSound, float defaultVolume, float defaultPitch) {
        this.configKey = configKey;
        this.defaultSound = defaultSound;
        this.defaultVolume = defaultVolume;
        this.defaultPitch = defaultPitch;
    }

    /** The key under {@code sounds:} in config.yml. */
    public String configKey() {
        return configKey;
    }

    /** The vanilla sound key used when the config has none. */
    public String defaultSound() {
        return defaultSound;
    }

    public float defaultVolume() {
        return defaultVolume;
    }

    public float defaultPitch() {
        return defaultPitch;
    }
}
