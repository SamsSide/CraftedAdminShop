package net.samsside.craftedadminshop.shop;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static net.samsside.craftedadminshop.shop.ShopFixtures.entry;
import static net.samsside.craftedadminshop.shop.ShopFixtures.shop;
import static net.samsside.craftedadminshop.shop.ShopFixtures.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopCatalogTest {

    @TempDir
    File dir;

    private final ShopCatalog catalog = new ShopCatalog();

    private LoadReport load() {
        return ShopLoader.loadAll(dir, ShopFixtures.settings());
    }

    @Test
    void generationIncrementsOnSwap() throws IOException {
        write(dir, "a.yml", shop(entry("x", "")));
        assertEquals(0, catalog.generation());
        assertTrue(catalog.shops().isEmpty());

        ShopCatalog.ReloadResult first = catalog.swap(load());
        assertEquals(1, first.generation());
        assertEquals(1, catalog.generation());
        assertEquals(1, first.shopCount());
        assertTrue(first.applied());

        assertEquals(2, catalog.swap(load()).generation());
        assertEquals(2, catalog.generation());
        assertTrue(catalog.shop("a").isPresent());
        assertTrue(catalog.entry("a", "x").isPresent());
        assertTrue(catalog.entry("a", "nope").isEmpty());
        assertTrue(catalog.entry("nope", "x").isEmpty());
    }

    @Test
    void failedShopKeepsPreviousCopy() throws IOException {
        write(dir, "a.yml", shop(entry("x", "")));
        write(dir, "b.yml", shop(entry("y", "")));
        catalog.swap(load());
        Shop oldB = catalog.shop("b").orElseThrow();

        write(dir, "a.yml", shop(entry("x2", "")));          // changed and valid
        write(dir, "b.yml", "currency: gems\nentries: [oops\n"); // now broken
        write(dir, "c.yml", "currency: nope\n");              // new and broken: no previous copy
        ShopCatalog.ReloadResult result = catalog.swap(load());

        assertSame(oldB, catalog.shop("b").orElseThrow(), "the broken shop keeps its previous copy");
        assertTrue(catalog.entry("a", "x2").isPresent(), "the good shop is updated");
        assertTrue(catalog.entry("a", "x").isEmpty());
        assertTrue(catalog.shop("c").isEmpty());
        assertEquals(List.of("b"), result.keptPrevious());
        assertEquals(List.of("c"), result.failedWithoutPrevious());
        assertEquals(2, result.errors().size());
        assertEquals(2, result.shopCount());
        assertEquals(2, catalog.generation());
        assertEquals(List.of("a", "b"), catalog.shops().stream().map(Shop::id).toList());
    }

    @Test
    void deletedShopFileIsDropped() throws IOException {
        write(dir, "a.yml", shop(entry("x", "")));
        File b = write(dir, "b.yml", shop(entry("y", "")));
        catalog.swap(load());

        assertTrue(b.delete());
        catalog.swap(load());

        assertTrue(catalog.shop("b").isEmpty());
        assertTrue(catalog.shop("a").isPresent());
    }

    @Test
    void unreadableFolderChangesNothing() throws IOException {
        write(dir, "a.yml", shop(entry("x", "")));
        catalog.swap(load());

        ShopCatalog.ReloadResult result = catalog.swap(ShopLoader.loadAll(new File(dir, "gone"), ShopFixtures.settings()));

        assertFalse(result.applied());
        assertEquals(1, catalog.generation());
        assertTrue(catalog.shop("a").isPresent());
    }

    @Test
    void swapUsesTheGivenPreviousMap() throws IOException {
        write(dir, "a.yml", shop(entry("x", "")));
        Shop old = ShopLoader.loadAll(dir, ShopFixtures.settings()).shops().get("a");
        LoadReport failed = new LoadReport(Map.of(), Set.of("a"), List.of(), List.of("Shop file a.yml skipped: x"),
                List.of(), true);

        catalog.swap(failed, Map.of("a", old));

        assertSame(old, catalog.shop("a").orElseThrow());
    }
}
