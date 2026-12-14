package net.samsside.craftedadminshop.integration;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LuckPermsGatewayTest {

    @Test
    void differentNamesGiveTheWarning() {
        assertEquals(Optional.of("server-context 'X' differs from LuckPerms' server name 'Y': permission grants "
                + "will not show as owned here."), LuckPermsGateway.contextMismatch("X", "Y"));
    }

    @Test
    void matchingNamesIgnoringCaseAndSpacesGiveNothing() {
        assertEquals(Optional.empty(), LuckPermsGateway.contextMismatch("redsmp", "redsmp"));
        assertEquals(Optional.empty(), LuckPermsGateway.contextMismatch("RedSMP", " redsmp "));
    }

    @Test
    void blankContextOrNoLuckPermsNameGiveNothing() {
        assertEquals(Optional.empty(), LuckPermsGateway.contextMismatch("", "redsmp"));
        assertEquals(Optional.empty(), LuckPermsGateway.contextMismatch("redsmp", null));
        assertEquals(Optional.empty(), LuckPermsGateway.contextMismatch("redsmp", " "));
    }

    @Test
    void warnLogsOneWarningOnlyWhenHookedAndDifferent() {
        List<LogRecord> records = new ArrayList<>();
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord r) {
                records.add(r);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });

        LuckPermsGateway.warnIfContextDiffers(Optional.empty(), "redsmp", logger);
        LuckPermsGateway.warnIfContextDiffers(Optional.of(named("redsmp")), "redsmp", logger);
        assertTrue(records.isEmpty());

        LuckPermsGateway.warnIfContextDiffers(Optional.of(named("hub")), "redsmp", logger);
        assertEquals(1, records.size());
        assertEquals(Level.WARNING, records.get(0).getLevel());
        assertTrue(records.get(0).getMessage().contains("'redsmp' differs from LuckPerms' server name 'hub'"));
    }

    private static LuckPermsGateway named(String name) {
        return new LuckPermsGateway() {
            @Override
            public String serverName() {
                return name;
            }

            @Override
            public boolean owns(Player player, String node, boolean global) {
                return false;
            }

            @Override
            public CompletableFuture<Boolean> grant(UUID player, String node, boolean global, String serverContext) {
                return CompletableFuture.completedFuture(false);
            }
        };
    }
}
