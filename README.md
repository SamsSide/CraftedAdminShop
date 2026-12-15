# CraftedAdminShop

Config-file shops for Paper, with their own chest menus, several kinds of currency, purchase limits and a
purchase log.

You write a shop as one YAML file. The plugin gives it a menu, charges the player, hands over what they bought and
records it, all in one locked step. If handing over the goods fails, the player is refunded. Things a player can only
own once (a permission-based title, a cosmetic) are checked for ownership, so nobody can buy them twice.

- **Author:** SamsSide
- **Version:** 2.1.0
- **Licence:** MIT

## What it does

- **Shops are files.** One file per shop in `plugins/CraftedAdminShop/shops/`. Any number of shops, each with its own
  currency, categories, items and prices. Edit a file, run `/cas reload`, done.
- **Its own menus.** Chest menus with a category picker, paging, an "Are you sure?" screen and a preview screen. No
  DeluxeMenus or other menu plugin is needed. Bedrock players (through Floodgate) get "Tap" wording instead of "Click".
- **Three kinds of currency.** A CraftedEconomy balance, an item taken from the inventory (an ItemsAdder item or a
  plain vanilla item), or a virtual balance this plugin keeps itself.
- **One locked purchase step.** Re-check, charge, grant, record. A player can never be charged twice by a double
  click, a lagging second click or a second open menu. If the first grant fails, the player gets their money back.
  If something fails halfway, the purchase goes to staff for review instead of being guessed at.
- **Ownership checks.** An entry that grants a permission is a one-time purchase. A player who already holds that
  permission sees "Owned" and cannot buy it again. Wildcard permissions (such as `*`) held by staff do not count as
  owning it.
- **Limits.** Per-player and global limits per day, week, month or in total, counted from the purchase log so they
  cannot drift.
- **Purchase log.** Every purchase is a database row, a console line and a line in a daily log file. Staff can look
  up a player's purchases with `/cas history` and settle stuck ones with `/cas review` and `/cas resolve`.
- **No player command.** Players never type anything. Shops open with `/cas open <shop> <player>` from the console,
  which is what NPC plugins run when someone clicks an NPC.

Selling items to the server is not part of 2.0.

## Requirements

- **Server:** Paper (or a fork) for Minecraft **26.3**. `api-version: '26.3'`.
- **Java:** **25** or newer.

Everything else is an optional soft dependency. The plugin enables without any of them; what is missing is switched off
and shown as "Not available right now" in the menu, and nothing is ever charged for something that cannot be delivered.

| Plugin | What it adds | Without it |
|---|---|---|
| **CraftedEconomy 1.3.0** | `craftedeconomy` currencies (a player's money balance), plus `currency` grants that pay out of it | Entries that use a `craftedeconomy` currency are unavailable. Item and virtual currencies still work. |
| **ItemsAdder** | `itemsadder:` icons, items, item currencies and the currency icons (font images) | Vanilla fallback icons are used. `itemsadder:` items and currencies are unavailable. Currency amounts show the plain `bedrock-symbol` text instead of an icon. |
| **LuckPerms** | `permission` grants and ownership checks | Entries with a `permission` grant are unavailable. |
| **PlaceholderAPI** | The `%craftedadminshop_...%` placeholders. Entry names and lore are also run through PlaceholderAPI for the viewer. | No placeholders; entry text is shown as written. |
| **floodgate** | Detects Bedrock players for "Tap" wording and, if you turn it on, plain Unicode currency symbols | Everyone is treated as a Java player. |

Vault is no longer used. DeluxeMenus is no longer needed.

## Installation

1. Download `CraftedAdminShop-2.1.0.jar` from the
   [Releases](https://github.com/SamsSide/CraftedAdminShop/releases) page.
2. Put it in your server's `plugins/` folder, alongside whichever soft dependencies you use.
3. Start the server. The plugin creates `config.yml`, `messages.yml`, `menus.yml` and a `shops/` folder with
   `shops/example.yml`.
4. Open `config.yml` and set up your currencies (see [Currencies](#currencies)). If you use LuckPerms, set
   `server-context` to your LuckPerms server name (the shipped default is `redsmp`).
5. Open the example shop in-game as an operator or from the console: `/cas open example <your name>`.
6. Copy `shops/example.yml` to make your own shops, edit them, and run `/cas reload`.

The example shop is only written when the `shops/` folder does not exist yet, so deleting `example.yml` later keeps it
deleted.

## Upgrading from 2.0

- **`menus.yml` is upgraded on first start** (version 1 to 2). The old file is copied to `menus-v1.yml.bak`. If you
  never edited it, it is replaced by the new default. Otherwise every value you left at the 2.0.0 default takes the
  new default (or goes, when 2.1 no longer has it: the bottom-row balance button, the category tab icon, the
  "Selected" line and the `category-other` hint), and every value you changed is kept. New sections (`picker`,
  `shop.icons.back`, `shop.icons.category-info`, `shop.category-title`) are added by the usual merge.
- **Shops with two or more categories open on a category picker** instead of a tab row; each category has its own
  paged menu with a back button. `cas open <shop> <player> <category>` still opens a category straight away.
- **Entry lore shows `Price: <price>`.** The "You need ... more" line is gone (the chat message on a click still says
  what is missing).
- **The entry rows have no filler**, and a shop that fits on one page always has room for one more item.

## Upgrading from 1.x

CraftedAdminShop 2.0 is largely a rewrite. Read this before you put it on a server that runs 1.x.

- **Your config and messages are migrated automatically on first start.** The old `config.yml` is renamed to
  `config-v1.yml.bak` and a fresh version 3 `config.yml` is written. The 1.x `settings.sound-on-success` is carried
  into `sounds.success.sound` and `settings.log-transactions` into `logging.console` (one console line per carried
  key). `messages.yml` is renamed `messages-v1.yml.bak` and a new one is written. Nothing is deleted; the `.bak` files
  stay for you to read.
- **The 1.x `shop-entries` are not loaded.** Rebuild them as a shop file in `shops/` (see
  [Shop files](#shop-files)). The `.bak` file still has your old entries to copy from.
- **The DeluxeMenus wiring is gone.** The plugin has its own menus now, so you can delete the DeluxeMenus menus that
  called it. Point your NPCs (or whatever opened those menus) at `cas open <shop> <player>` run as console.
- **The `buy` and `sell` console commands are gone.** So are the `craftedadminshop.buy`, `craftedadminshop.sell` and
  `craftedadminshop.reload` permissions (reload is now `craftedadminshop.admin.reload`) and the old
  `%craftedadminshop_buyprice_...%` style placeholders.
- **Selling to the server is not in 2.0.**
- **Vault is no longer used.** Money now comes from CraftedEconomy 1.3.0 (or an item or virtual currency).
- **Requirements went up** from Paper 1.21 and Java 21 to Paper 26.3 and Java 25.

---

## Commands

Root command `/craftedadminshop`, alias `/cas`. Every command works from the console. Tab-complete only ever suggests
what the sender may run. **There is no player command.**

| Command | Permission | What it does |
|---|---|---|
| `/cas open <shop> <player> [category]` | `craftedadminshop.admin.open` | Opens that shop for an online player, optionally on a category. This is what NPCs run, as console. When sent by console it ignores the shop's `open-permission`; a player sender must also hold it. |
| `/cas reload` | `craftedadminshop.admin.reload` | Reloads `config.yml`, `messages.yml`, `menus.yml`, every shop file and every currency. All or nothing: a shop that fails to load keeps its previous copy live and is reported (`reload.shop-failed`); a new shop that fails is reported with `reload.shop-failed-new`. The database is untouched. |
| `/cas history <player> [page]` | `craftedadminshop.admin.history` | The player's purchases, newest first, 10 a page: id, date, shop and entry, price, status. |
| `/cas review [page]` | `craftedadminshop.admin.review` | Lists purchases waiting for a staff check (status `REVIEW`), 10 a page. |
| `/cas resolve <purchaseId> <refund\|complete>` | `craftedadminshop.admin.review` | Settles one purchase in review: `refund` gives the player their payment back, `complete` marks it done after you have checked the grant. |
| `/cas currency <give\|take\|set\|balance> <player> <currency> [amount]` | `craftedadminshop.admin.currency` | Changes or reads a player's balance in a **virtual** currency. Offline players by exact name or UUID. |
| `/cas limits reset <player> <shop> <entry>` | `craftedadminshop.admin.limits` | Stops that player's past purchases of the entry counting towards its limits. The history is kept. |

## Permissions

Every node defaults to **op**, except the bypass node.

| Node | Default | Grants |
|---|---|---|
| `craftedadminshop.admin.command` | op | Running `/craftedadminshop` at all, so non-staff never see it. |
| `craftedadminshop.admin.open` | op | `/cas open` |
| `craftedadminshop.admin.reload` | op | `/cas reload` |
| `craftedadminshop.admin.history` | op | `/cas history` |
| `craftedadminshop.admin.review` | op | `/cas review` and `/cas resolve`, and the staff alert when a purchase needs checking |
| `craftedadminshop.admin.currency` | op | `/cas currency` |
| `craftedadminshop.admin.limits` | op | `/cas limits` |
| `craftedadminshop.admin` | op | Parent of all the `craftedadminshop.admin.*` nodes above |
| `craftedadminshop.bypass.limits` | **false** | Ignores purchase limits. For testing; it is not a child of `craftedadminshop.admin`. |

Players need no permission to use a shop once it is open. A shop can ask for one with `open-permission`, and an entry
with `buy-permission`.

---

## `config.yml`

The file is annotated in the jar and is the best reference for its comments. `config-version` is maintained by the
plugin; do not edit it.

```yaml
config-version: 3

# LuckPerms "server" context used for permission grants and ownership checks.
# Every permission this plugin grants is set with server=<this value>.
# Blank = permission grants unavailable (one error logged at startup).
server-context: redsmp

# Time zone for daily, weekly and monthly limits. Weeks are ISO weeks (Monday to
# Sunday); every period resets at 00:00 in this zone. Unknown zone = UTC + warning.
timezone: Europe/London

# Clicks on entries closer together than this are ignored, per player. 0-2000.
click-cooldown-ms: 300

# A charge or grant with no answer after this many seconds goes to /cas review
# rather than being guessed at. 3-60.
purchase-timeout-seconds: 10

confirm:
  # Shops without their own confirm-at ask "Are you sure?" at this price or more.
  # 0 = only one-time items ask.
  default-threshold: 0

# Menu and purchase sounds. Each event has a vanilla sound key, a volume (0-2)
# and a pitch (0.5-2); out-of-range values are clamped. sound: "" silences that
# event; an unknown key is silent and logs one warning. Sounds play only to the
# player who clicked.
sounds:
  enabled: true          # false = every menu and purchase sound off
  open:        { sound: item.book.page_turn,         volume: 0.6, pitch: 1.0 }   # a shop opens
  click:       { sound: ui.button.click,             volume: 0.4, pitch: 1.0 }   # a button
  back:        { sound: ui.button.click,             volume: 0.4, pitch: 0.8 }   # back, close, cancel
  page:        { sound: item.book.page_turn,         volume: 0.6, pitch: 1.3 }   # next or previous page
  success:     { sound: entity.experience_orb.pickup, volume: 0.7, pitch: 1.2 }  # a purchase went through
  big-reward:  { sound: entity.player.levelup,       volume: 0.7, pitch: 1.0 }   # a big reward
  error:       { sound: block.note_block.bass,       volume: 0.8, pitch: 0.6 }   # any refusal or failure
  toggle-on:   { sound: block.note_block.pling,      volume: 0.6, pitch: 1.6 }   # a setting switched on
  toggle-off:  { sound: block.note_block.pling,      volume: 0.6, pitch: 0.8 }   # a setting switched off
  confirm:     { sound: block.note_block.chime,      volume: 0.6, pitch: 1.0 }   # "Are you sure?" opened

logging:
  console: true          # one console line for every finished purchase
  file: true             # also append to logs/purchases-YYYY-MM-DD.log
  keep-days: 30          # daily files older than this are deleted at startup (1-3650)

bedrock:
  # Off: everybody, Java and Bedrock, sees the currency icon after an amount.
  # On: Floodgate (Bedrock) players get each currency's bedrock-symbol as text.
  unicode-fallback: false

currencies:
  money:
    type: craftedeconomy
    account: shop
    name: "money"
    name-singular: "money"
    amount-format: "<aqua><amount></aqua>"
    icon: ""
    bedrock-symbol: "♦"
```

The jar's `config.yml` writes each sound event on its own lines with a comment; the one-line form above is the same data. A shop itself uses `open`, `click`, `back`, `page`, `success`, `error` and `confirm`; the other events are part of the shared sound set and are there so the file matches it.

| Key | Default | Meaning |
|---|---|---|
| `server-context` | `redsmp` | LuckPerms `server` context for permission grants and ownership. `redsmp` is only the shipped default: set it to your own LuckPerms server name (`server:` in LuckPerms' `config.yml`). When the two differ, the console logs a warning at startup and on `/cas reload` (`server-context 'X' differs from LuckPerms' server name 'Y': permission grants will not show as owned here.`), because a granted entry would never count as owned on that server. |
| `timezone` | `Europe/London` | Zone used to decide when a day, week or month limit resets. |
| `click-cooldown-ms` | `300` | Minimum gap between entry clicks per player (0-2000, clamped). |
| `purchase-timeout-seconds` | `10` | How long an async charge or grant may take before the purchase goes to review (3-60, clamped). |
| `confirm.default-threshold` | `0` | Confirm price for shops without `confirm-at`. `0` means only one-time entries confirm. |
| `sounds.enabled` | `true` | Master switch for all sounds. |
| `sounds.<event>.sound` / `.volume` / `.pitch` | see above | Sound key, volume (0-2) and pitch (0.5-2) per event. |
| `logging.console` | `true` | An INFO line per finished purchase. |
| `logging.file` | `true` | Append to `logs/purchases-YYYY-MM-DD.log`. |
| `logging.keep-days` | `30` | Delete daily log files older than this (1-3650). |
| `bedrock.unicode-fallback` | `false` | See [Currencies](#currencies). |
| `currencies.<id>` | one `money` example | The currencies shops may charge in. |

On every start and reload the jar's `config.yml` is merged into yours: missing keys are added, every value and comment
you wrote is kept, and your `currencies` section is never touched (a currency you delete stays deleted).

### Currencies

Each key under `currencies:` is a currency id (lower case letters, digits and `_`, up to 32 characters). A currency
that is invalid is disabled with a warning, and shops that use it do not load. Amounts are whole numbers.

| Field | Used by | Meaning |
|---|---|---|
| `type` | all | `craftedeconomy`, `item` or `virtual` |
| `account` | `craftedeconomy` | The CraftedEconomy system account purchases are paid into. Refunds come back out of it. |
| `item` | `item` | What is taken from the inventory: `itemsadder:<namespace:id>` (matches by ItemsAdder id only) or `material:<MATERIAL>` (matches only items with no custom name, lore, item model or custom model data) |
| `name`, `name-singular` | all | The plural and singular word for the currency |
| `amount-format` | all | MiniMessage wrapped around the amount, where `<amount>` is the number with thousands separators, for example `<aqua><amount></aqua>` |
| `icon` | all | An ItemsAdder font image id (`namespace:image`) shown after the amount. `""` means no icon; the `bedrock-symbol` is used instead. |
| `bedrock-symbol` | all | Plain text symbol used when the icon is unavailable, or for Bedrock players when `bedrock.unicode-fallback` is on |

The three types:

- **`craftedeconomy`**: a player's CraftedEconomy 1.3.0 balance. Buying moves the money from the player to the system
  `account`; a refund moves it back. Needs CraftedEconomy.
- **`item`**: taken from the player's inventory. Only top-level stacks in the main inventory and off-hand are counted
  (never armour, and never anything inside a shulker box or bundle). The removal is all or nothing. Look-alikes
  (a renamed item) do not count.
- **`virtual`**: a balance the plugin keeps in its own database. Change it with `/cas currency` or a `currency` grant.
  Useful for points you hand out yourself.

An example with all three:

```yaml
currencies:
  money:                                # CraftedEconomy balance
    type: craftedeconomy
    account: shop
    name: "money"
    name-singular: "money"
    amount-format: "<aqua><amount></aqua>"
    icon: ""
    bedrock-symbol: "♦"
  emeralds:                             # taken from the inventory
    type: item
    item: "material:EMERALD"
    name: "emeralds"
    name-singular: "emerald"
    amount-format: "<green><amount></green>"
    icon: ""
    bedrock-symbol: "✦"
  points:                               # kept by this plugin
    type: virtual
    name: "points"
    name-singular: "point"
    amount-format: "<gold><amount></gold>"
    icon: ""
    bedrock-symbol: "✪"
```

**How an amount is drawn.** The same rule is used in menus, chat and the formatted placeholders:

- Normally everyone, Java and Bedrock, sees the amount in its `amount-format`, a space, then the `icon` image in white:
  for example an aqua `1,200` followed by the icon.
- The plain Unicode form, the amount followed by the `bedrock-symbol` (for example `1,200 ♦`), is used only in two
  cases: for Floodgate (Bedrock) players when `bedrock.unicode-fallback: true`, and for anyone when the icon cannot be
  found (ItemsAdder is missing, the image id is unknown, or `icon` is empty).
- It never writes a bare number, "$" or "coins".

---

## Shop files

One YAML file per shop in `plugins/CraftedAdminShop/shops/`. The file name is the shop id (`a-z`, `0-9`, `-` and `_`,
up to 32 characters). Entry and category ids use the same characters, up to 64. A shop's entry `name` and `lore` go
through PlaceholderAPI for the viewer when it is installed.

A complete shop with every key, with generic names:

```yaml
config-version: 1

# Menu title. MiniMessage or legacy & codes.
title: "<dark_gray>Garden Shop"

# The info button's icon: itemsadder:<namespace:id> or material:<MATERIAL>.
icon: "material:OAK_SAPLING"
description:
  - "<gray>Seeds, tools and a few extras."

# The default currency for entries (an id from config.yml).
currency: money

# "" = anyone may open it. Checked only when a player (not the console) runs /cas open.
open-permission: ""

# A purchase at or over this price asks "Are you sure?". 0 = use the config default.
confirm-at: 0

enabled: true

# Optional. list (default) = from the top left; centred = a fixed set, each short row centred.
layout: list

# Optional. No categories = one grid of entries. Two or more = a category picker first.
categories:
  seeds:
    name: "<green>Seeds"
    icon: "material:WHEAT_SEEDS"
    order: 1
  extras:
    name: "<gold>Extras"
    icon: "material:NAME_TAG"
    order: 2

entries:
  wheat_seeds:
    category: seeds              # required when the shop has categories
    order: 1                     # position within the category
    enabled: true
    icon: "material:WHEAT_SEEDS" # itemsadder:<ns:id> | material:<M> | icon-data: <base64 exact item>
    icon-amount: 16              # 1-64, the stack size drawn on the icon
    name: "<white>Wheat Seeds"
    lore:
      - "<gray>Sixteen seeds."
    price: 5
    currency: money              # optional; defaults to the shop's currency
    confirm: auto                # auto | always | never
    buy-permission: ""           # "" = anyone who can open the shop
    hide-when-locked: false      # true = hidden instead of shown as Locked
    preview-command: ""          # console command for the "Try it on" button; {player}
    limits:                      # optional; absent or 0 = no limit
      player: { total: 0, day: 5, week: 0, month: 0 }
      global: { total: 0, day: 0, week: 0, month: 0 }
    grants:                      # applied in order
      - type: item
        item: "material:WHEAT_SEEDS"
        amount: 16

  supporter_title:
    category: extras
    order: 1
    icon: "material:NAME_TAG"
    name: "<gold>Supporter Title"
    lore:
      - "<gray>A one-time title."
    price: 2500
    grants:
      # A permission grant makes the entry one-time: once owned, it can't be bought again.
      - type: permission
        node: example.title.supporter
        context: server          # server (default) | global

  welcome_pack:
    category: extras
    order: 2
    icon: "material:CHEST"
    name: "<aqua>Welcome Pack"
    price: 800
    preview-command: "examplepreview {player} welcome_pack"
    grants:
      - type: command
        command: "give {player} minecraft:cooked_beef 16"
        space: 1                 # free inventory slots this command needs
      - type: currency
        currency: points
        amount: 10
```

### Shop keys

| Key | Meaning |
|---|---|
| `config-version` | Shop file schema version. Leave it at `1`. |
| `title` | The menu title. |
| `icon`, `description` | The info button's icon and description lines (the shop's one grid, or its category picker). |
| `currency` | Default currency for entries. A shop whose default currency is unknown or disabled is skipped. |
| `open-permission` | Permission needed to open the shop. Checked only when a player runs `/cas open`; console ignores it. |
| `confirm-at` | Price at or over which a purchase asks "Are you sure?". `0` means use `confirm.default-threshold` from `config.yml`. |
| `enabled` | `false` closes the shop. |
| `layout` | `list` (default): entries fill columns 1–7 from the top left, for stock that comes and goes. `centred` (or `centered`): a fixed set, so each page's short last row is centred (5 entries take columns 2–6, 2 take 3 and 5). Anything else warns and uses `list`. Added in 2.1.1. |
| `categories.<id>` | `name`, `icon` and `order` for a category button. With two or more categories the shop opens on a category picker; each category gets its own paged menu. |
| `entries.<id>` | The items for sale, below. |

### Entry keys

| Key | Meaning |
|---|---|
| `category` | Which category the entry is in (required when the shop has categories). |
| `order` | Position within the category. |
| `enabled` | `false` hides the entry. |
| `icon` | `itemsadder:<ns:id>`, `material:<MATERIAL>`, or `icon-data: <base64>` for an exact copy of an item (`ItemStack#serializeAsBytes`). |
| `icon-amount` | 1-64, the stack size drawn on the icon. |
| `name`, `lore` | What the player sees. MiniMessage or legacy `&` codes. |
| `price` | Whole number, 1 to 1,000,000,000. |
| `currency` | Overrides the shop's currency for this entry. |
| `confirm` | `auto`, `always` or `never`. See [Confirming](#confirming-a-purchase). |
| `buy-permission` | Permission needed to buy. Without it the entry shows as Locked. |
| `hide-when-locked` | `true` hides the entry from players who lack `buy-permission`. |
| `preview-command` | A console command for the "Try it on" button on the preview screen. `{player}` is the viewer's name. |
| `one-time` / `owned-permission` | Mark an entry as one-time without a `permission` grant: `one-time: true` with `owned-permission: <node>` (the node whose presence means "owned"). |
| `limits` | See [Limits](#limits). |
| `grants` | What the player receives, applied in order. At least one is required. |

### Grant types

| `type` | Fields | Effect | One-time? |
|---|---|---|---|
| `item` | `item`: `itemsadder:<ns:id>` or `material:<M>`; or `item-data: <base64>` (`ItemStack#serializeAsBytes`, an exact copy). `amount`: 1-2304. | Added to the inventory. Space is checked before anything is charged. | no |
| `permission` | `node` (`a-z 0-9 . _ -`, up to 128 characters). `context`: `server` (default) or `global`. | LuckPerms: sets the node to true, with `server=<server-context>` unless `context: global`. | **yes** |
| `crate-ownership` | `reward-id` | Runs the console command `cca grant {player} <reward-id>` so a crates plugin that understands it treats the reward as owned. | no |
| `command` | `command` (run as console; `{player}` is the name, `{uuid}` the UUID). `space`: free slots needed, 0-36. | Dispatched as console. A player name is only substituted if it is a valid Minecraft or Floodgate name; otherwise the grant fails before it runs. | no |
| `currency` | `currency` (a `virtual` or `craftedeconomy` id), `amount` of at least 1 | Pays that currency to the player. | no |

Grants run in order. If the **first** grant fails before anything was given, the player is refunded in full and the
purchase is marked `REFUNDED`. If a **later** grant fails, something has already been given, so the plugin does not
refund (that could duplicate); the purchase goes to `REVIEW`, the player is told, online staff with
`craftedadminshop.admin.review` are alerted, and you settle it with `/cas resolve`.

### One-time entries and ownership

An entry is **one-time** when it has a `permission` grant, or when it sets `one-time: true` with an `owned-permission`.
A one-time entry is never sold to a player who owns it, asks "Are you sure?" under `confirm: auto`, and shows
**Owned** in the menu (a click then only previews).

Ownership means LuckPerms answers true for that exact node in the current contexts. A wildcard held by staff (`*`, or
`some.node.*`) does not count as owning the specific item. A purchase in flight also counts as owned, so a second click
before LuckPerms catches up is refused.

### Limits

```yaml
limits:
  player: { total: 3, day: 1, week: 0, month: 0 }   # per player
  global: { total: 100, day: 0, week: 0, month: 0 } # across all players
```

- `total` counts all time; `day`, `week` and `month` use `timezone` (ISO weeks, resetting at 00:00).
- `0` or a missing value means no limit. Negative values make the entry invalid.
- Limits are counted from the purchase log, not a separate counter, so they cannot drift. Failed and refunded
  purchases do not count; completed, in-progress and in-review ones do.
- A global limit is shared stock: when it is gone, the entry shows "Sold out".
- `/cas limits reset <player> <shop> <entry>` makes a player's past purchases of that entry stop counting.
- Holders of `craftedadminshop.bypass.limits` ignore limits.
- A player whose limit data has not finished loading after joining gets "your shop data is still loading" on limited
  entries only.

### Confirming a purchase

`confirm` on an entry decides whether buying asks "Are you sure?" first:

- `auto` (default): confirm if the entry is one-time, or if `price` is at or over the shop's `confirm-at`. When the
  shop's `confirm-at` is `0` it uses `confirm.default-threshold` from `config.yml`. When both are `0`, only one-time
  entries confirm.
- `always`: always confirm.
- `never`: never confirm.

The confirm screen holds the price and catalogue version it was opened with. If anything changed (a reload, a price
edit) the click is refused with "That item just changed" and the player is sent back to the shop.

### Validation and reloading

On load and `/cas reload`, everything is parsed first and then swapped in one step; a reload never half-applies.

- A shop file that fails (YAML error, bad id, unknown or disabled default currency) is skipped with a SEVERE log line
  naming the file. On a reload, that shop's previous copy stays live and `/cas reload` reports the failure.
- An invalid entry (unknown currency, price under 1 or over 1,000,000,000, no grants, unknown grant type, bad node,
  amount or category, an `item-data` that does not decode, a negative limit) is skipped with a WARNING naming the shop
  and entry.
- Entries whose integration is missing (ItemsAdder for an `itemsadder:` item, LuckPerms for a `permission` grant,
  CraftedEconomy for its currency) still load, and show as unavailable.
- After loading there is one INFO line per shop, such as `Shop example: 2 entries, currency money`.

---

## `menus.yml`

The look of the shared menus: the shop frame and its buttons, the "Are you sure?" screen and the preview screen. What
a shop and its entries are called lives in the shop files; this file is the shared chrome. Every icon has an `icon`
(an ItemsAdder item, or `""`), a vanilla `fallback` material used when ItemsAdder or that item is missing, a `name`
and a `lore` list. The bundled `itemsadder:craftedui:*` icon ids come from one network's ItemsAdder kit; on a server
without them the vanilla fallbacks are shown, so the menus work as shipped. Placeholders in `<angle brackets>` are filled in by the plugin and are listed beside each icon in
the file. Prices, balances and shortfalls arrive already coloured, with the currency icon.

Layout:

- **Category picker** (a shop with two or more categories): the shop info button in the top row, the category
  buttons **centred** in columns 1 to 7 (seven categories sit in slots 10 to 16), close in the middle of the bottom
  row. A click on a category opens its items.
- **Item menu** (a shop without categories, or one category): `2 + content rows` tall. Content rows are
  `(entries + 1) / 7` rounded up, at most 4, so a menu that fits on one page always has a free slot; longer categories
  page in groups of 28, every page the same height.
- **Top row:** the info button: the shop's (description and balance), or on a category's page the category's (page
  and balance).
- **Content rows:** entries fill columns 1 to 7 **from the top-left**, row by row. A short last row stays left-aligned.
  The content rows have **no filler**: the free slots stay empty, so it's clear more items can go there. Only the top
  and bottom rows are filled with `filler`.
- **Button rows are centred:** the bottom row (previous page, back to the categories, close, next page; only those
  that apply), the picker's close, and the buttons on the confirm and preview screens. Odd counts sit on the middle
  column; even counts sit symmetrically with the middle column empty.
- Every menu action works with a left click or tap. Right-click is a Java shortcut to the preview.

Sections:

| Section | Holds |
|---|---|
| `picker.title`, `picker.slots` | The picker's title (`<shop-title>`) and info slot |
| `picker.icons` | `filler`, `info`, `category` (`<category-name>`, `<count>`, `<hint>`), `close` |
| `picker.hints` | The category button's `java` / `bedrock` hint |
| `shop.title`, `shop.category-title`, `shop.slots` | The title of a shop without categories (`<shop-title>`), of a category's page (`<category-name>`, `<category-text>` = the name without colours, `<page>`, `<pages>`), and the info slot |
| `shop.icons` | `filler`, `prev`, `next`, `back`, `close`, `info`, `category-info` |
| `shop.lines` | The limit line and stock line |
| `shop.hints` | Hint lines with a `java` and a `bedrock` wording (`buy`, `owned`, `preview`). An empty line means no hint. |
| `shop.states` | The lore block added after an entry's own lore for each state: `available`, `owned`, `cant-afford`, `limit`, `sold-out`, `locked`, `unavailable` |
| `confirm` | Title, rows, slots and the `filler`, `confirm`, `preview`, `cancel` icons, plus the confirm hint |
| `preview` | Title, rows, slot and the `filler`, `back`, `try-on` icons |

Entry state blocks can use `<price>`, `<balance>`, `<shortfall>`, `<reset>`, `<period>`, `<hint>`, `<limit-lines>` (one line per
limit) and `<stock-line>`. Lines left empty by a missing limit or stock are dropped. Bedrock players see "Tap" wording
from the `bedrock` hints.

Nothing in a shop menu can be taken, moved or dropped: every click and drag on the menu is cancelled. While a shop
menu is open, plain pick-up and place inside the player's own inventory still works; shift-clicks, number keys,
off-hand swaps, double-click collect and drop keys are blocked there too.

---

## `messages.yml`

Every line of chat a player or staff member sees. MiniMessage (`<red>`, `<#ff8800>`) and legacy codes (`&c`) both work
and can be mixed on one line. `<prefix>` is the prefix at the top of the file; it is not added automatically, so start
each chat line with it. An empty string (`""`) turns that message off. `<price>`, `<balance>`, `<shortfall>` and
`<amount>` arrive coloured with the currency icon. Player names are inserted as plain text and cannot inject
formatting.

The file is merged on startup, so keys added by an update appear without overwriting your edits. Any message can be
replaced for Bedrock players by repeating its path under a top-level `bedrock:` section.

| Group | Keys |
|---|---|
| Standard replies | `prefix`, `no-permission`, `player-only`, `usage`, `unknown-subcommand`, `player-not-online`, `unknown-shop`, `unknown-entry`, `unknown-currency`, `invalid-number`, `reloaded`, `reload-failed`, `command-failed`, `reload.shop-failed` (a failed shop whose old copy stays live), `reload.shop-failed-new` (a failed shop that had no old copy, so it is not live) |
| Buying | `purchase.success`, `.balance`, `.not-enough`, `.owned`, `.limit-player`, `.limit-player-total`, `.sold-out`, `.inventory-full`, `.busy`, `.locked`, `.changed`, `.loading`, `.unavailable`, `.refunded`, `.review`, `.staff-alert` |
| Limit periods | `period.day`, `.week`, `.month`, `.total` (used as `<period>`), `reset.format` (`in <time>`) |
| `/cas open` | `open.unknown-shop`, `.shop-closed`, `.no-access`, `.opened` |
| `/cas history` | `history.header`, `.line`, `.empty`, `.footer`; `status.COMPLETE`, `.REFUNDED`, `.REVIEW`, `.PENDING`, `.CHARGED`, `.FAILED` |
| `/cas review`, `/cas resolve` | `review.header`, `.line`, `.empty`, `.footer`; `resolve.refunded`, `.completed`, `.not-in-review`, `.refund-failed`, `.give-items-by-hand` |
| `/cas currency` | `currency.balance`, `.changed`, `.not-virtual`, `.not-enough` |
| `/cas limits` | `limits.reset` |

The comment above each key in the file lists the placeholders it accepts, for example `purchase.success` takes
`<item>` and `<price>`.

`purchase.balance` ("You have … left", sent after a purchase) ships empty since 2.1.2, so a purchase says only
"You bought <item> for <price>". Give it text to bring the line back; a file made by an older version keeps its own
value until you change it.

---

## PlaceholderAPI

Needs PlaceholderAPI. The expansion is `craftedadminshop`. An offline or unknown player or shop gives an empty string
(or `0` for plain numbers).

| Placeholder | Returns |
|---|---|
| `%craftedadminshop_balance_<currency>%` | The player's balance, formatted with the currency icon |
| `%craftedadminshop_balance_raw_<currency>%` | The player's balance as a plain number |
| `%craftedadminshop_owned_<shop>_<entry>%` | `yes` or `no`: does the player own it |
| `%craftedadminshop_bought_<shop>_<entry>%` | How many times the player has bought it (counted total). Counted only for entries with a per-player limit; `0` otherwise |
| `%craftedadminshop_left_<shop>_<entry>_<day\|week\|month\|total>%` | The player's remaining limit for that period; `-1` when unlimited |
| `%craftedadminshop_price_<shop>_<entry>%` | The entry's price, formatted with the currency icon |
| `%craftedadminshop_stock_<shop>_<entry>%` | The remaining global stock; `-1` when unlimited |

---

## Data and logs

- **`plugins/CraftedAdminShop/data.db`**: a SQLite database with the purchase table (every purchase and its status:
  `PENDING`, `CHARGED`, `COMPLETE`, `REFUNDED`, `REVIEW`, `FAILED`) and the balances and ledger of any virtual
  currencies. It uses the server's own SQLite driver, runs on its own thread so it never lags the server, and is
  migrated automatically on start. Back it up like any other plugin data. It is local to one server; there is no
  cross-server sharing.
- **`plugins/CraftedAdminShop/logs/purchases-YYYY-MM-DD.log`**: one line per finished purchase, such as
  `Purchase #123 COMPLETE: Steve bought example/bread for 5 money`. Files older than `logging.keep-days` are removed at
  startup.
- **Restarts mid-purchase.** On a stop the plugin waits up to five seconds for purchases in flight. At the next start,
  any purchase still `PENDING` or `CHARGED` is moved to `REVIEW` for staff.

If the database is down, purchases that need it are refused before anything is taken.

## Building from source

Needs JDK 25 and Maven. CraftedEconomy 1.3.0 is a compile-time dependency that is not on a public repository, so
install it into your local Maven repository first:

```bash
./scripts/setup-deps.sh   # installs CraftedEconomy 1.3.0 to ~/.m2 (needs the CraftedEconomy repo cloned next to this one)
./check.sh                # compile, unit tests and package
```

`check.sh` produces `target/CraftedAdminShop-<version>.jar`. The other integrations (ItemsAdder, LuckPerms,
PlaceholderAPI, floodgate, Paper) are `provided` scope and are never bundled.

## Licence

MIT. See [LICENSE](LICENSE).
