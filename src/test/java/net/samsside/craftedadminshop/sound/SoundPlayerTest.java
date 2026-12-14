package net.samsside.craftedadminshop.sound;

import net.kyori.adventure.sound.Sound;
import net.samsside.craftedadminshop.config.ConfigFiles;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.config.SoundEvent;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SoundPlayerTest {

    private static Settings settings(String sounds) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(sounds);
        return Settings.from(config, w -> {
        });
    }

    @Test
    void anAudibleEventIsAMasterSoundWithTheConfiguredVolumeAndPitch() {
        Settings defaults = ConfigFiles.defaults().settings();

        Sound sound = SoundPlayer.sound(defaults, SoundEvent.BACK).orElseThrow();

        assertEquals("minecraft:ui.button.click", sound.name().asString());
        assertEquals(Sound.Source.MASTER, sound.source());
        assertEquals(0.4f, sound.volume(), 0.0001f);
        assertEquals(0.8f, sound.pitch(), 0.0001f);
    }

    @Test
    void everyEventPlaysFromTheBundledDefaults() {
        Settings defaults = ConfigFiles.defaults().settings();
        List<SoundEvent> silent = new ArrayList<>();
        for (SoundEvent event : SoundEvent.values()) {
            if (SoundPlayer.sound(defaults, event).isEmpty()) {
                silent.add(event);
            }
        }
        assertTrue(silent.isEmpty(), silent.toString());
    }

    @Test
    void nothingPlaysWhenSoundsAreDisabled() throws Exception {
        Settings off = settings("sounds:\n  enabled: false\n");

        for (SoundEvent event : SoundEvent.values()) {
            assertEquals(Optional.empty(), SoundPlayer.sound(off, event), event.toString());
        }
    }

    @Test
    void aSilentEventPlaysNothingButItsNeighboursStillDo() throws Exception {
        Settings quiet = settings("sounds:\n  click:\n    sound: \"\"\n");

        assertEquals(Optional.empty(), SoundPlayer.sound(quiet, SoundEvent.CLICK));
        assertTrue(SoundPlayer.sound(quiet, SoundEvent.BACK).isPresent());
    }

    @Test
    void anUnknownVanillaSoundIsSilentAndWarnsOnce() throws Exception {
        Settings typo = settings("sounds:\n  click:\n    sound: \"ui.button.clik\"\n"
                + "  back:\n    sound: \"crafteddesign:menu_back\"\n");
        List<String> warnings = new ArrayList<>();
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override public void publish(LogRecord record) { warnings.add(record.getMessage()); }
            @Override public void flush() { }
            @Override public void close() { }
        });
        // Only the bundled vanilla keys are "registered" here; a resource-pack namespace is never checked.
        Set<String> registered = Set.of("minecraft:ui.button.click");
        SoundPlayer player = new SoundPlayer(() -> typo, key -> registered.contains(key.asString()), logger);

        assertEquals(Optional.empty(), player.checked(SoundEvent.CLICK));
        assertEquals(Optional.empty(), player.checked(SoundEvent.CLICK));
        assertEquals(1, warnings.size(), "one warning, not one per click: " + warnings);
        assertTrue(warnings.get(0).contains("ui.button.clik"), warnings.get(0));
        assertTrue(player.checked(SoundEvent.BACK).isPresent(), "resource-pack sounds play unchecked");
    }
}
