package net.samsside.craftedadminshop.shop;

import java.util.Arrays;
import java.util.Objects;

/** One thing a purchase hands over. Grants apply in the order they are listed. */
public sealed interface Grant {

    /**
     * Items added to the inventory (space is checked first).
     *
     * @param itemRef  raw {@code itemsadder:<ns:id>} or {@code material:<NAME>}; "" when {@code itemData} is used
     * @param itemData {@code ItemStack#serializeAsBytes} of the exact item; empty when {@code itemRef} is used
     * @param amount   1..2304
     */
    record ItemGrant(String itemRef, byte[] itemData, int amount) implements Grant {

        public ItemGrant {
            Objects.requireNonNull(itemRef, "itemRef");
            itemData = itemData.clone();
        }

        @Override
        public byte[] itemData() {
            return itemData.clone();
        }

        /** True when the item is an exact serialized copy rather than a reference. */
        public boolean hasData() {
            return itemData.length > 0;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof ItemGrant grant && amount == grant.amount && itemRef.equals(grant.itemRef)
                    && Arrays.equals(itemData, grant.itemData);
        }

        @Override
        public int hashCode() {
            return Objects.hash(itemRef, Arrays.hashCode(itemData), amount);
        }

        @Override
        public String toString() {
            return "ItemGrant[itemRef=" + itemRef + ", itemData=" + itemData.length + " bytes, amount=" + amount + "]";
        }
    }

    /**
     * A LuckPerms permission node set to true. Makes the entry one-time.
     *
     * @param node   {@code [a-z0-9._-]{1,128}}
     * @param global true = no {@code server} context; false = the configured server context
     */
    record PermissionGrant(String node, boolean global) implements Grant {
    }

    /**
     * Marks a crate reward as owned through CraftedCratesAddon.
     *
     * @param rewardId the reward id, {@code [A-Za-z0-9_.-]{1,64}}
     */
    record CrateOwnershipGrant(String rewardId) implements Grant {
    }

    /**
     * A console command. {@code {player}} and {@code {uuid}} are filled in at purchase time.
     *
     * @param command the raw command, no leading slash handling here
     * @param space   free inventory slots the command needs, 0..36
     */
    record CommandGrant(String command, int space) implements Grant {
    }

    /**
     * A deposit of a {@code craftedeconomy} or {@code virtual} currency.
     *
     * @param currencyId an id from {@code config.yml}
     * @param amount     1..1,000,000,000
     */
    record CurrencyGrant(String currencyId, long amount) implements Grant {
    }
}
