package net.samsside.craftedadminshop.config;

/**
 * One validated currency from {@code config.yml}. Text fields are never null: a field that does not
 * apply to the type is the empty string.
 *
 * @param id            {@code [a-z0-9_]{1,32}}
 * @param type          how the currency is held
 * @param item          ITEM only: raw {@code itemsadder:<ns:id>} or {@code material:<MATERIAL>}, else ""
 * @param account       CRAFTEDECONOMY only: the CraftedEconomy system account, else ""
 * @param name          plural word ("diamonds")
 * @param nameSingular  singular word ("diamond")
 * @param amountFormat  MiniMessage around {@code <amount>}
 * @param icon          ItemsAdder font image id ({@code namespace:image}) or "" for none
 * @param bedrockSymbol plain text symbol used when the icon is unavailable or for Bedrock when
 *                      {@code bedrock.unicode-fallback} is on
 */
public record CurrencyDef(String id, CurrencyType type, String item, String account, String name,
                          String nameSingular, String amountFormat, String icon, String bedrockSymbol) {
}
