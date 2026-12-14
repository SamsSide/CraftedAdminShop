package net.samsside.craftedadminshop.currency;

/**
 * One inventory slot as the item-currency matcher sees it (spec §9.4). Built on the main thread from the player's
 * real stacks; carries no Bukkit type so the removal plan stays pure.
 *
 * @param slot             the {@code PlayerInventory} slot index (0–35 storage, 36–39 armour, 40 off-hand)
 * @param matches          the stack is this currency (ItemsAdder id, or a plain unmodified material)
 * @param amount           the stack's size
 * @param storageOrOffhand true for storage and off-hand slots; armour slots are passed as false and never counted
 */
public record StackView(int slot, boolean matches, int amount, boolean storageOrOffhand) {
}
