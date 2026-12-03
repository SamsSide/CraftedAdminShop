# CraftedAdminShop

A console-driven admin shop **backend** for Paper 1.21.11.

CraftedAdminShop has **no player-facing buy or sell commands**. The front end is a
[DeluxeMenus](https://www.spigotmc.org/resources/deluxemenus.11734/) GUI that you configure yourself.
When a player clicks an item in that GUI, DeluxeMenus fires a console command at this plugin. This
plugin then looks up the configured **shop entry**, checks the player's balance (through Vault) and
their inventory, and either completes the transaction or rejects it with a configurable message.

DeluxeMenus is only the button. This plugin is the part that cannot be lied to.

- **Author:** SamsSide
- **Version:** 1.0.1
- **Licence:** MIT

## Requirements

- **Server:** Paper (or a Paper fork) for Minecraft 1.21.11. Built against `paper-api 1.21.11`,
  `api-version: '1.21'`.
- **Java:** 21 or newer.
- **Vault** plus an economy plugin that registers with it. Vault is a soft dependency, so the plugin
  enables without it, but every buy and sell is then rejected with `economy-unavailable`.
- **Optional:** [DeluxeMenus](https://www.spigotmc.org/resources/deluxemenus.11734/) (or anything else
  that can run console commands) as the front end, PlaceholderAPI for the price placeholders, and
  ItemsAdder for custom-item entries.

## Installation

1. Download `CraftedAdminShop-<version>.jar` from the
   [Releases](https://github.com/SamsSide/CraftedAdminShop/releases) page.
2. Put it in your server's `plugins/` folder, next to Vault and your economy plugin.
3. Restart the server. `plugins/CraftedAdminShop/config.yml` and `messages.yml` are created.
4. Add your shop entries to `config.yml`, wire your DeluxeMenus items to the console commands below,
   then run `/cas reload`.

---

## How it fits together

Every shop entry is a **fixed bundle**: one item, one quantity, and up to two prices. There is no
quantity argument on the command — the bundle size comes from the config. The player name is required
because the console has no player context; DeluxeMenus supplies it with `%player_name%`.

```
craftedadminshop buy  <entryId> <playerName>
craftedadminshop sell <entryId> <playerName>
```

A DeluxeMenus item that sells a player 20 diamonds for 500:

```yaml
diamonds_buy:
  material: DIAMOND
  amount: 20
  slot: 10
  display_name: "&b20 Diamonds"
  lore:
    - "&7Buy:  &a%craftedadminshop_buyprice_diamonds20%"
    - "&7Sell: &a%craftedadminshop_sellprice_diamonds20%"
  left_click_commands:
    - "[console] craftedadminshop buy diamonds20 %player_name%"
  right_click_commands:
    - "[console] craftedadminshop sell diamonds20 %player_name%"
```

The `%craftedadminshop_*%` placeholders let the GUI read its prices straight from this plugin's
config, so the menu and the backend can never drift apart.

---

## Commands

All sub-commands live under one root command, `/craftedadminshop`, aliased `/cas`. They are designed
to be dispatched from console, but are safe when an operator types them.

| Command | Permission | What it does |
|---|---|---|
| `/craftedadminshop buy <entryId> <playerName>` | `craftedadminshop.buy` | Charges the player the entry's `buy-price` and gives them the bundle. |
| `/craftedadminshop sell <entryId> <playerName>` | `craftedadminshop.sell` | Takes the bundle from the player and pays them the entry's `sell-price`. |
| `/craftedadminshop reload` | `craftedadminshop.reload` | Reloads `config.yml` and `messages.yml` and rebuilds the entry map. No restart, no database. |

Entry IDs are matched **case-insensitively**. Every argument is tab-completed, and suggestions only
ever appear for a sender who holds the matching permission: a player without `craftedadminshop.sell`
sees no `sell` sub-command, no entry IDs after it, and no player names.

## Permissions

| Node | Default | Grants |
|---|---|---|
| `craftedadminshop.buy` | `op` | Running the `buy` sub-command. |
| `craftedadminshop.sell` | `op` | Running the `sell` sub-command. |
| `craftedadminshop.reload` | `op` | Running the `reload` sub-command. |

The console holds every permission, which is how DeluxeMenus triggers transactions on behalf of
players who hold none of these nodes themselves. A player can never invoke a transaction directly.

---

## `config.yml`

```yaml
# Internal schema version. The plugin maintains it; do not edit by hand.
config-version: 1

settings:
  # Used only by the %currency% placeholder in messages.yml. The singular form
  # is used when a price is exactly 1.
  currency-name-singular: "diamond"
  currency-name-plural: "diamonds"

  # Log every completed buy and sell to console: who, entry ID, quantity, price.
  log-transactions: true

  # Sound played to the player when their buy OR sell succeeds. Accepts the
  # vanilla underscore form (ENTITY_PLAYER_LEVELUP), the dotted key form
  # (entity.player.levelup), or a "minecraft:" prefix. Set to "" to disable.
  # Volume and pitch are fixed at 1.0; only the transacting player hears it.
  # An unknown name disables the sound and logs a warning on startup/reload.
  sound-on-success: ENTITY_PLAYER_LEVELUP

shop-entries:
  diamonds20:
    item: DIAMOND
    amount: 20
    buy-price: 500
    sell-price: 250
    display-name: "20 Diamonds"

  goldencarrots20:
    item: GOLDEN_CARROT
    amount: 20
    buy-price: 100
    sell-price: 40
    display-name: "20 Golden Carrots"

  # Only loads when ItemsAdder is installed and this item exists in its registry.
  # rubies5:
  #   item: craftedsurvival:ruby
  #   amount: 5
  #   buy-price: 1000
  #   sell-price: 450
  #   display-name: "5 Rubies"
```

### Entry keys

| Key | Required | Meaning |
|---|---|---|
| `item` | yes | Either a vanilla Bukkit `Material` (`DIAMOND`) or an ItemsAdder namespaced ID (`craftedsurvival:ruby`). **If the value contains a `:` it is treated as an ItemsAdder ID**, otherwise as a `Material`. This is the only key that differs between vanilla and custom items. |
| `amount` | yes | Whole number, 1 or greater. The fixed bundle size per transaction. |
| `buy-price` | no | Number, 0 or greater. **Omit to make the entry sell-only** — a `buy` is then rejected with `entry-not-buyable`. |
| `sell-price` | no | Number, 0 or greater. **Omit to make the entry buy-only** — a `sell` is then rejected with `entry-not-sellable`. |
| `display-name` | no | Friendly name used by `%item%` and `%craftedadminshop_name_<id>%`. Defaults to a title-cased material name (`Golden Carrot`), or the ItemsAdder display name. |

At least one of `buy-price` / `sell-price` must be present.

### Entry ID rules

- The config key **is** the entry ID, and it is matched case-insensitively. `Diamonds20` and
  `diamonds20` are the same entry; two entries whose IDs differ only by case are a conflict and the
  second is skipped.
- Not to be confused with an ItemsAdder namespaced ID, which is the *value* of `item`.

### Validation

Every entry is validated on load. An entry is **skipped with a console warning** — and thereafter
behaves as if it were never configured (`unknown-entry`) — if:

- `amount` is missing, not a whole number, or below 1
- a price is present but not a number, or is negative
- neither price is present
- `item` is missing, is not a real material, or is a material that cannot exist as an item (`AIR`, `WATER`)
- `item` looks like an ItemsAdder ID but is not a valid `namespace:id`
- its ID collides with an earlier entry, case-insensitively

The rest of the file still loads and the plugin still enables. The console reports how many entries
loaded, how many were skipped, how many are waiting on ItemsAdder, and how many are inactive.

### Auto-merge

On every startup and reload, the `config.yml` bundled in the jar is merged into yours:

- keys you are missing are **added**, with their explanatory comments
- every value you have set is **preserved**
- every comment you have written is **preserved**
- keys you added that the plugin does not know about are **left alone**
- the `shop-entries` section is **never touched** — an example entry you deleted stays deleted

`messages.yml` follows the same rules (it has no protected section, since all of its keys are
plugin-defined).

---

## `messages.yml`

Every player-visible and operator-visible string lives here. None are hard-coded.

### Formatting

Two formats are supported, and you can **mix them on the same line**:

- **MiniMessage** — `<red>text</red>`, `<#ff8800>hex</#ff8800>`, `<bold>`, `<gradient:...>`
- **Legacy codes** — `&c`, `&l`, `§a`, `&#ff8800`, and the expanded `&x&f&f&8&8&0&0` hex form

Legacy codes are rewritten into MiniMessage before rendering, so `&cCost: <gold>%price%</gold>` works
exactly as you would expect. To print a literal `<`, escape it as `\<`.

Setting any message to an empty string (`""`) suppresses it entirely.

### Keys

| Key | Sent when | Placeholders |
|---|---|---|
| `prefix` | Prepended to every message below. | — |
| `buy-success` | A purchase completed. | `%amount%` `%item%` `%price%` `%new_balance%` `%currency%` `%id%` `%player%` |
| `sell-success` | A sale completed. | `%amount%` `%item%` `%price%` `%new_balance%` `%currency%` `%id%` `%player%` |
| `insufficient-funds` | Buy rejected: cannot afford it. Nothing charged. | `%item%` `%price%` `%balance%` `%shortfall%` `%currency%` `%amount%` `%id%` `%player%` |
| `inventory-full` | Buy rejected: no room for the whole bundle. Nothing charged, nothing given. | `%item%` `%amount%` `%id%` `%player%` |
| `not-enough-items` | Sell rejected: the player lacks the full bundle. Nothing removed. | `%item%` `%amount%` `%has%` `%id%` `%player%` |
| `entry-not-buyable` | The entry exists but has no `buy-price`. | `%id%` `%item%` `%player%` |
| `entry-not-sellable` | The entry exists but has no `sell-price`. | `%id%` `%item%` `%player%` |
| `unknown-entry` | The entry ID does not exist, or failed validation on load. | `%id%` `%player%` |
| `item-unavailable` | The entry's item cannot be resolved: ItemsAdder is missing, still loading, or the item was removed. | `%item%` `%id%` `%player%` |
| `player-not-found` | The named player is offline or does not exist. | `%player%` |
| `economy-unavailable` | Vault or its economy provider is missing, or a transaction was refused. | `%player%` `%id%` |
| `transaction-in-progress` | A second transaction fired for a player while their first was still running. | `%player%` |
| `reload-success` | `/cas reload` succeeded. | `%entries%` |
| `reload-failed` | `/cas reload` failed; the previous config stays live. | `%error%` |
| `no-permission` | The sender lacks the node for that sub-command. | — |
| `player-only` | Reserved. No current sub-command requires player context. | — |
| `usage-root`, `usage-buy`, `usage-sell`, `usage-reload` | The command was malformed. | — |
| `placeholder-na` | Returned by `%craftedadminshop_*%` for an unknown entry or a missing price. Keep this plain text. | — |

Failure messages are sent to the player **and** echoed to whoever dispatched the command, so the
player learns why their click did nothing and the console keeps a record. Success messages go to the
player only; use `settings.log-transactions` for the console record.

---

## The sell item-match rule

**This is the rule that stops players selling valuable items at plain-item prices. Read it.**

**A vanilla entry accepts only plain, unmodified stacks of exactly that material.** A stack is
compared against a freshly created one, which rejects, in a single comparison:

- custom display names
- lore
- enchantments
- attribute modifiers
- custom model data
- damage, on damageable items
- unbreakable flags
- any other metadata, including kinds added by future Minecraft versions

It additionally rejects **ItemsAdder items**, even when they are built on the same base material. A
custom item that uses `PAPER` as its base can never be consumed by a vanilla `PAPER` entry.

**An ItemsAdder entry matches purely on the namespaced ID.** The "plain" checks are not applied,
because ItemsAdder items legitimately carry model data and lore. An ItemsAdder entry can never
consume a plain vanilla stack of its base material either.

A consequence worth knowing: materials that inherently carry metadata — potions, enchanted books,
fireworks — are not suitable as vanilla entries, because no such stack is ever "plain". Use an
ItemsAdder entry for those.

Only the 36 main inventory slots participate in a buy or a sell. Armour and the off-hand are never
filled by a purchase, and never drained by a sale.

## Transaction safety

The step order in each transaction is a safety property, not an implementation detail.

**Buy:** resolve the item → check inventory space → check funds → withdraw → give.
Nothing is charged until the whole bundle is known to fit; nothing is given until the money is known
to have left. Partial bundles are never handed out, and overflow is never dropped on the ground. If
the give somehow fails after a successful withdrawal, the inventory is rolled back and the money is
refunded.

**Sell:** verify the full bundle is held → remove it → deposit.
Nothing is paid until the items are gone. The removal is computed against a detached copy and only
written back once it is known to succeed, so a shortfall discovered midway cannot half-drain an
inventory. If the deposit fails, the items are returned.

Each player holds a short in-memory **transaction lock**, so a rapid double-click in the GUI — which
dispatches the console command twice — cannot interleave two transactions. The second is rejected
with `transaction-in-progress`. All inventory and economy mutation happens on the main thread.

---

## Integrations

### Vault — required for transactions

CraftedAdminShop reads balances, withdraws and deposits **only** through the Vault `Economy` service.
It never references a concrete economy plugin. Whatever provider you have registered with Vault is
what it uses.

If Vault or its economy provider is absent, the plugin still enables and every buy and sell is
rejected cleanly with `economy-unavailable`. Availability is re-checked before every transaction, so
a provider that disappears mid-session degrades gracefully rather than throwing.

### PlaceholderAPI — optional

Registers the expansion `craftedadminshop`. Entry IDs are case-insensitive and may contain
underscores.

| Placeholder | Returns |
|---|---|
| `%craftedadminshop_buyprice_<entryId>%` | The entry's buy price, or `placeholder-na` if it is not buyable. |
| `%craftedadminshop_sellprice_<entryId>%` | The entry's sell price, or `placeholder-na` if it is not sellable. |
| `%craftedadminshop_amount_<entryId>%` | The bundle size. |
| `%craftedadminshop_name_<entryId>%` | The entry's display name. |

An unknown entry yields `placeholder-na` (default `N/A`). If PlaceholderAPI is absent, registration
is skipped and the plugin logs a single info line.

### ItemsAdder — optional

Set an entry's `item` to a `namespace:id` to trade a custom item. Buying gives clones of the
registered custom item; selling matches strictly by namespaced ID.

ItemsAdder registers its items **asynchronously, after the server has started**, so a custom item
legitimately does not resolve while this plugin is enabling. Such entries are therefore never
condemned at enable time: they are deferred, and re-checked when ItemsAdder fires
`ItemsAdderLoadDataEvent` — which also covers `/iareload` and `/iazip`.

If ItemsAdder is **not installed**, entries referencing it are reported as inactive at load, and any
attempt to use one is rejected with `item-unavailable`. The plugin never falls back to the base
material, and never charges for an item it cannot deliver. Vanilla entries continue to work normally.

The ItemsAdder API is a compile-time-only dependency and is never shaded into the jar. All calls into
it are isolated behind a wrapper that is loaded only once ItemsAdder is confirmed enabled, so no
`dev.lone.*` class is ever touched on a server without it.

---

## Building from source

Needs JDK 21 or newer and Maven.

```bash
mvn -B package
```

Produces `target/CraftedAdminShop-<version>.jar`. Vault, PlaceholderAPI and ItemsAdder are all
`provided` scope; none are bundled. The ItemsAdder API comes from JitPack
(`com.github.LoneDev6:api-itemsadder`).

## Licence

MIT — see [LICENSE](LICENSE).
